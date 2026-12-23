# ADR 0003: Java with Spring Boot for the Backend

## Context

Fixora requires a backend service to handle application logic, coordinate diagnostic requests, analyse collected system data, generate recommendations, and manage users and scan records. The backend directory (`backend/`) exists, but the backend has not yet been implemented.

## Decision

Use Java with Spring Boot for the Fixora backend. This decision reflects project fit and learning goals rather than a claim that Java or Spring Boot is universally better than other backend options.

Reasons for this decision:

- Java supports object-oriented and modular development.
- Spring Boot provides a structured approach to building backend services and APIs.
- The Java and Spring Boot ecosystem supports database integration, security, and testing.
- It aligns with the project's Java learning direction.

## Alternatives Considered

- **Node.js with Express:** A lightweight JavaScript backend option, but it does not align as closely with the project's Java focus.
- **Python with FastAPI:** A concise option for building APIs, but it introduces a different primary backend language than Java.

## Consequences

- Provides access to a mature backend ecosystem and builds on existing familiarity with Java.
- Requires learning Spring Boot conventions, annotations, and project structure.
- Adds Maven-based build and dependency management as part of the backend setup.
