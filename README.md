# Acorn Allowance

Acorn Allowance is a Spring Boot API and React application packaged as one executable JAR. The JAR serves the React UI and `/v1/allowance` API from the same origin. Account data is stored in a versioned JSON ledger file; set `ALLOWANCE_DATA_FILE` to a persistent path outside the application directory before deployment.

## Requirements

- Java 21
- Gradle Wrapper (downloads Gradle and the pinned Node.js/npm versions for builds)
- Node.js 22+ and npm 10+ for frontend development
- Docker Compose v2 for the containerized app and local Keycloak test realm

## Run the app and OIDC test provider in containers

The multi-stage Docker build compiles the React app and Spring Boot JAR, then runs the JAR as a non-root user. In PowerShell, set a disposable Keycloak administrator password and start both services:

```powershell
$env:KEYCLOAK_ADMIN_PASSWORD = [guid]::NewGuid().ToString()
docker compose up --build -d
docker compose ps
```

The app is at `http://localhost:8081` (container port 8080); Keycloak is bound to `127.0.0.1:8180`. The host port is 8081 to avoid conflicts with services commonly using 8080. The app automatically redirects to Keycloak when no valid sign-in session exists. The imported `allowance` realm contains two development-only accounts:

| Account | Username | Password | Realm role |
|---|---|---|---|
| Parent | `parent` | `parent` | `parent` |
| Child | `child` | `child` | `child` |

These credentials are for local testing only. Do not expose this realm or use its credentials in production. The API independently validates the token issuer, `allowance-api` audience, and trusted roles. The app container reaches Keycloak's JWK endpoint on the Compose network while validating the issuer URL seen by the browser.

The ledger is stored in the Compose `allowance-data` named volume and survives container recreation. Do not use `docker compose down -v` unless you intend to delete the account data.

```powershell
docker compose logs -f app keycloak
```

## Build the standalone Docker image

To build only the application image, without starting Docker Compose or Keycloak:

```powershell
.\install-image.ps1
```

This installs the image locally as `acorn:latest`.

On Unix-like systems:

```sh
./install-image.sh
```

## Build and run the JAR

```powershell
.\gradlew.bat clean build
$env:ALLOWANCE_DATA_FILE = "$PWD\data\allowance-ledger.json"
$env:ALLOWANCE_OIDC_ISSUER_URI = "http://localhost:8180/realms/allowance"
$env:ALLOWANCE_OIDC_JWK_SET_URI = "http://localhost:8180/realms/allowance/protocol/openid-connect/certs"
$env:ALLOWANCE_OIDC_AUDIENCE = "allowance-api"
$env:ALLOWANCE_OIDC_CLIENT_ID = "allowance-web"
$env:ALLOWANCE_OIDC_ROLES_CLAIM = "realm_access.roles"
$env:ALLOWANCE_OIDC_PARENT_ROLE = "parent"
$env:ALLOWANCE_OIDC_CHILD_ROLE = "child"
java -jar build\libs\allowance-1.0.0.jar
```

Open `http://localhost:8080`. The first API read creates an empty account file if none exists. The ledger is written by atomic replacement; keep its parent directory private to the service identity and back it up separately from the JAR.

For production, supply `ALLOWANCE_OIDC_ISSUER_URI`, `ALLOWANCE_OIDC_JWK_SET_URI`, `ALLOWANCE_OIDC_AUDIENCE`, `ALLOWANCE_OIDC_CLIENT_ID`, `ALLOWANCE_OIDC_ROLES_CLAIM`, `ALLOWANCE_OIDC_PARENT_ROLE`, and `ALLOWANCE_OIDC_CHILD_ROLE` to the running container. The frontend fetches issuer, client ID, and role mapping from the Spring Boot `/runtime-config` endpoint at startup, so the same image can be deployed with different identity providers without rebuilding it. These values have no built-in local defaults; startup fails if they are missing, and invalid frontend OIDC settings are rejected. The API authorizes reads for either configured role and mutations only for the parent role; custom allowance scopes are not used. The Keycloak realm in this repository is not production configuration.

## Ledger backup and restore

Back up the configured JSON file on a regular schedule and keep backups in a private location. For the containerized setup:

```powershell
New-Item -ItemType Directory -Force backups | Out-Null
docker compose cp app:/var/lib/allowance/allowance-ledger.json backups\allowance-ledger-$(Get-Date -Format yyyyMMdd-HHmmss).json
# Stop the app before restoring so no write races with the replacement:
docker compose stop app
docker compose cp backups\allowance-ledger-YYYYMMDD-HHMMSS.json app:/var/lib/allowance/allowance-ledger.json
docker compose start app
```

For a local JAR run, copy the configured file directly:

```powershell
New-Item -ItemType Directory -Force backups | Out-Null
Copy-Item data\allowance-ledger.json backups\allowance-ledger-$(Get-Date -Format yyyyMMdd-HHmmss).json
# Stop the application, then restore a selected known-good backup:
Copy-Item backups\allowance-ledger-YYYYMMDD-HHMMSS.json data\allowance-ledger.json -Force
```

The application fails closed on malformed or unsupported ledger files and does not replace them with a new empty account.

## Frontend development

With the Spring Boot API running on port 8080 and Keycloak on port 8180:

```powershell
Push-Location frontend
npm ci
npm run dev
Pop-Location
```

Open `http://localhost:5173`. Vite proxies `/v1` and `/runtime-config` requests to the Spring Boot server. Set the required `ALLOWANCE_OIDC_*` environment variables before starting Spring Boot; the frontend development server reads the same runtime configuration as the packaged application.

## Tests

```powershell
.\gradlew.bat check
```
