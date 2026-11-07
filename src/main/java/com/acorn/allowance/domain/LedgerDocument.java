package com.acorn.allowance.domain;

import java.util.List;
import java.util.Objects;

public record LedgerDocument(
        int version,
        List<TransactionRecord> transactions,
        List<AuditRecord> auditRecords,
        List<IdempotencyEntry> idempotencyEntries) {

    public LedgerDocument {
        transactions = List.copyOf(Objects.requireNonNull(transactions, "transactions"));
        auditRecords = List.copyOf(Objects.requireNonNull(auditRecords, "auditRecords"));
        idempotencyEntries = List.copyOf(Objects.requireNonNull(idempotencyEntries, "idempotencyEntries"));
    }

    public static LedgerDocument empty() {
        return new LedgerDocument(1, List.of(), List.of(), List.of());
    }
}
