# ADR-0016: Frontend design system ("Seed packet") and bundled fonts

- **Status:** Proposed
- **Date:** 2026-12-13
- **Deciders:** Project owner

## Context

Feature 011 (`specs/011-ui-redesign`) redesigns every screen of the web app. The old frontend had
no shared type, spacing or component rules: photos could fill the whole phone screen, fields were
oversized, and each feature stylesheet defined its own variants. Requirements §6.5 binds the four
Warm Cookbook colours (ivory, forest, sage, charcoal) and asks for a clean, friendly sans-serif.
The app must run locally with no third-party requests (NFR-DEV-01, Constitution IV). The owner
chose the visual direction "Seed packet" in the Impeccable decision round on 2026-12-13.

## Decision

- **Styling stays plain CSS on custom properties.** `frontend/src/styles/tokens.css` holds every
  design value (colour roles, four type sizes, space, radius, one hairline, elevation, layout,
  motion). `styles/components.css` holds the shared components (buttons, chips, packet card,
  info strip, food mark, state badge, empty state, notices, dialogs, skeletons). Feature
  stylesheets keep only screen layout and use tokens only. Raw hex values, px font sizes and
  ad-hoc shadows outside `tokens.css` are defects.
- **Direction: "Seed packet".** Each recipe is a printed packet: a 4:3 picture window above a
  ruled information strip. Labels are tracked capitals in forest ink; unfinished entries are
  dashed packets. Every state is shown in words or icons, never colour alone. Icons are authored
  inline SVG in one `Icon` component (no icon library).
- **Two OFL-1.1 fonts are bundled from npm**: `@fontsource-variable/bricolage-grotesque`
  (titles and reading text, `opsz` + `wght` axes) and `@fontsource/barlow-semi-condensed`
  500/600/700 (labels, chips, info strip, navigation). Only the Latin woff2 files are declared
  (`styles/fonts.css`), about 146 KB in total, with metric-adjusted local fallbacks.
- **`DESIGN.md` (repository root) is the design record.** It is written from the shipped build
  and later features follow it. The Impeccable working files (`PRODUCT.md`, `.impeccable/`) record
  how the direction was chosen.

## Consequences

- One token file and one component stylesheet are the single place to change the look; later
  features reuse the shared components (`FoodMark`, `StateBadge`, `InfoStrip`, `EmptyState`,
  `Icon`) instead of adding variants.
- Two runtime dependencies are added. They contain only font files and CSS; updates are reviewed
  with the other dependencies. The OFL allows redistribution with the app and does not affect the
  choice of the app's own licence (OD-02).
- Fonts are served by the app itself, so there is no CDN request and no tracking.
- The redesign is presentation-only: routes, API calls, accessible names and copy are unchanged,
  except the card strip's "Not given" (owner-approved).

## Alternatives considered

- Tailwind CSS or another utility framework: a new build tool and vocabulary for a small app.
- CSS Modules: renames across about 55 components with little gain over tokens.
- A component library: heavy, and it fights the chosen direction.
- System font stack: renders differently on each platform and reads as the generic template the
  owner ruled out.
- Google Fonts CDN: a runtime third-party request.
- Hand-copied font files: unversioned, with licence files easy to lose.
