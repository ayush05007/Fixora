# ADR 0002: Separate Frontend and Backend

## Context

Fixora needs both an interactive web interface—including its dashboard, scan views, analysis summaries, and history—and a backend responsible for application logic, API communication, diagnostic coordination, analysis, recommendations, and data management. Both components are currently planned and have not yet been implemented.

## Decision

Keep the React frontend and the Java + Spring Boot backend as separate application components.

Reasons for this decision:

- React focuses on the user interface and user interactions.
- Spring Boot handles application logic, APIs, analysis, and coordination of diagnostic requests.
- Both components can be developed and tested independently within their own directories (`frontend/` and `backend/`).

## Alternatives Considered

- **Combining frontend and backend into one application:** Reduces the number of separate parts to run, but tightly couples interface rendering with backend logic and reduces independent development flexibility.

## Consequences

- Clearer separation of concerns and greater flexibility when updating either side.
- Requires API communication and integration between the frontend and backend.
- Both components will need to be configured and run together during testing and use.
