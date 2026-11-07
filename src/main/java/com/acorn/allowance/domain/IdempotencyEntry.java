package com.acorn.allowance.domain;

public record IdempotencyEntry(
        String callerSubject,
        String key,
        String requestHash,
        MutationResult result) {
}
