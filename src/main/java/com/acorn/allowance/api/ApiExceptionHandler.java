package com.acorn.allowance.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.acorn.allowance.error.IdempotencyConflictException;
import com.acorn.allowance.error.InvalidTransactionException;
import com.acorn.allowance.error.StorageException;
import com.acorn.allowance.error.TransactionNotFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger logger = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler({
            InvalidTransactionException.class,
            MethodArgumentNotValidException.class,
            HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class
    })
    public ResponseEntity<ApiError> invalidRequest(Exception exception) {
        String message = "The request is invalid.";
        if (exception instanceof InvalidTransactionException) {
            message = exception.getMessage();
        } else if (exception instanceof MethodArgumentNotValidException validationException) {
            FieldError fieldError = validationException.getBindingResult().getFieldError();
            if (fieldError != null) {
                message = fieldError.getField() + " is required or invalid.";
            }
        } else if (exception instanceof MissingRequestHeaderException headerException) {
            message = headerException.getHeaderName() + " is required.";
        }
        return ResponseEntity.badRequest().body(ApiError.of("invalid_request", message));
    }

    @ExceptionHandler(TransactionNotFoundException.class)
    public ResponseEntity<ApiError> transactionNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiError.of("transaction_not_found", "The requested transaction was not found."));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiError> idempotencyConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiError.of("idempotency_conflict", "This request key was already used for a different change."));
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ApiError> storageUnavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiError.of("storage_unavailable", "Account data is temporarily unavailable."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> internalError(Exception exception) {
        logger.error("Unexpected allowance API error", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiError.of("internal_error", "The request could not be completed."));
    }
}
