package com.acorn.allowance.api;

import java.time.Instant;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.acorn.allowance.domain.AllowanceSnapshot;
import com.acorn.allowance.domain.MutationResult;
import com.acorn.allowance.domain.TransactionRecord;
import com.acorn.allowance.service.AllowanceService;

@RestController
@RequestMapping("/v1/allowance")
public class AllowanceController {
    private final AllowanceService allowanceService;

    public AllowanceController(AllowanceService allowanceService) {
        this.allowanceService = allowanceService;
    }

    @GetMapping
    public AllowanceResponse getAllowance() {
        AllowanceSnapshot snapshot = allowanceService.read();
        return new AllowanceResponse(
                "USD",
                snapshot.balanceMinor(),
                snapshot.transactions().stream().map(AllowanceController::toResponse).toList());
    }

    @PostMapping("/transactions")
    public ResponseEntity<MutationResponse> createTransaction(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody TransactionMutationRequest request) {
        MutationResult result = allowanceService.create(
                jwt.getSubject(), idempotencyKey, request.amountMinor(), request.note());
        return mutationResponse(result);
    }

    @PatchMapping("/transactions/{transactionId}")
    public ResponseEntity<MutationResponse> correctTransaction(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @PathVariable String transactionId,
            @Valid @RequestBody TransactionMutationRequest request) {
        MutationResult result = allowanceService.correct(
                jwt.getSubject(), idempotencyKey, transactionId, request.amountMinor(), request.note());
        return mutationResponse(result);
    }

    private static ResponseEntity<MutationResponse> mutationResponse(MutationResult result) {
        return ResponseEntity.status(result.status()).body(new MutationResponse(
                "USD", result.balanceMinor(), toResponse(result.transaction())));
    }

    private static TransactionResponse toResponse(TransactionRecord record) {
        return new TransactionResponse(record.id(), record.amountMinor(), record.note(), record.createdAt());
    }

    public record AllowanceResponse(String currency, long balanceMinor, List<TransactionResponse> transactions) {
    }

    public record TransactionResponse(String id, long amountMinor, String note, Instant createdAt) {
    }

    public record MutationResponse(String currency, long balanceMinor, TransactionResponse transaction) {
    }

    public record TransactionMutationRequest(
            @NotNull Long amountMinor,
            @NotBlank @Size(max = 500) String note) {
    }
}
