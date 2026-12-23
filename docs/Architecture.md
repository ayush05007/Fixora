# Fixora 🍀 — Architecture

> **Status:** Initial architectural blueprint. This document captures the **agreed high-level architecture**. Specific implementation details (such as the local communication protocol, API design, database schema, and Windows Agent implementation language/framework) are future decisions and have not yet been finalised.

## 1. Project Overview

Fixora is a Windows PC diagnostics and troubleshooting platform that helps users identify hardware and software problems, understand their possible causes through system evidence, and find safe, practical solutions.

## 2. Main Components

### React Frontend
- Provides the website interface and dashboard.
- Allows users to initiate the unified **SCAN** (covering CPU, RAM, Storage, GPU, Battery where applicable, and Windows health) and individual component tests.
- Displays diagnostic results, analysis, recommendations, and history.
- Avoids exposing unnecessary technical measurements unless they help explain a finding, and displays "Not supported on this device" for unsupported measurements.

### Java + Spring Boot Backend
- Handles application logic and API communication.
- Coordinates diagnostic requests.
- Processes collected diagnostic information.
- Supports analysis, recommendations, user management, and data management.

### Separate Windows Diagnostic Agent
- Runs locally on the user's Windows PC as a separate application.
- Collects supported system and hardware information.
- Performs supported diagnostic operations.
- Returns diagnostic data to the backend through a secure local communication mechanism.

## 3. Component Communication

```mermaid
flowchart LR
    User(["User"]) <--> Frontend["React Frontend<br/>(Website & Dashboard)"]
    Frontend <-->|"Diagnostic requests & results"| Backend["Java + Spring Boot Backend<br/>(Logic, Analysis & API)"]
    Backend <-->|"Secure local communication<br/>(protocol to be decided)"| Agent["Windows Diagnostic Agent<br/>(Local System & Hardware Checks)"]
    Backend <--> DB[("MySQL Database<br/>(Users, Scans & History)")]
```

### Agreed Scan Workflow

1. The user initiates a scan through the React frontend.
2. The frontend sends the request to the Spring Boot backend.
3. The backend coordinates the diagnostic operation with the locally running Windows Agent.
4. The agent collects information and performs the requested supported tests.
5. The agent returns the collected results to the backend.
6. The backend processes and analyses the information.
7. The frontend displays the findings and recommendations to the user.

### Why the Windows Agent Is Separate

A browser-based website runs in a restricted environment and cannot directly access all the low-level Windows information needed for hardware and system diagnostics. Separating diagnostic execution into a local Windows Agent keeps system-level access outside the browser while letting the web frontend focus on the user experience.

> **Future Decision:** The specific communication protocol and mechanism used between the backend and the locally running Windows Agent have not yet been decided and will be chosen once discussed and approved.

## 4. Database

**MySQL** is the intended database for storing:
- User information
- Scan records
- Diagnostic findings
- Diagnostic history

The exact table structure and data model will be defined in a later stage.

## 5. Technology Stack

- **Language:** Java
- **Backend:** Spring Boot
- **Frontend:** React
- **Database:** MySQL
- **Build management:** Maven
- **Version control:** Git
- **Initial target OS:** Windows

## 6. Repository Structure

```text
Fixora/
├── frontend/
├── backend/
├── windows-agent/
├── docs/
│   └── Architecture.md
├── README.md
└── .gitignore
```

## 7. Safety and Reliability

All diagnostic and troubleshooting operations must follow these principles:

- **Bounded and safe tests:** Diagnostic tests must stay within safe operating limits.
- **Read-only by default:** Diagnostic operations remain safe and read-only unless separately approved.
- **No user data loss:** Tests must not overwrite or destroy user data.
- **Automatic stopping:** Tests must stop when defined safety limits are reached.
- **Explicit user approval:** Any risky system modification requires explicit confirmation from the user before it is performed.
- **Clear evidence levels:** Findings must distinguish **observed information** from **suspected causes** and **verified results**.

## 8. Current Development Status

This document is the initial architectural blueprint for Fixora. The application components (`frontend/`, `backend/`, and `windows-agent/`) and database have not yet been implemented. All diagrams and descriptions above represent the agreed target architecture rather than completed software.
