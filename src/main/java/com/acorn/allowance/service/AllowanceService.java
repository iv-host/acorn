package com.acorn.allowance.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.acorn.allowance.domain.AllowanceSnapshot;
import com.acorn.allowance.domain.AuditRecord;
import com.acorn.allowance.domain.IdempotencyEntry;
import com.acorn.allowance.domain.LedgerDocument;
import com.acorn.allowance.domain.LedgerUpdate;
import com.acorn.allowance.domain.MutationResult;
import com.acorn.allowance.domain.TransactionRecord;
import com.acorn.allowance.error.IdempotencyConflictException;
import com.acorn.allowance.error.InvalidTransactionException;
import com.acorn.allowance.error.TransactionNotFoundException;
import com.acorn.allowance.storage.FileBackedLedgerStore;

@Service
public class AllowanceService {
    private final FileBackedLedgerStore store;
    private final Clock clock;

    @Autowired
    public AllowanceService(
            @Value("${allowance.storage.file:./data/allowance-ledger.json}") String file,
            Clock clock) {
        this(new FileBackedLedgerStore(java.nio.file.Path.of(file)), clock);
    }

    public AllowanceService(FileBackedLedgerStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public AllowanceSnapshot read() {
        LedgerDocument document = store.read();
        long balance = document.transactions().stream()
                .mapToLong(TransactionRecord::amountMinor)
                .reduce(0L, Math::addExact);
        List<TransactionRecord> transactions = document.transactions().stream()
                .sorted(Comparator.comparing(TransactionRecord::createdAt).reversed())
                .toList();
        return new AllowanceSnapshot(balance, transactions);
    }

    public MutationResult create(String subject, String key, long amountMinor, String note) {
        validate(subject, key, amountMinor, note);
        String hash = fingerprint("POST", "", amountMinor, note);
        return store.update(document -> {
            IdempotencyEntry previous = findIdempotency(document, subject, key);
            if (previous != null) {
                return replayOrReject(previous, hash, document);
            }

            TransactionRecord transaction = new TransactionRecord(
                    UUID.randomUUID().toString(), amountMinor, note.trim(), Instant.now(clock));
            List<TransactionRecord> transactions = new ArrayList<>(document.transactions());
            transactions.add(transaction);
            long balance = balanceOf(transactions);
            MutationResult result = new MutationResult(201, balance, transaction);
            List<IdempotencyEntry> entries = withIdempotency(document, subject, key, hash, result);
            LedgerDocument updated = new LedgerDocument(1, transactions, document.auditRecords(), entries);
            return new LedgerUpdate<>(updated, result);
        });
    }

    public MutationResult correct(
            String subject,
            String key,
            String transactionId,
            long amountMinor,
            String note) {
        validate(subject, key, amountMinor, note);
        Objects.requireNonNull(transactionId, "transactionId");
        String hash = fingerprint("PATCH", transactionId, amountMinor, note);
        return store.update(document -> {
            IdempotencyEntry previous = findIdempotency(document, subject, key);
            if (previous != null) {
                return replayOrReject(previous, hash, document);
            }

            int index = -1;
            for (int i = 0; i < document.transactions().size(); i++) {
                if (document.transactions().get(i).id().equals(transactionId)) {
                    index = i;
                    break;
                }
            }
            if (index < 0) {
                throw new TransactionNotFoundException();
            }

            TransactionRecord prior = document.transactions().get(index);
            TransactionRecord revised = new TransactionRecord(
                    prior.id(), amountMinor, note.trim(), prior.createdAt());
            List<TransactionRecord> transactions = new ArrayList<>(document.transactions());
            transactions.set(index, revised);
            long balance = balanceOf(transactions);

            List<AuditRecord> auditRecords = new ArrayList<>(document.auditRecords());
            auditRecords.add(new AuditRecord(
                    prior.id(), prior.amountMinor(), prior.note(), revised.amountMinor(), revised.note(),
                    Instant.now(clock), subject));
            MutationResult result = new MutationResult(200, balance, revised);
            List<IdempotencyEntry> entries = withIdempotency(document, subject, key, hash, result);
            LedgerDocument updated = new LedgerDocument(1, transactions, auditRecords, entries);
            return new LedgerUpdate<>(updated, result);
        });
    }

    private static void validate(String subject, String key, long amountMinor, String note) {
        if (subject == null || subject.isBlank()) {
            throw new InvalidTransactionException("An authenticated subject is required.");
        }
        if (key == null || key.isBlank() || key.length() > 128) {
            throw new InvalidTransactionException("A valid idempotency key is required.");
        }
        if (amountMinor == 0) {
            throw new InvalidTransactionException("The amount must be non-zero.");
        }
        if (note == null || note.isBlank() || note.length() > 500) {
            throw new InvalidTransactionException("A transaction note is required and must be 500 characters or fewer.");
        }
    }

    private static IdempotencyEntry findIdempotency(LedgerDocument document, String subject, String key) {
        return document.idempotencyEntries().stream()
                .filter(entry -> entry.callerSubject().equals(subject) && entry.key().equals(key))
                .findFirst()
                .orElse(null);
    }

    private static LedgerUpdate<MutationResult> replayOrReject(
            IdempotencyEntry previous,
            String hash,
            LedgerDocument document) {
        if (!previous.requestHash().equals(hash)) {
            throw new IdempotencyConflictException();
        }
        return new LedgerUpdate<>(document, previous.result());
    }

    private static List<IdempotencyEntry> withIdempotency(
            LedgerDocument document,
            String subject,
            String key,
            String hash,
            MutationResult result) {
        List<IdempotencyEntry> entries = new ArrayList<>(document.idempotencyEntries());
        entries.add(new IdempotencyEntry(subject, key, hash, result));
        return entries;
    }

    private static long balanceOf(List<TransactionRecord> transactions) {
        return transactions.stream().mapToLong(TransactionRecord::amountMinor).reduce(0L, Math::addExact);
    }

    private static String fingerprint(String method, String transactionId, long amountMinor, String note) {
        String canonical = method + "\n" + transactionId + "\n" + amountMinor + "\n" + note.trim();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}
