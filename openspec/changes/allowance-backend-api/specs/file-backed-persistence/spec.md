## ADDED Requirements

### Requirement: Persist the account ledger to a file
The backend SHALL persist account transactions and transaction-edit audit amounts as signed integer USD cents, along with mutation idempotency records, to a versioned durable file at a configured path.

#### Scenario: Account data survives service restart
- **GIVEN** valid account transactions have been persisted
- **WHEN** the service restarts and loads the configured data file
- **THEN** the persisted transaction history and its derived balance in USD cents are available to authorized API callers

#### Scenario: Empty account has no transactions
- **GIVEN** the configured data file represents an initialized account with no transactions
- **WHEN** the service loads the account
- **THEN** it returns a zero-cent balance and an empty transaction history

### Requirement: Preserve ledger consistency during writes
The backend SHALL derive the USD-cent account balance from the signed integer transaction ledger and SHALL persist each mutation as an all-or-nothing update.

#### Scenario: Persist a successful transaction
- **WHEN** the backend accepts a valid deposit, withdrawal, or transaction correction
- **THEN** the complete ledger, audit history, and idempotency result are durably written before success is returned

#### Scenario: Concurrent mutations are serialized
- **WHEN** multiple valid mutations arrive while a prior mutation is being persisted
- **THEN** the backend serializes their writes so no accepted transaction or audit record is lost and each returned balance reflects a consistent ledger

#### Scenario: Storage write fails
- **WHEN** the backend cannot durably persist a mutation
- **THEN** it returns an error and does not report the mutation as successful

### Requirement: Retain transaction edit audit history
The backend SHALL append an audit record for each confirmed edit containing the transaction identifier, prior and revised signed amounts and notes, edit timestamp, and authenticated parent subject.

#### Scenario: Read audit data after correcting a transaction
- **GIVEN** an authorized parent has corrected a transaction
- **WHEN** the persisted account file is loaded
- **THEN** the current transaction reflects the correction and the audit history retains both prior and revised values with editor identity and timestamp

### Requirement: Protect persisted account data
The backend SHALL restrict direct access to the data file to the service identity and SHALL fail closed when the file is corrupt or has an unsupported schema version.

#### Scenario: Data file cannot be parsed
- **WHEN** the configured data file is malformed or has an unsupported version
- **THEN** the service reports a storage error and does not silently initialize or overwrite an empty account

#### Scenario: Unauthenticated caller attempts direct file access
- **WHEN** a caller requests the data-file path through a public web route
- **THEN** the file is not served and the request does not reveal its contents
