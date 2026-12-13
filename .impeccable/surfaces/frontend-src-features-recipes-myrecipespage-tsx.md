---
version: 1
slug: "frontend-src-features-recipes-myrecipespage-tsx"
primary_target: "frontend/src/features/recipes/MyRecipesPage.tsx"
related_targets: ["frontend/src"]
---

# Surface brief: CookNote app (redesign, feature 011)

- **Scope**: every screen of the web app (signed-in, signed-out, admin), led by My Recipes. Spec: specs/011-ui-redesign/spec.md.
- **Mode**: Operate (phone first).
- **Audience and job**: home cooks keeping their own recipes; find a recipe fast and read it in a kitchen; write a new one as easily as a note.
- **Quality bar**: Apple's own apps (Notes, Reminders) for finish; must not feel plain or template-like.
- **Constraints**: the four Warm Cookbook colours are binding (PRODUCT.md); presentation only; no dark mode or other §8 exclusions; WCAG 2.2 AA, 44 px targets, `.form-summary` class kept for tests.
- **Open decisions**: none for the direction; implementation choices in specs/011-ui-redesign/research.md.

## Direction contract

**THESIS:** A recipe collection kept like a kitchen garden's seed packets: every recipe is a tidy printed packet (picture window above, ruled information strip below), so the shelf reads at a glance. It refuses the generic white-card recipe feed and the cream-and-serif "cookbook" costume.

**OWN-WORLD:** Ivory ground, forest green as the printed ink (primary actions, selected states, the strip labels), sage as the packet stock for secondary surfaces, charcoal text. Friendly grotesk with optical sizes for titles and reading text; a semi-condensed face in tracked capitals for labels, strips, chips and navigation only. One hairline weight for every rule. Packet cards: white stock, 16 px corners, 4:3 picture window, three-cell ruled strip (Prep, Cook, Serves). Veg and Non-veg drawn as the square food mark (dot or triangle). Unfinished entries are dashed "unsealed" packets; needs-attention is solid with the error colour and words.

**STORY:** The cook opens the app and sees their shelf: what is still being reviewed, then their recipes. They search or tap Veg/Non-veg, open a packet, and read ingredients and steps at arm's length. Adding a recipe is one round forest button away.

**FIRST VIEWPORT:** Phone, 390 x 844: small tracked "CookNote" wordmark, 34 px "My Recipes" title with a count line, a search field with a sort button, three chips (All, Veg, Non-veg), the "In review" row of dashed packets, then a two-column grid of packet cards. Bottom tab bar: My Recipes, Explore, round raised forest Add Recipe action in the centre, Saved, Profile. Desktop: same shelf in three to four columns inside a 72 rem frame with a top bar carrying the same destinations and a labelled Add Recipe button.

**FORM:** Seed packet, grounded candidate 6 of 7 (assigned by the roll); seed:245c8da160ce4c7a. Raises kept: destructive actions isolated by space and outlined until focused; whole-card reflow only; one hairline weight; one named state vocabulary using the existing words (In review, Needs attention, Private, Public); four type sizes with rank by weight and capitals; states readable without colour (dashed waiting, solid saved, struck unavailable).

**FINISH:** "unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance"
