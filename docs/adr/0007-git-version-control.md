# ADR 0007: Git for Version Control

## Context

Fixora is developed incrementally across documentation, frontend, backend, and Windows diagnostic agent directories. Tracking changes reliably and maintaining the ability to review or restore earlier versions is necessary from the start of the project.

## Decision

Use Git for Fixora's version control.

Reasons for this decision:

- Tracks changes across source code and documentation over time.
- Allows previous versions of files to be recovered if mistakes occur.
- Supports branching and future collaboration.
- Provides a foundation for publishing the repository to GitHub later.

## Alternatives Considered

- **Manually maintaining copies of project folders without version control:** Avoids learning a tool, but is error-prone and makes tracking individual changes or recovering earlier states difficult.

## Consequences

- Provides structured change history, safer experimentation, and recovery of past versions.
- Requires understanding core Git concepts such as commits, branches, and merges.
- A `.gitignore` file is maintained to keep generated, temporary, OS-specific, and sensitive local files out of version history.
