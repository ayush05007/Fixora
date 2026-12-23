# ADR 0005: MySQL as the Planned Database

## Context

Fixora will store structured information including user records, scan records, diagnostic findings, and diagnostic history so users can review past scans and compare retests over time. No database schema or database integration has been implemented yet.

## Decision

Use MySQL as Fixora's planned relational database.

Reasons for this decision:

- Fixora requires structured storage for users, scan records, findings, and diagnostic history.
- Relational tables can clearly represent relationships between these records.
- Existing SQL coursework knowledge makes MySQL a practical choice for the project.

## Alternatives Considered

- **PostgreSQL:** A capable relational database option, though MySQL better matches existing coursework familiarity.
- **SQLite:** Simpler to set up as a local file-based database, but less suited to a separate multi-component backend service managing user records and history.

## Consequences

- Provides structured relational storage well aligned with Fixora's data needs.
- Requires installing, configuring, and maintaining a MySQL database environment.
- The table schema and data model still need to be designed in a later stage.
