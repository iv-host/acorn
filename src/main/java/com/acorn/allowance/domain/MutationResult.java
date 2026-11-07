package com.acorn.allowance.domain;

public record MutationResult(
        int status,
        long balanceMinor,
        TransactionRecord transaction) {
}
