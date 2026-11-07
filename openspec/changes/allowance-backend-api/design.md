## Context

The existing allowance experience is described by a SpecUX Screen, behavior spec, and separate parent and child workflows, but has no application source code. The implementation will provide a React frontend and Spring Boot backend. The backend must support a read-only child and a parent who can create and correct transactions. The balance may be negative, transaction notes are required, edits are corrections that retain an audit trail, and the UI reloads persisted account data after every save attempt.

The user selected Spring Boot, React, a frontend-serving executable JAR, and a containerized Docker Compose environment with Keycloak for OIDC testing. The production OIDC issuer and deployment target remain configurable.

## Goals / Non-Goals

**Goals:**
- Provide an authenticated API for reading the account and for parent-only transaction mutations.
- Implement the existing SpecUX experience as a React application.
- Package the built frontend in an executable Spring Boot JAR that serves both the UI and API from one origin.
- Build and run the JAR in a non-root container with durable ledger storage.
- Enforce account reads and parent-only mutations through trusted parent/child roles on the server.
- Persist transactions and edit audit history to a durable file, with consistent results across service restarts.
- Avoid duplicate transactions when a client retries a mutation after an uncertain network response.
- Provide a Docker Compose Keycloak environment to exercise OIDC login and role-based authorization locally.

**Non-Goals:**
- Select or deploy the production OIDC provider or production hosting environment.
- Add recurring allowance calculations, grade-management features, or a child withdrawal flow.
- Provide multi-instance distributed file storage or a general-purpose ledger service.

## Decisions

### Spring Boot API and React frontend

Use a Java 21 Spring Boot application built with Gradle for the API and static asset hosting. Implement the frontend in React with Vite. Gradle uses pinned Node.js and npm versions to build the production frontend, copies the assets into Spring Boot's static resources, and packages them into one executable JAR; the same-origin application serves the React entry point and the `/v1/allowance` API. A multi-stage Dockerfile builds the JAR and runs it from a JRE image as a non-root user. Docker Compose runs the application beside the local Keycloak test provider and mounts a named volume at the configured ledger path. During frontend development, Vite may proxy API calls to the Spring Boot server.

This keeps deployment to one runnable artifact and avoids production CORS configuration. The API remains independently testable, while the React source and SpecUX Screen stay separate artifacts with the SpecUX behavior spec as the UX contract.

### OIDC access tokens with role-based authorization

Use Spring Security Resource Server to validate OIDC-issued bearer access tokens against configured issuer, audience, signature keys, and time claims. Do not define or require custom `allowance:read` or `allowance:write` scopes. Require a trusted `parent` or `child` role for account reads, and require the trusted `parent` role for mutations. Parent and child role assignments are identity-provider data; request payloads and UI state cannot grant a role.

For local integration testing, Docker Compose runs Keycloak with an imported test realm, a public React client using OIDC Authorization Code with PKCE, and separate parent/child test users assigned the corresponding realm roles. The React app starts OIDC login automatically when no valid user is present and selects the parent or child view from the validated role claim. The browser uses Keycloak's published `http://localhost:8180` issuer. The container validates that external issuer while fetching signing keys from Keycloak's Docker-network address through a separately configured JWK Set URI. Keycloak is a test provider only; issuer, JWK Set URI, audience, and role claim remain configurable for production OIDC providers.

This keeps account authorization based on trusted identity roles and independent of client controls. Relying only on UI-hidden controls or caller-supplied role values would permit privilege escalation.

### Resource-oriented API

Expose three allowance API calls:

| Method and path | Purpose | Authorization |
|---|---|---|
| `GET /v1/allowance` | Return the account balance and full transaction history | Trusted `parent` or `child` role |
| `POST /v1/allowance/transactions` | Create a deposit or withdrawal | Trusted `parent` role |
| `PATCH /v1/allowance/transactions/{transactionId}` | Correct an existing transaction | Trusted `parent` role |

The account currency is USD. Every amount in API requests, responses, and the persisted ledger is a signed integer number of cents (`$12.50` is `1250`). The UI converts displayed dollar amounts to cents for requests and formats response cents as USD with two decimal places. Both mutation requests use a non-zero signed `amountMinor` integer and a required non-empty `note`. Positive amounts represent deposits and negative amounts represent withdrawals; a withdrawal may make the balance negative. The UI converts a positive withdrawal amount entered in its form to negative cents in the API request.

