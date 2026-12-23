# ADR 0001: Separate Windows Diagnostic Agent

## Context

Fixora is a Windows PC diagnostics and troubleshooting platform that collects system and hardware information and runs safe, bounded diagnostic checks. Because the user interface runs in a web browser, it operates inside a restricted environment that cannot directly access all the low-level Windows and hardware data required for diagnostics.

Fixora is currently in its initial architectural stage; the agent component has not yet been implemented, and the communication protocol between the backend and the agent has not yet been decided.

## Decision

Keep the Windows Diagnostic Agent as a separate local application, distinct from both the React frontend and the Java + Spring Boot backend.

Reasons for this decision:

- Web browsers cannot access all low-level Windows and hardware information needed for diagnostics.
- A local agent can perform supported system-level diagnostic operations directly on the user's PC.
- Keeping the agent separate isolates Windows-specific operations from the main web application.

## Alternatives Considered

- **Browser-only diagnostics:** Would avoid maintaining a separate local application, but a browser cannot directly perform all required low-level Windows and hardware checks.
- **Integrating all diagnostic operations directly into Spring Boot:** Would reduce the number of components, but mixes Windows-specific system access directly into the backend application logic.

## Consequences

- Clearer separation of responsibilities between the interface, backend logic, and system-level diagnostics.
- An additional component (`windows-agent/`) must be developed, maintained, and securely connected to the backend.
- The local communication protocol and implementation details for the agent remain open decisions to be finalised later.
