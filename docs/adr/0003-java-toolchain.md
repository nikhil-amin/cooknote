# ADR-0003: Java 25 LTS, pinned JDK and Maven Wrapper

- **Status:** Accepted
- **Date:** 2026-12-06
- **Deciders:** Project owner

## Context

The original document specified Java 21. The development machine has JDK 26 (a
non-LTS release) and no global Maven installation.

## Decision

- Java **25 LTS** for the backend.
- The JDK version is pinned in the build (compiler release and an enforced version
  range) and documented for local setup.
- Maven is invoked only through the committed **Maven Wrapper** (`mvnw` / `mvnw.cmd`);
  no global Maven is required.
- The latest stable Spring Boot release compatible with Java 25 is selected and
  recorded during the architecture planning of the foundation feature.
- The Node.js version for the frontend is pinned likewise (version file and `engines`).

## Consequences

- A Java 25 JDK must be installed locally (JDK 26 will not satisfy the pinned range).
- Builds are reproducible across machines and ready for future CI.

## Alternatives considered

- Java 21 LTS: older LTS with no benefit for a new project.
- JDK 26: non-LTS, short support window.
- Gradle: viable, but Maven matches owner expertise.