The read response contains `currency: "USD"`, `balanceMinor` in cents, and transactions with `id`, `amountMinor` in cents, `note`, and `createdAt`, ordered newest first. Each mutation requires an `Idempotency-Key`. Its response contains `currency: "USD"`, the resulting `balanceMinor` in cents, and the saved transaction with the same transaction fields. A correction updates the current transaction but does not expose the internal audit record through this API.

Return `200` for reads and corrections and `201` for transaction creation. Use a consistent JSON error envelope, `{ "error": { "code": "...", "message": "..." } }`: `400 invalid_request` for malformed or invalid input or a missing idempotency key, `401 unauthenticated` for missing or invalid authentication, `403 forbidden` for a missing trusted role, `404 transaction_not_found` for an unknown transaction, `409 idempotency_conflict` for idempotency-key reuse with a different payload, `503 storage_unavailable` for unavailable persistence, and `500 internal_error` for unexpected server errors. Do not include secrets, bearer tokens, or file-system details in error messages.

Require an `Idempotency-Key` on each mutation. Store its key and request fingerprint with the mutation result so a retry returns the original result, while reuse with a different payload is rejected. This avoids duplicate money movements after the client loses a response and reloads the account. After every mutation attempt, whether successful or failed, the client makes a fresh `GET /v1/allowance` request. OIDC login and token issuance endpoints remain the responsibility of the configured identity provider, not the allowance API; the allowance API exposes only the three routes listed above.

### Versioned JSON ledger file

Persist a versioned JSON document containing the ordered transaction ledger in signed USD cents, edit audit records in the same units, and idempotency records. Derive the balance from ledger entries rather than maintaining a second independently mutable balance. Each edit updates the current transaction and adds an audit record containing before/after values, timestamp, and authenticated parent subject.

Serialize writes under an exclusive storage lock and write a complete replacement to a temporary file before atomically replacing the configured data file. This prevents partial writes and lost concurrent updates in a single service deployment. Keep the file outside the JAR and any web-served directory, mount/configure its location independently of the JAR, and restrict filesystem access to the service identity. Treat malformed or unsupported-version files as an explicit storage error; never silently replace them with an empty account.

The JSON file is appropriate for the expected single-family, single-service deployment and keeps the requested persistence mechanism simple. A database or distributed storage would be preferable if multi-instance writes or higher scale become requirements.

## Risks / Trade-offs

- [A file can be lost or corrupted] → Use atomic replacement, restrict file access, and define an operational backup policy before production use.
- [Multiple service instances can race on a shared file] → Require a single writer deployment for this design; do not assume a process-local lock is sufficient across instances.
- [OIDC role claims may differ by provider] → Configure the trusted claim path and parent role; fail closed when identity or role is missing.
- [An API response can be lost after a successful write] → Require idempotency keys and have the client reload persisted account data after every mutation attempt.
- [A file may contain private financial notes] → Limit read access to authorized API callers and restrict storage file permissions; do not expose the data path or serve the file statically.
- [The local Keycloak realm could be mistaken for production security configuration] → Clearly label it as development/test-only, keep its credentials non-production, and require production issuer and role configuration to be supplied separately.
- [The browser-visible issuer URL is not reachable as `localhost` from the app container] → Validate the browser's issuer claim separately from the Docker-internal JWK Set URI.

## Migration Plan

1. Build the React production assets and package them with the Spring Boot backend into the executable JAR and Docker image.
2. Implement and test the versioned file schema and repository layer before enabling API writes.
3. Use Docker Compose and the imported Keycloak test realm for local OIDC integration tests; do not use the test realm for production.
4. Deploy the container with a persistent data volume and production OIDC issuer, JWK Set URI, and audience configuration; provision filesystem permissions and backups.
5. If an initial account seed is required, create it through a controlled setup path that writes valid ledger data; never infer or silently reset account state.
6. Roll back by disabling mutation routes and restoring the last known-good file backup while the service is stopped. Preserve the current file before any restore for investigation.

## Open Questions

- Which production OIDC provider and user-management mechanism will assign parent and child roles?
- What deployment environment will host the JAR, and where should the data file and backups live?
- What backup retention and recovery objectives are required?
- Should read access return the full transaction history or support pagination when usage grows?
