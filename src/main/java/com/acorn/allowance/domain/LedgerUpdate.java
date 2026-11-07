package com.acorn.allowance.domain;

public record LedgerUpdate<T>(LedgerDocument document, T result) {
}
