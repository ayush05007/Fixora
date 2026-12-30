# Fixora Windows Diagnostic Agent

The **Windows Diagnostic Agent** (`fixora-windows-agent`) is a separate local Java application that runs on the user's Windows PC and communicates with the Fixora Spring Boot backend over a localhost-only WebSocket connection.

## Purpose

A browser-based React frontend cannot directly access low-level Windows system and hardware details. The Windows Agent isolates local system access into a dedicated native process that connects to the Spring Boot backend at `/ws/agent`.

*(Current stage: connection, authentication, heartbeat, and command validation foundation. Hardware diagnostic checks are not implemented yet.)*

## Startup Requirements

1. **Java 26** installed and available on `PATH`.
2. **Fixora Spring Boot backend** running locally on `127.0.0.1:8080` (so `/ws/agent` is reachable and `%LOCALAPPDATA%\Fixora\pairing.token` has been generated).
3. **Same Windows user account** as the backend so the Agent can read `%LOCALAPPDATA%\Fixora\pairing.token`.

## Running & Testing

From `windows-agent/`:

```powershell
# Run unit tests
.\mvnw.cmd test

# Start the Agent (connects to ws://127.0.0.1:8080/ws/agent by default)
.\mvnw.cmd compile exec:java -Dexec.mainClass="com.fixora.agent.FixoraWindowsAgentApplication"
```

Optional flags:
- `--backend-url=ws://127.0.0.1:8080/ws/agent` (must be a loopback `ws://` address)
- `--token-path=<path>` (overrides the default `%LOCALAPPDATA%\Fixora\pairing.token`)

## Relationship with the Backend

- Connects **only** to `127.0.0.1` / `localhost` on `/ws/agent`.
- Authenticates via the backend's HMAC-SHA256 challenge-response handshake (`AUTH_CHALLENGE` → `AUTH_RESPONSE` → `AUTH_OK`) without ever sending the raw pairing token over the socket.
- Responds to RFC 6455 `Ping` frames with `Pong` frames to maintain session liveness.
- Validates incoming `START_SCAN` protocol envelopes (`type`, `messageId`, `scanId`, `timestamp`, `payload`) and rejects malformed or unsupported commands safely.
- Does **not** automatically reconnect or restart interrupted scans if the connection drops.
