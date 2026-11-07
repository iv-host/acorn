## 1. Define the backend contract

- [x] 1.1 Define request/response schemas and error responses for account reads, deposits, withdrawals, and transaction corrections.
- [x] 1.2 Define USD as the account currency and amounts as signed integer cents (`$12.50` equals 1250 cents), including transaction/audit identifiers and timestamps.
- [x] 1.3 Define OIDC issuer, audience, and trusted subject-to-role configuration for the deployment.

## 2. Implement file-backed ledger

- [x] 2.1 Implement versioned JSON storage for signed USD-cent transactions, edit audit records, and idempotency results.
- [x] 2.2 Implement balance derivation from signed transaction amounts, including negative balances and zero-balance empty accounts.
- [x] 2.3 Implement serialized, atomic file updates and surface storage failures without reporting success.
- [x] 2.4 Validate loaded file structure and version; fail closed on corrupt or unsupported data without overwriting it.
- [x] 2.5 Restrict data-file access to the service identity and document backup and restore operations.

## 3. Implement OIDC authentication and role-based authorization

- [x] 3.1 Validate OIDC bearer-token signature, issuer, audience, and time claims using the configured identity provider.
- [x] 3.2 Configure the Keycloak OIDC realm to assign trusted `parent` and `child` roles without custom allowance scopes.
- [x] 3.3 Require a trusted parent or child role for account reads and the parent role for mutations.
- [x] 3.4 Add tests proving child and unassigned callers cannot read or mutate the account and only parents can mutate.
- [x] 3.5 Keep credentials out of responses and redact bearer tokens and secrets from application logs.

## 4. Implement API operations

- [x] 4.1 Implement `GET /v1/allowance` with the documented currency, balance, and newest-first transaction response.
- [x] 4.2 Implement `POST /v1/allowance/transactions` using non-zero signed amounts to create deposits or withdrawals, including negative-balance support.
- [x] 4.3 Implement `PATCH /v1/allowance/transactions/{transactionId}` with non-zero signed amounts, required notes, recalculated balance, and an internal audit record.
- [x] 4.4 Require idempotency keys for both mutation calls and persist replay results; reject key reuse with a different payload.
- [x] 4.5 Return the documented success status codes and consistent error envelope for validation, authentication, authorization, not-found, conflict, storage, and unexpected server errors.
- [x] 4.6 Verify the client calls `GET /v1/allowance` after both successful and failed mutation attempts.

## 5. Verify end-to-end behavior

- [x] 5.1 Add API tests for parent and child reads, parent writes, forbidden child writes, dollar-to-cent conversion, amount/note validation, and negative balances.
- [x] 5.2 Add persistence tests for restart recovery, atomic failure behavior, concurrent mutations, audit retention, and corrupt-file handling.
- [x] 5.3 Add idempotency tests for successful retries and conflicting payload reuse.
- [x] 5.4 Verify end-to-end account refresh after successful and failed mutation attempts.

## 6. Implement the React frontend

- [x] 6.1 Implement the SpecUX account dashboard, transaction history, parent add/withdraw/edit forms, and child read-only view in React.
- [x] 6.2 Implement empty, negative-balance, load-error, and temporary save-error states from the SpecUX preview states.
- [x] 6.3 Integrate Keycloak OIDC Authorization Code with PKCE, automatically redirect unauthenticated users, and select the parent or child view from the trusted token role.
- [x] 6.4 Integrate the API calls, convert displayed USD values to signed integer cents, and reload account data after every mutation attempt.
- [x] 6.5 Add frontend tests for role-based control visibility, validation, API success/failure, and account refresh behavior.

## 7. Package and run the application

- [x] 7.1 Configure the Gradle build to produce one executable Spring Boot JAR containing the production React assets.
- [x] 7.2 Serve the React application and `/v1/allowance` API from the same Spring Boot origin, including client-side route fallback.
- [x] 7.3 Add Docker Compose configuration for a local Keycloak OIDC test realm with the React client, parent/child roles, and test users, without custom allowance scopes.
- [x] 7.4 Document local build, JAR run, Keycloak startup, test accounts, and persistent data-file configuration.
- [x] 7.5 Build a multi-stage Docker image that runs the packaged JAR as a non-root user.
- [x] 7.6 Configure Docker Compose to run the application with Keycloak, durable ledger storage, and the internal JWK Set URI.
- [x] 7.7 Verify the container serves the React UI and API and authorizes Keycloak-issued parent/child tokens by role.
