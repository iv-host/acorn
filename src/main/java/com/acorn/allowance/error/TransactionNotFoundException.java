package com.acorn.allowance.error;

public class TransactionNotFoundException extends RuntimeException {
    public TransactionNotFoundException() {
        super("The requested transaction does not exist.");
    }
}
