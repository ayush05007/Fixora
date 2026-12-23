# ADR 0006: Windows as the First Target Platform

## Context

Fixora's core diagnostic capabilities rely on operating-system-specific access provided by a separate local diagnostic agent. Supporting multiple operating systems immediately would significantly expand the scope of diagnostic logic, testing, and troubleshooting guidance. No diagnostic agent code has been implemented yet.

## Decision

Target Windows PCs as Fixora's initial operating system.

Reasons for this decision:

- The diagnostic agent requires operating-system-specific access to collect system and hardware information.
- Focusing on Windows keeps the initial development scope manageable.
- Allows diagnostic features to be developed and tested reliably against one operating system first.

## Alternatives Considered

- **Cross-platform support from the beginning:** Would reach more operating systems earlier, but would add substantial complexity and require separate OS-specific diagnostic mechanisms from the start.

## Consequences

- Reduces initial development and testing complexity.
- Non-Windows operating systems will not be supported in the initial version of Fixora.
- Future cross-platform support would require separate platform-specific diagnostic implementations.
