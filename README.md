# CookNote 🍳

### Your recipes, your way.

CookNote is an AI-powered digital recipe notebook that helps you capture, organize, save and share your favourite recipes.

Instead of manually formatting recipes, simply describe how you cook in natural language. CookNote uses AI to transform your description into a structured recipe that you can review, edit and save.

## ✨ Planned MVP Features

- AI-powered recipe creation from natural-language descriptions.
- Extraction of ingredients, quantities and cooking instructions, preserving your own measurements.
- Private personal recipe collection.
- Public recipe publishing and discovery.
- Bookmark recipes from other users.
- Simple public user profiles.
- Optional finished-dish photos.
- Admin area for monitoring and retrying AI analysis.

## 🛠️ Technology

| Area | Choice |
|---|---|
| Frontend | React, TypeScript, Vite |
| Backend | Java 25 (LTS), Spring Boot, Maven Wrapper |
| Database | PostgreSQL with Flyway migrations |
| Local environment | Docker Desktop + Docker Compose |
| AI | Provider-independent analyzer; deterministic fake during the MVP |

Rationale for each choice is recorded in [docs/adr/](docs/adr/README.md).

## 🏗️ Repository Layout

CookNote is a monorepo with a React frontend and a single Java backend application.

```text
backend/    Spring Boot application (one Maven module)      — not yet created
frontend/   React + TypeScript + Vite application           — not yet created
docs/       Product requirements and architecture decisions
specs/      Spec Kit feature specifications                 — created per feature
.specify/   Spec Kit configuration, templates and constitution
```

## 🚧 Project Status

Pre-implementation. Product requirements and architecture decisions are documented; no application code exists yet.
Development proceeds feature by feature using [GitHub Spec Kit](https://github.com/github/spec-kit).

Local setup instructions will be added with the project foundation feature.

## 📖 Documentation

| Document | Purpose |
|---|---|
| [Product requirements](docs/product/requirements.md) | MVP scope, functional requirements, business rules, exclusions |
| [Architecture decisions](docs/adr/README.md) | Technology and architecture decision records |
| [Constitution](.specify/memory/constitution.md) | Permanent engineering principles |

## 📄 License

Not yet selected. A license will be chosen before any public release ([ADR-0010](docs/adr/0010-ci-and-license-deferred.md)).
