## ADDED Requirements

### Requirement: Validate OIDC access tokens
The API SHALL validate bearer access tokens issued by the configured OIDC provider and reject requests with missing, invalid, expired, not-yet-valid, incorrectly issued, or incorrectly audience-bound tokens.

#### Scenario: Accept a valid access token
- **WHEN** a request presents a valid token from the configured OIDC issuer for the API audience
- **THEN** the API resolves the authenticated subject and evaluates the subject's trusted role

#### Scenario: Reject an invalid access token
- **WHEN** a request presents a missing, invalid, expired, not-yet-valid, incorrectly issued, or incorrectly audience-bound token
- **THEN** the API returns an authentication error without disclosing protected account data or changing account data

### Requirement: Enforce account roles on the server
The API SHALL authorize account reads only for authenticated subjects assigned the trusted `parent` or `child` role and SHALL authorize transaction mutations only for authenticated subjects assigned the trusted `parent` role. Role assignments SHALL come from the configured OIDC role claim and SHALL NOT be granted by client controls or caller-supplied values.

#### Scenario: Parent reads account data
- **WHEN** an authenticated parent requests account data
- **THEN** the API returns the current account balance and transaction history

#### Scenario: Child reads account data
- **WHEN** an authenticated child requests account data
- **THEN** the API returns the current account balance and transaction history

#### Scenario: Child attempts a transaction mutation
- **GIVEN** an authenticated child is not assigned the parent role
- **WHEN** the child attempts to add money, withdraw money, or edit a transaction, including with a forged role in the request
- **THEN** the API denies the mutation and leaves account data unchanged

#### Scenario: Parent performs a transaction mutation
- **GIVEN** an authenticated subject has the trusted parent role
- **WHEN** the subject requests a transaction mutation
- **THEN** the API allows the request to proceed to transaction validation

#### Scenario: Caller has no recognized account role
- **WHEN** an authenticated caller without the trusted parent or child role requests account data or attempts a transaction mutation
- **THEN** the API denies the request without exposing account data or changing account data

### Requirement: Keep OIDC configuration and credentials private
The service SHALL obtain OIDC issuer, audience, JWK Set URI, and role-claim configuration from deployment configuration or a secret provider and SHALL NOT expose secrets or bearer tokens in API responses or application logs.

#### Scenario: Service starts without required OIDC configuration
- **WHEN** required OIDC token-validation configuration is missing or invalid
- **THEN** the service fails closed and does not expose protected API operations
