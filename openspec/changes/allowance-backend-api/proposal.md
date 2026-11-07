## Why

The allowance UI needs a secure backend that is the source of truth for balances and transaction history. The backend must distinguish read-only child access from parent account-management access and retain changes reliably across restarts.

## What Changes

- Define the allowance API calls for reading account data, creating signed deposit/withdrawal transactions through one endpoint, and correcting existing transactions.
- Authenticate API requests using OIDC-issued bearer access tokens and enforce parent/child roles for account access.
- Define the account currency as USD and use signed integer cents in API requests, responses, and persisted ledger values.
- Persist account transactions and edit audit history to a durable file, with balance derived from the transaction ledger.
- Implement the SpecUX-designed UI as a React frontend served with the API by a Spring Boot executable JAR.
- Add a multi-stage Docker image for the executable JAR and a Docker Compose environment containing the app and Keycloak OIDC test realm.
- Preserve the existing allowance rules: manual variable deposits, withdrawals may create a negative balance, notes are required, and edits retain an audit trail.

## Capabilities

### New Capabilities
- `allowance-api`: Read account data and create or correct allowance transactions through a backend API.
- `oauth-access-control`: Validate OIDC access tokens and enforce parent/child role-based authorization.
- `file-backed-persistence`: Persist the account ledger and edit audit history safely in a durable file.

### Modified Capabilities

## Impact

- Adds a backend service and API contract for the existing allowance UI.
- Adds OIDC access-token validation and role-based account authorization; the identity provider remains configurable.
- Adds a React/Vite frontend packaged into and served from the Spring Boot JAR; Keycloak is used for local OIDC integration testing.
- Adds a durable file-backed data store for transactions and edit audit records.
- Requires deployment configuration for the OIDC issuer/audience and the persistent data-file location, plus Docker Compose for the local Keycloak test service.
