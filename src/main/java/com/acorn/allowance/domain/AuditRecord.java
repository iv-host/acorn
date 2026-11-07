package com.acorn.allowance.domain;

import java.time.Instant;

public record AuditRecord(
        String transactionId,
        long priorAmountMinor,
        String priorNote,
        long revisedAmountMinor,
        String revisedNote,
        Instant editedAt,
        String editedBy) {
}
