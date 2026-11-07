package com.acorn.allowance.domain;

import java.util.List;

public record AllowanceSnapshot(long balanceMinor, List<TransactionRecord> transactions) {
    public AllowanceSnapshot {
        transactions = List.copyOf(transactions);
    }
}
