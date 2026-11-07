package com.acorn.allowance.domain;

import java.time.Instant;

public record TransactionRecord(
        String id,
        long amountMinor,
        String note,
        Instant createdAt) {
}
