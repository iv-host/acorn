## ADDED Requirements

### Requirement: Read allowance account
The API SHALL provide authenticated callers with the trusted `parent` or `child` role the current persisted account balance and full transaction history through `GET /v1/allowance`. The account currency SHALL be USD. Requests SHALL use an OIDC-issued bearer access token in the `Authorization` header. A successful response SHALL use HTTP `200` and contain `currency: "USD"`, `balanceMinor` (a signed integer number of cents), and `transactions`; each transaction SHALL contain `id`, signed integer `amountMinor` in cents, `note`, and ISO 8601 `createdAt`. Transactions SHALL be ordered newest first.

#### Scenario: Parent reads account data
- **WHEN** an authenticated parent requests `GET /v1/allowance`
- **THEN** the API returns HTTP `200` with `currency: "USD"`, the persisted balance in integer cents, and full transaction history

#### Scenario: Child reads account data
- **WHEN** an authenticated child requests `GET /v1/allowance`
- **THEN** the API returns the same balance and transaction history without mutation controls or credentials

### Requirement: Create signed transactions
The API SHALL create deposits and withdrawals through `POST /v1/allowance/transactions`, using an OIDC-issued bearer access token in the `Authorization` header, `Content-Type: application/json`, a non-zero signed integer `amountMinor` in USD cents, and required non-empty `note`. A positive amount SHALL represent a deposit and a negative amount SHALL represent a withdrawal. The request SHALL include an `Idempotency-Key` and SHALL require the trusted `parent` role. A successful response SHALL use HTTP `201` and contain `currency: "USD"`, the resulting signed integer `balanceMinor` in cents, and the saved transaction with `id`, `amountMinor` in cents, `note`, and ISO 8601 `createdAt`.

#### Scenario: Create a deposit
- **WHEN** an authorized parent sends a positive `amountMinor` and non-empty `note` to `POST /v1/allowance/transactions`
- **THEN** the API persists a positive transaction and returns HTTP `201` with the confirmed transaction and resulting balance

#### Scenario: Create a withdrawal
- **WHEN** an authorized parent sends a negative `amountMinor` and non-empty `note` to `POST /v1/allowance/transactions`
- **THEN** the API persists a negative transaction and returns HTTP `201` with the confirmed transaction and resulting balance
- **AND** the balance is allowed to become negative

#### Scenario: Reject invalid transaction data
- **WHEN** a parent submits a zero or invalid `amountMinor`, a missing or empty `note`, a missing `Idempotency-Key`, or malformed transaction data
- **THEN** the API returns HTTP `400` with the standard error envelope and leaves the ledger and balance unchanged

### Requirement: Correct an existing transaction
The API SHALL allow an authorized parent to correct an existing transaction's signed integer `amountMinor` in USD cents and required non-empty `note` through `PATCH /v1/allowance/transactions/{transactionId}`. The request SHALL use an OIDC-issued bearer access token in the `Authorization` header and `Content-Type: application/json`, include an `Idempotency-Key`, require the trusted `parent` role, and reject a zero amount. A successful response SHALL use HTTP `200` and contain `currency: "USD"`, the resulting signed integer `balanceMinor` in cents, and the updated transaction with `id`, `amountMinor` in cents, `note`, and ISO 8601 `createdAt`. The internal audit record SHALL NOT be exposed by the allowance API.

#### Scenario: Correct a transaction
- **WHEN** an authorized parent submits a non-zero signed `amountMinor` and non-empty `note` to `PATCH /v1/allowance/transactions/{transactionId}`
- **THEN** the API updates the current transaction, recalculates the balance from the ledger, and returns HTTP `200` with the confirmed transaction and resulting balance

#### Scenario: Correct a missing transaction
- **WHEN** an authorized parent attempts to correct a transaction identifier that does not exist
- **THEN** the API returns HTTP `404` with the standard error envelope and does not change account data

### Requirement: Make mutation retries idempotent
The API SHALL require an `Idempotency-Key` on each transaction creation or correction and SHALL prevent retries of the same authorized caller's mutation from creating duplicate ledger transactions.

#### Scenario: Retry a mutation with the same key and payload
- **GIVEN** a mutation with an idempotency key has already been persisted
- **WHEN** the same authorized caller retries the same mutation with the same key and payload
- **THEN** the API returns the original status and response without creating another transaction

#### Scenario: Reuse an idempotency key with a different payload
- **GIVEN** an idempotency key has already been used for a mutation
- **WHEN** a caller reuses that key with a different payload
- **THEN** the API returns HTTP `409` with the standard error envelope and leaves account data unchanged

### Requirement: Return consistent API errors
The API SHALL return failures using the JSON envelope `{ "error": { "code": "...", "message": "..." } }` and SHALL NOT expose secrets, bearer tokens, or file-system details in error messages. It SHALL use `invalid_request` with HTTP `400`, `unauthenticated` with `401`, `forbidden` with `403`, `transaction_not_found` with `404`, `idempotency_conflict` with `409`, `storage_unavailable` with `503`, and `internal_error` with `500`.

#### Scenario: Report API errors
- **WHEN** a request fails because of invalid input, authentication, authorization, a missing transaction, conflicting idempotency key, unavailable storage, or an unexpected server error
- **THEN** the API returns the corresponding status and code (`400 invalid_request`, `401 unauthenticated`, `403 forbidden`, `404 transaction_not_found`, `409 idempotency_conflict`, `503 storage_unavailable`, or `500 internal_error`) with the standard error envelope

### Requirement: Reload account after mutation attempts
The client SHALL request current account data after every transaction creation or correction attempt, regardless of whether the mutation succeeds or fails.

#### Scenario: Refresh account after a mutation
- **GIVEN** the client has attempted to create or correct a transaction
- **WHEN** the mutation request completes with either success or failure
- **THEN** the client makes a fresh `GET /v1/allowance` request and displays the returned persisted data
