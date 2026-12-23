# Fixora 🍀

Fixora is a Windows PC diagnostics and troubleshooting platform designed to help users identify hardware and software problems, understand their possible causes through collected system evidence, and find safe, practical solutions.

Its central purpose is not merely to report system health, but to explain **why** a problem may be occurring and **what** the user can do about it.

## The Problem

PC troubleshooting information is scattered across Windows utilities, technical forums, and manufacturer resources. This makes it difficult for ordinary users to identify the likely causes of a problem and find reliable solutions.

## Core User Journey

1. **Scan the PC** to begin a diagnostic session.
2. **Collect diagnostic information** and run relevant hardware and software tests.
3. **Identify abnormalities** and analyse possible causes based on the collected data.
4. **Present evidence, severity, and confidence** where appropriate so users can judge how significant and certain a finding is.
5. **Recommend practical troubleshooting steps** and official vendor or platform resources.
6. **Explore relevant community discussions** if additional context or user experiences are needed.
7. **Retest and compare results** after attempting a fix to confirm whether the issue persists or has improved.

Throughout this workflow, Fixora distinguishes between:

- **Observed findings:** Direct measurements, logs, or test outputs collected from the system.
- **Suspected causes:** Likely explanations inferred from the available evidence.
- **Verified results:** Outcomes confirmed through subsequent checks or retests.

Software diagnostics cannot conclusively identify every hardware fault, and Fixora does not claim to do so.

## Planned Core Features

- **SCAN:** One comprehensive diagnostic scan that collects relevant supported information across CPU, RAM, Storage, GPU, Battery (where applicable), and Windows health to identify potential problems. Operations remain safe and read-only unless separately approved, technical measurements are shown only when they help explain a finding, and unsupported measurements display "Not supported on this device".
- **Individual Component Diagnostics:** Dedicated checks for CPU, GPU, RAM, storage, battery, cooling, and other supported components.
- **Analysis:** Structured review of collected evidence, possible causes, severity levels, and confidence estimates.
- **Solutions & Fixes:** Guided troubleshooting steps, links to official resources, and post-fix verification prompts.
- **Community Hub:** Optional feature that searches for relevant discussions across technical communities, including Reddit and hardware support forums. It provides access to user discussions, not guaranteed or verified fixes, and community advice is always kept distinct from verified solutions.
- **History:** Records of previous scans, findings, retests, and side-by-side comparisons over time.
- **Settings:** Application preferences and diagnostic configuration.

## Dashboard Design

The planned dashboard uses a layered, unconventional composition rather than a standard rectangular grid or decorative heart icon:

- A large, circular, power-style **SCAN** button is positioned at the centre.
- Rectangular component tiles surround the button and collectively form a **heart-shaped arrangement**.
- The tiles intentionally overlap behind the central button, with portions of the rectangles hidden beneath it.
- Each component tile is individually clickable and opens its corresponding diagnostic section.

## Technical Architecture

Fixora is designed as three separate components that communicate with one another:

- **React Frontend:** Provides the website interface, dashboard, diagnostic views, and user interactions.
- **Java + Spring Boot Backend:** Handles application logic, APIs, diagnostic analysis, recommendations, and data management.
- **Windows Diagnostic Agent:** Runs separately on the Windows PC to collect system information and perform supported hardware and software diagnostic operations.

A browser-only website cannot directly perform all low-level Windows diagnostics, so system access and diagnostic execution are isolated within the separate Windows diagnostic agent.

- **Database:** MySQL for storing users, scan records, findings, and diagnostic history.
- **Version Control:** Git.

## Technology Stack

- **Language:** Java
- **Backend:** Spring Boot
- **Frontend:** React
- **Database:** MySQL
- **Build management:** Maven
- **Version control:** Git
- **Target operating system:** Windows

## Project Structure

The repository currently contains only the top-level directory layout and this README. None of the components listed below have been implemented yet.

```text
Fixora/
├── frontend/
├── backend/
├── windows-agent/
├── docs/
└── README.md
```

## Safety and Reliability

Fixora is guided by the following principles:

- **Safe, bounded tests:** Diagnostic routines remain within defined operational limits.
- **No destructive actions:** Tests must not damage hardware, alter critical data, or overwrite user files.
- **Safety cutoffs:** Tests stop automatically when defined safety limits are reached.
- **Explicit approval:** Users must explicitly approve any potentially risky system modification before it is attempted.
- **Evidence-based reporting:** Findings are grounded in collected system evidence rather than unsupported conclusions.
- **Clear source separation:** Community suggestions are always clearly separated from official guidance and verified solutions.

## Development Status

Fixora is currently in its initial development stage. Only the foundational project directories and documentation outline exist at this time. All features, workflows, dashboard elements, and architectural components described in this README represent the intended product design rather than completed functionality.
