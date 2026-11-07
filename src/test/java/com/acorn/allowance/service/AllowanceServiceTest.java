package com.acorn.allowance.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.acorn.allowance.domain.MutationResult;
import com.acorn.allowance.error.IdempotencyConflictException;
import com.acorn.allowance.error.InvalidTransactionException;
import com.acorn.allowance.error.StorageException;
import com.acorn.allowance.error.TransactionNotFoundException;
import com.acorn.allowance.storage.FileBackedLedgerStore;

class AllowanceServiceTest {
    @TempDir
    Path temporaryDirectory;

    private FileBackedLedgerStore store;
    private AllowanceService service;

    @BeforeEach
    void setUp() {
        store = new FileBackedLedgerStore(temporaryDirectory.resolve("allowance.json"));
        Clock clock = Clock.fixed(Instant.parse("2025-01-01T12:00:00Z"), ZoneOffset.UTC);
        service = new AllowanceService(store, clock);
    }

    @Test
    void startsWithAnEmptyZeroBalanceAccount() {
        assertEquals(0, service.read().balanceMinor());
        assertEquals(List.of(), service.read().transactions());
    }

    @Test
    void createsSignedTransactionsAndAllowsNegativeBalance() {
        service.create("parent", "deposit-1", 2500, "Grade reward");
        MutationResult withdrawal = service.create("parent", "withdraw-1", -3000, "Art supplies");

        assertEquals(-500, withdrawal.balanceMinor());
        assertEquals(2, service.read().transactions().size());
        assertEquals(-500, service.read().balanceMinor());
    }

    @Test
    void correctionRecalculatesBalanceAndRetainsAuditHistory() {
        MutationResult created = service.create("parent", "create-1", 2500, "Grade reward");

        MutationResult corrected = service.correct("parent", "edit-1", created.transaction().id(), -1250, "Corrected amount");

        assertEquals(-1250, corrected.balanceMinor());
        assertEquals(-1250, service.read().transactions().getFirst().amountMinor());
        assertEquals(1, store.read().auditRecords().size());
        assertEquals(2500, store.read().auditRecords().getFirst().priorAmountMinor());
        assertEquals(-1250, store.read().auditRecords().getFirst().revisedAmountMinor());
        assertEquals("parent", store.read().auditRecords().getFirst().editedBy());
    }

    @Test
    void returnsOriginalMutationForAnIdempotentRetry() {
        MutationResult original = service.create("parent", "same-key", 1200, "Allowance");
        MutationResult retry = service.create("parent", "same-key", 1200, "Allowance");

        assertEquals(original, retry);
        assertEquals(1, service.read().transactions().size());
    }

    @Test
    void rejectsIdempotencyKeyReuseWithDifferentPayload() {
        service.create("parent", "same-key", 1200, "Allowance");

        assertThrows(IdempotencyConflictException.class,
                () -> service.create("parent", "same-key", 1500, "Allowance"));
        assertEquals(1200, service.read().balanceMinor());
    }

    @Test
    void rejectsCorrectionForMissingTransaction() {
        assertThrows(TransactionNotFoundException.class,
                () -> service.correct("parent", "edit-1", "missing", 100, "Correction"));
    }

    @Test
    void rejectsZeroAmountsAndBlankNotesBeforeWriting() {
        assertThrows(InvalidTransactionException.class,
                () -> service.create("parent", "zero", 0, "Invalid"));
        assertThrows(InvalidTransactionException.class,
                () -> service.create("parent", "blank-note", 100, "  "));
        assertEquals(0, service.read().balanceMinor());
        assertEquals(List.of(), service.read().transactions());
    }

    @Test
    void preservesAccountAcrossStoreInstances() {
        service.create("parent", "create-1", 1234, "Persisted");
        AllowanceService restarted = new AllowanceService(
                new FileBackedLedgerStore(temporaryDirectory.resolve("allowance.json")),
                Clock.systemUTC());

        assertEquals(1234, restarted.read().balanceMinor());
        assertEquals("Persisted", restarted.read().transactions().getFirst().note());
    }

    @Test
    void doesNotOverwriteCorruptFiles() throws IOException {
        Path ledger = temporaryDirectory.resolve("allowance.json");
        byte[] corrupt = "{not valid json".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(ledger, corrupt);

        assertThrows(StorageException.class, () -> new FileBackedLedgerStore(ledger).read());
        org.junit.jupiter.api.Assertions.assertArrayEquals(corrupt, Files.readAllBytes(ledger));
    }

    @Test
    void refusesToWriteWhenTheLedgerDirectoryIsUnavailable() throws IOException {
        Path blocker = temporaryDirectory.resolve("not-a-directory");
        Files.writeString(blocker, "keep this file");
        AllowanceService unavailable = new AllowanceService(
                new FileBackedLedgerStore(blocker.resolve("allowance.json")), Clock.systemUTC());

        assertThrows(StorageException.class,
                () -> unavailable.create("parent", "request-1", 100, "Allowance"));
        assertEquals("keep this file", Files.readString(blocker));
    }

    @Test
    void serializesConcurrentMutationsWithoutLosingTransactions() throws Exception {
        try (var executor = Executors.newFixedThreadPool(6)) {
            List<java.util.concurrent.Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                int sequence = i;
                calls.add(executor.submit(() ->
                        service.create("parent", "request-" + sequence, 1, "Concurrent test")));
            }
            for (var call : calls) {
                call.get();
            }
        }

        assertEquals(30, service.read().balanceMinor());
        assertEquals(30, service.read().transactions().size());
    }
}
