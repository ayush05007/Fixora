# ADR 0004: React for the Frontend

## Context

Fixora's web interface needs to support interactive diagnostic workflows, clear presentation of evidence and recommendations, scan history, and its planned dashboard layout: a large central circular **SCAN** button surrounded by overlapping rectangular component tiles arranged in a heart shape. The `frontend/` directory exists, but the frontend has not yet been implemented.

## Decision

Use React for the Fixora frontend.

Reasons for this decision:

- Component-based development supports reusable UI elements across diagnostic views.
- React is well suited to building an interactive dashboard and diagnostic-result interface.
- It offers the flexibility needed to implement Fixora's unconventional layered, heart-shaped dashboard composition.

## Alternatives Considered

- **Plain HTML, CSS, and JavaScript:** Simpler to start without a framework, but harder to organise cleanly as interactive components and state grow.
- **Angular:** A full frontend framework option, but heavier than needed compared to React for this project's scope.

## Consequences

- Enables flexible, modular, and reusable interface development.
- Requires learning React concepts along with its JavaScript tooling and build workflow.
