# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Primary: home cooks writing down the dishes they cook at home, mostly for themselves. They
describe a recipe in their own words (title, ingredients, method, often with informal
Indian-style measurements such as "a little", "lemon-sized tamarind", "1 glass") and want it
kept as a tidy, structured recipe they can find and cook from later. Most use a phone, often in
or near the kitchen.

Secondary: signed-out visitors browsing public recipes and cooks' public profiles (Explore), and
signed-in users saving other people's public recipes. One operator role (`ADMIN`) monitors and
retries AI analysis.

## Product Purpose

CookNote is a personal digital cookbook ("Your recipes, your way."). A user writes a recipe in
natural language; an AI analyzer turns it into a structured recipe (name, Veg/Non-veg,
ingredients with the user's own quantities, numbered steps, optional times and servings) that is
saved privately. The user edits it like any other recipe and may publish it. Success: writing a
recipe down is quick and effortless, and the collection feels like a well-kept personal cookbook.

## Positioning

A private-first notebook, not a food blog or social network. The AI only structures what the
user wrote: it never invents ingredients, quantities or durations, and keeps the user's own
measurement words. Nothing is published unless the owner chooses to.

## Operating Context

- Adding a recipe: the user writes and leaves; analysis runs in the background and the entry sits
  in an "In review" group in My Recipes until it becomes a private recipe (or fails and can be
  edited/retried).
- Main destinations (FR-NAV-01): My Recipes (home), Explore, Saved, Profile, plus a prominent
  Add Recipe action that is not a fifth destination.
- Other screens: login, registration, recipe details, recipe edit, public recipe view, public
  profile (`/cooks/:username`), account settings (username, password, delete account), admin
  dashboard and submission monitoring, status page.

## Capabilities and Constraints

- React + Vite single-page app talking to a Spring Boot `/api/v1` backend; runs locally for development and on AWS in production.
- One optional finished-dish photo per recipe (served as WebP display ≤1600 px and thumbnail
  ≤400 px).
- Classification is only Veg or Non-veg.
- Explicit MVP exclusions (requirements §8) must not appear in the UI, including: dark mode,
  ratings/comments/likes, followers or feeds, cooking mode/step navigation/timers (the
  ingredient checklist and Read aloud on the recipe page are the exception, see
  `docs/product.md`),
  nutrition, difficulty, multiple photos, profile pictures, notifications, multiple languages.
- No password recovery; usernames are the public display name (no email collected).
- Redesign scope confirmed by the owner (2026-12-13): every screen, including the admin area.

## Brand Commitments

- Name: CookNote. Tagline: "Your recipes, your way."
- "Warm Cookbook" palette is binding (requirements §6.5, confirmed by the owner 2026-12-13):
  Warm Ivory `#F8F6EF` (backgrounds), Forest Green `#244C3B` (primary actions), Muted Sage
  `#DDE7D9` (secondary surfaces), Charcoal `#343A35` (main text).
- Requirements also ask for: clean, friendly sans-serif type; comfortable whitespace; subtle
  borders; tasteful rounded corners; natural food photography; consistent recipe cards; minimal
  animation; in-app dialogs and notices instead of browser alerts.
- Philosophy: simple, minimalistic, mobile-first, easy to use, privacy-conscious, focused on
  recipes.
- The "Kitchen counter" look (decision 0025, accepted 2026-12-18) adds a handwritten face for titles,
  a chilli accent and six spice tints for photo-less covers, and longer decorative motion that
  stops under reduced motion. The four Warm Cookbook colours stay the base; see `DESIGN.md`.

## Evidence on Hand

- No logo, illustrations, stock photography, testimonials or marketing copy exist. Do not
  fabricate any.
- Photos are only those users upload of their own dishes; many recipes have no photo.

## Product Principles

1. The recipe is the hero; chrome stays quiet.
2. Writing a recipe down should feel as easy as jotting a note.
3. Private by default; publishing is always the owner's deliberate choice.
4. Respect the cook's own words and measurements.
5. Phone first, and comfortable to read at arm's length in a kitchen.

## Accessibility & Inclusion

WCAG 2.2 AA (NFR-A11Y-01): sufficient contrast, keyboard access, visible focus, labelled forms,
screen-reader descriptions, touch targets around 44–48 CSS px, no information by colour alone.
Every screen handles loading, empty, no-results, API failure, AI processing/failure, retry
cooldown, photo upload errors, auth errors, unauthorized access and network interruptions.
