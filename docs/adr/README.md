# Architecture Decision Records

Significant architecture and technology decisions for CookNote. Each record is short,
dated and immutable once accepted: to change a decision, add a new ADR that supersedes it
and update the status of the old one.

| ADR | Title | Status |
|---|---|---|
| [0001](0001-documentation-hierarchy.md) | Documentation hierarchy | Accepted |
| [0002](0002-monorepo-and-backend-structure.md) | Monorepo layout and single backend module | Accepted |
| [0003](0003-java-toolchain.md) | Java 25 LTS, pinned JDK and Maven Wrapper | Accepted |
| [0004](0004-local-development-environment.md) | Local development with Docker Compose PostgreSQL | Accepted |
| [0005](0005-recipe-analyzer-abstraction.md) | Recipe analyzer abstraction with deterministic fake | Accepted |
| [0006](0006-server-side-session-authentication.md) | Server-side session authentication | Accepted |
| [0007](0007-async-ai-processing.md) | Asynchronous AI processing with PostgreSQL-backed jobs | Accepted |
| [0008](0008-branching-strategy.md) | Branching strategy | Superseded by 0013 |
| [0009](0009-recipe-duration-representation.md) | Recipe duration representation | Accepted |
| [0010](0010-ci-and-license-deferred.md) | CI/CD deferred; license required before public release | Accepted |
| [0011](0011-data-consistency-privacy-deletion.md) | Data consistency for privacy changes, deletion and bookmarks | Accepted |
| [0012](0012-first-admin-bootstrap.md) | Local first-admin bootstrap | Accepted |
| [0013](0013-branching-from-master.md) | Feature branches from master | Accepted |
| [0014](0014-api-error-format.md) | API error format (RFC 9457 problem details, `/api/v1`) | Accepted |
| [0015](0015-photo-processing-webp-imageio.md) | Photo processing with webp-imageio (libwebp) | Accepted |
| [0016](0016-frontend-design-system.md) | Frontend design system ("Seed packet") and bundled fonts | Proposed |
| [0017](0017-live-ai-analyzer-claude-haiku.md) | Live recipe analysis with Claude Haiku 5.5 through Spring AI | Superseded by 0018 |
| [0018](0018-provider-agnostic-ai-analysis.md) | Recipe analysis with any language model through Spring AI | Accepted |
| [0019](0019-remove-fake-analyzer.md) | Remove the fake analyzer; analysis needs a configured model | Proposed |

**Statuses:** Proposed → Accepted → (Superseded by ADR-NNNN | Deprecated).
Only the project owner moves an ADR to Accepted.

New ADRs copy [`template.md`](template.md) and take the next number.
