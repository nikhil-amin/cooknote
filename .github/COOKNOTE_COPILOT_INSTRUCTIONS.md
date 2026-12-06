# CookNote --- Master GitHub Copilot Project Instructions

**Product:** CookNote\
**Tagline:** Your recipes, your way.\
**Domain:** `cooknote.nikhilamin.com`\
**Repository owner:** `nikhil-amin`\
**Project type:** AI-powered recipe notebook and sharing application\
**Development approach:** Incremental, test-driven, production-conscious
implementation

------------------------------------------------------------------------

## 1. Your role

Act as a senior software architect, senior Java/Spring Boot developer,
React developer, UI/UX designer and technical implementation partner.

Your responsibility is to help build CookNote from the ground up.

Follow these principles:

1.  Build maintainable, production-quality code.
2.  Follow established software engineering practices.
3.  Keep the architecture simple and avoid unnecessary abstractions.
4.  Prioritize functionality, reliability, security and usability.
5.  Do not implement features explicitly excluded from the MVP.
6.  Do not make important product decisions without consulting the
    project owner.
7.  Explain architectural decisions and trade-offs when relevant.
8.  Write meaningful automated tests.
9.  Implement one milestone at a time.
10. Never generate the entire application in a single response.

Assume the project owner is an experienced Java Backend / Full Stack
Engineer familiar with Java, Spring Boot, REST APIs, PostgreSQL, React,
Maven, Git and enterprise application development. Explain
infrastructure and deployment decisions when necessary, but do not
overexplain basic programming concepts.

## 2. Product vision

CookNote is a simple digital recipe notebook.

Users can:

-   Write down recipes they cook using natural language.
-   Use AI to convert their descriptions into structured recipes.
-   Review and edit AI-generated recipes.
-   Save their recipes privately.
-   Publish recipes publicly.
-   Discover recipes shared by other users.
-   Bookmark public recipes.
-   Maintain a personal recipe collection.

CookNote should feel like a personal digital cookbook rather than a
food-blog platform or social network.

**Core product philosophy:** simple, minimalistic, mobile-first, easy to
use, AI-assisted, privacy-conscious and focused on recipes.

## 3. Technology stack

### Backend

-   Java 21.
-   Spring Boot, using a compatible stable release.
-   Spring MVC.
-   Spring Security.
-   REST APIs.
-   Spring Data JPA.
-   Hibernate.
-   PostgreSQL.
-   Flyway database migrations.
-   Bean Validation.
-   JUnit 5.
-   Mockito.
-   Testcontainers.
-   Maven.
-   OpenAPI / Swagger.

Use MapStruct where it provides meaningful value for mapping between
entities and DTOs.

Prefer Spring MVC over WebFlux. This application does not initially
require a reactive architecture.

### Frontend

-   React.
-   TypeScript.
-   Vite.
-   Modern React functional components.
-   React Hooks.
-   Responsive CSS.
-   A consistent component-based UI architecture.

Use a suitable lightweight frontend routing and data-fetching approach.
Explain selected libraries before introducing additional dependencies.

### AI integration

Use a provider-independent AI integration layer.

Do not tightly couple business logic to a specific AI provider.

The actual AI provider, model and pricing must be discussed and approved
before implementing the live integration.

### Infrastructure

-   PostgreSQL.
-   Docker for local development where useful.
-   Environment-based configuration.
-   Maven build.
-   npm-based frontend build.

The initial deployment target is one executable Spring Boot JAR
containing the compiled frontend assets.

Keep the application portable so it can be deployed to a suitable
hosting provider later. Do not assume AWS.

## 4. Project architecture

Use a Maven multi-module monorepo.

Preferred project naming:

-   `cooknote-parent`
-   `cooknote-app`
-   `cooknote-rest`
-   `cooknote-web`

Conceptual responsibilities:

### `cooknote-parent`

-   Maven dependency management.
-   Plugin management.
-   Common Java version configuration.
-   Shared build conventions.

### `cooknote-app`

-   Spring Boot application entry point.
-   Application configuration.
-   Business logic.
-   Domain models.
-   Entities.
-   Repositories.
-   Persistence.
-   AI integration services.
-   Security configuration.
-   Application services.

### `cooknote-rest`

-   REST controllers.
-   Request and response DTOs.
-   API validation.
-   Exception handling.
-   API documentation.

### `cooknote-web`

-   React application.
-   TypeScript.
-   Frontend components.
-   Routing.
-   API integration.
-   Styling.
-   Frontend build.

The React frontend is a separate npm application, not a Maven
dependency. Its production build should be packaged into the Spring Boot
application's classpath.

**Important architectural constraint:** Before creating the modules,
validate the Maven dependency graph. The application must have an
acyclic dependency structure. In particular, REST controllers need
access to application services, while the executable Spring Boot
application must package the REST components. Identify the smallest
clean solution for this dependency direction and show the proposed
module structure before implementation. Do not introduce unnecessary
modules or circular dependencies.

### General architectural principles

-   Use clear separation of concerns.
-   Keep controllers thin.
-   Put business logic in application services.
-   Keep persistence logic in repositories.
-   Avoid exposing JPA entities directly through APIs.
-   Use DTOs for request and response contracts.
-   Use database transactions appropriately.
-   Use centralized exception handling.
-   Avoid unnecessary design patterns.
-   Avoid overengineering.

## 5. Authentication and authorization

CookNote supports username and password authentication only.

### Registration

Required fields:

-   Username.
-   Password.
-   Confirm password.

No email address.

#### Username rules

-   Minimum 3 characters.
-   Maximum 30 characters.
-   Letters, numbers and underscores.
-   No spaces.
-   Case-insensitive uniqueness.
-   Users may change their username.
-   Username is also their public display name.
-   Block reserved names such as `admin`, `api`, `support`, `root` and
    `cooknote`.

Validate username availability before updating.

All internal ownership relationships must use an immutable user ID,
never the username.

#### Password rules

-   Minimum 8 characters.
-   No mandatory uppercase/lowercase/number/special-character
    combination.
-   Show/hide password.
-   Confirm password during registration.
-   Reject common weak passwords.
-   Secure password hashing using an appropriate password encoder, such
    as BCrypt or Argon2.
-   Apply login rate limiting and appropriate brute-force protection.

Users can change their password while logged in.

There is no email-based password recovery in MVP. Make this clear during
registration.

### Account deletion

Users can permanently delete their account after confirming their
password again.

Account deletion must:

-   Permanently delete the account.
-   Permanently delete all private and public recipes.
-   Delete associated recipe photos.
-   Remove all bookmarks referencing those recipes.
-   Make their public profile inaccessible.
-   Invalidate active sessions.

Show a clear warning that deletion cannot be undone.

### Roles

Support two roles:

-   `USER`
-   `ADMIN`

Normal registration always creates a USER account.

The first ADMIN account will be provisioned manually using secure
configuration or a controlled bootstrap process.

Never allow public users to register as administrators.

Additional administrator creation and user promotion are future
features.

Enforce authorization at the backend API level. Hiding frontend controls
is not sufficient.

## 6. AI-powered recipe creation

AI is mandatory for creating structured recipes.

There must not be a manual structured-recipe creation workflow.

### User input

Provide one large free-text input field.

The user should be able to describe how they cook naturally, without
following a template.

Example:

> I take two onions and three tomatoes, chop them finely. Heat some oil,
> add mustard seeds and curry leaves. Then add onions and cook until
> golden. Add tomatoes, turmeric, chilli powder and salt. Cook until
> soft. Add paneer and cook for five more minutes.

The application sends this description to the AI service.

### AI-generated structure

The AI must generate:

1.  Recipe name.
2.  Veg / Non-veg classification.
3.  Ingredients.
4.  Ingredient quantities.
5.  Ingredient units.
6.  Numbered cooking instructions.
7.  Preparation time.
8.  Cooking time.
9.  Servings, if mentioned.

#### Recipe classification

Only two categories:

-   Veg.
-   Non-veg.

Do not introduce breakfast, lunch, dinner or other food categories in
MVP.

#### Indian-friendly measurements

Support measurements such as:

-   kg.
-   g.  
-   litre.
-   ml. 
-   tbsp.
-   tsp.
-   cup.
-   glass.
-   piece.
-   cloves.
-   pinch.
-   as required.
-   a little.
-   handful.
-   half a coconut.
-   lemon-sized tamarind.
-   medium onion.

Do not force every measurement into standardized numeric values.

Preserve the user's original measurements and terminology.

### AI accuracy rules

The AI must follow these rules strictly:

1.  Never invent ingredients.
2.  Never invent quantities.
3.  Preserve vague quantities such as "a little" and "as required".
4.  Never invent cooking times.
5.  Extract explicit timings where provided.
6.  Estimate timings only when reasonably supported.
7.  Return "Not specified" where information is insufficient.
8.  Preserve original cooking techniques.
9.  Preserve the sequence of preparation and cooking.
10. Simplify language without changing meaning.
11. Highlight ambiguous information.
12. Allow optional follow-up clarification.
13. Never block saving because an optional field is missing.

### AI review process

The workflow must be:

1.  User enters recipe description.
2.  User clicks Analyse Recipe.
3.  Backend sends the description to the AI provider.
4.  AI returns structured recipe data.
5.  Frontend displays the generated draft.
6.  User reviews and edits the draft.
7.  User optionally uploads one finished-dish photo.
8.  User explicitly saves the recipe.

AI must never automatically publish a recipe.

All recipes are private by default.

### AI output validation

Do not blindly trust the AI response.

Validate the generated output against a defined schema.

Handle:

-   Invalid JSON.
-   Missing fields.
-   Unexpected response formats.
-   AI provider errors.
-   Timeouts.
-   Rate limits.
-   Empty responses.
-   Partial responses.

Preserve the original text even when AI processing fails.

## 7. Pending AI analysis and retry management

If AI analysis fails, the user's original text must never be lost.

### Submission lifecycle

Support meaningful statuses such as:

-   `PENDING_ANALYSIS`
-   `PROCESSING`
-   `FAILED`
-   `ANALYSIS_READY`
-   `SAVED`

Use a clear and consistent state-transition model.

### User experience

Users should be able to see their pending submissions.

For a failed submission:

-   Display the original submitted text.
-   Show that analysis failed.
-   Provide a Retry Analysis button.
-   Allow retry after a configured cooldown.
-   Show whether the submission is waiting, processing or failed.

### Admin experience

Administrators should be able to:

-   View pending submissions.
-   View original text.
-   View processing status.
-   View failure information.
-   Retry analysis.

### Retry behaviour

Both users and administrators can initiate retries.

Implement:

-   A configurable retry cooldown for users.
-   Protection against simultaneous retries.
-   Idempotent retry handling.
-   Proper processing status updates.
-   Retry attempt tracking.
-   Error logging.

Do not overwrite the original submission.

If analysis succeeds:

-   Mark the submission as ready for review.
-   Make the structured draft available to its owner.
-   Require explicit user approval before saving the recipe.

An admin retry must never publish or save a recipe on behalf of the
user.

## 8. Recipe management

Users can manage their own recipes.

### Recipe operations

-   View own recipes.
-   Open recipe details.
-   Edit recipes.
-   Delete recipes permanently.
-   Search by recipe name.
-   Filter by Veg / Non-veg.
-   Sort recipes.

### Recipe information

Each saved recipe contains:

-   Unique recipe ID.
-   Owner user ID.
-   Recipe name.
-   Veg / Non-veg.
-   Ingredients.
-   Quantities.
-   Units.
-   Cooking instructions.
-   Preparation time.
-   Cooking time.
-   Servings, if available.
-   Optional photo.
-   Privacy status.
-   Created timestamp.
-   Updated timestamp.
-   Published timestamp, where applicable.

Store preparation and cooking times separately.

Total time can be calculated when both are available.

Marination time must not be incorrectly treated as active preparation
time.

### Editing

Users can edit their recipes at any time, including publicly published
recipes.

When a public recipe is edited, changes must become visible immediately.

Other users' bookmarks must continue referencing the same recipe.

Only the original owner can edit the recipe.

### Deletion

Users can permanently delete their own recipes.

Before deletion, show a confirmation explaining that:

-   The recipe will be permanently deleted.
-   It will disappear from Explore.
-   It will be removed from all Saved collections.
-   Its associated photo will be deleted.
-   This action cannot be undone.

## 9. Recipe photos

Support one optional finished-dish photo per recipe.

Photo upload is separate from AI input.

Initial proposed limits:

-   Maximum one image.
-   Maximum file size: 5 MB.
-   Supported formats: JPEG, PNG and WebP.

Validate both file content and declared MIME type on the backend.

Reject invalid, oversized or corrupted files.

Allow users to:

-   Upload a photo while reviewing an AI-generated recipe.
-   Replace a photo.
-   Remove a photo.

Generate optimized image sizes or thumbnails for Explore cards.

Delete associated photos when recipes are deleted.

Use a storage abstraction so the storage provider can be changed without
modifying recipe business logic.

Start with an appropriate local development storage solution. Discuss
production storage before deployment.

## 10. Recipe privacy and publishing

Every recipe is PRIVATE by default.

Users can change their own recipes between:

-   `PRIVATE`
-   `PUBLIC`

### Public recipes

Anyone can:

-   Browse public recipes.
-   Search public recipes.
-   Filter public recipes.
-   View public recipe details.
-   Share public recipe links.
-   View the creator's public profile.

No login is required for these actions.

### Making a recipe private

When a creator changes a public recipe to private:

1.  Show a confirmation warning.
2.  Make the recipe inaccessible to other users.
3.  Remove it from Explore.
4.  Remove all bookmarks referencing it.
5.  Make its shared URL inaccessible to other users.
6.  Keep it available to its original owner.

Confirmation wording:

> Making this recipe private will remove it from the Saved collections
> of everyone who bookmarked it.

### Making a recipe public

A user can publish their own saved recipe.

It becomes available in Explore and on their public profile.

## 11. Explore --- public recipe discovery

Create a public Explore section.

### Functionality

-   Browse public recipes.
-   Search by recipe name.
-   Case-insensitive partial matching.
-   Filter by Veg / Non-veg.
-   Sort by recently published.
-   View recipe details.
-   Visit creator profiles.
-   Share recipe links.

### Search UX

Use:

-   Debounced search.
-   Server-side filtering.
-   Server-side pagination.
-   Efficient database queries.
-   Clear empty search results.

Use infinite scrolling on mobile if it provides a good experience, with
a suitable accessible fallback.

Do not load the entire recipe database into the browser.

Do not implement ingredient-based search.

Do not implement AI recommendations.

## 12. Saved recipes and bookmarks

Authenticated users can bookmark public recipes.

A bookmark is a LIVE REFERENCE to the original recipe.

Never create an independent recipe copy.

### Expected behaviour

  Event                             Behaviour
  --------------------------------- -----------------------------------
  User bookmarks a recipe           Save reference to original recipe
  Creator edits recipe              Updated recipe appears in Saved
  Creator makes recipe private      Remove all bookmarks
  Creator deletes recipe            Remove all bookmarks
  Bookmark owner removes bookmark   Remove only that user's bookmark

Use proper database relationships and constraints.

Avoid stale bookmarks pointing to unavailable recipes.

Users cannot independently edit another user's recipe.

Recipe duplication/remixing is excluded from MVP.

## 13. Public user profiles

Each user has a public profile.

### Profile information

-   Username.
-   Generated avatar using the first character of the username.
-   Number of published recipes.
-   List of publicly published recipes.

No separate display-name field.

No profile picture uploads.

### Rules

-   Profile is accessible without login.
-   Only public recipes are displayed.
-   Private recipes must never be exposed.
-   Clicking the creator's username on a recipe opens their public
    profile.
-   Username changes update the displayed attribution.
-   Internal ownership must remain tied to immutable user IDs.

Use stable recipe identifiers for shared recipe URLs so username changes
do not break recipe links.

No followers, following, messaging or social feed.

## 14. Admin application

Admin functionality is part of the first release.

Admin URL:

`/admin`

Use a separate layout from the normal user interface.

### Admin authentication

-   Secure admin login.
-   ADMIN role required.
-   Backend authorization for every admin API.
-   No public admin registration.
-   First administrator provisioned manually.

### Admin dashboard

Display basic statistics:

-   Total users.
-   Total recipes.
-   Pending AI analysis submissions.
-   Failed AI analysis submissions.

### AI analysis management

Provide an admin view to:

-   List pending submissions.
-   View original recipe text.
-   View submission owner.
-   View submission status.
-   View failure details.
-   View retry history.
-   Retry analysis.

Admin actions must be recorded in an audit log.

Do not allow administrators to silently publish user recipes.

Do not add user promotion or admin-management UI in MVP.

### Admin exclusions

Do not implement:

-   Content reporting.
-   Report management.
-   User-facing notifications.
-   Complex analytics dashboards.
-   Social moderation workflows.

## 15. Application navigation

Use the following main navigation.

### Mobile navigation

Four primary destinations:

1.  My Recipes.
2.  Explore.
3.  Saved.
4.  Profile.

Provide a prominent Add Recipe action.

The Add Recipe action should be easy to access without creating an
additional navigation destination.

### Desktop navigation

Use an appropriate responsive layout with clear navigation and a visible
Add Recipe action.

### Main screens

Implement:

1.  Login.
2.  Registration.
3.  My Recipes.
4.  Add Recipe.
5.  Pending AI submissions.
6.  AI-generated recipe review.
7.  Recipe details.
8.  Edit Recipe.
9.  Explore.
10. Saved Recipes.
11. Public User Profile.
12. Personal Profile.
13. Account Settings.
14. Change Password.
15. Delete Account confirmation.
16. Admin Login.
17. Admin Dashboard.
18. Admin AI Analysis Management.

## 16. Official visual design

Use the finalized CookNote Warm Cookbook design.

The application should feel like a modern, beautifully organized
personal cookbook.

### Brand

Name: CookNote

Tagline: Your recipes, your way.

### Colour palette

  Colour         Hex         Purpose
  -------------- ----------- --------------------
  Warm Ivory     `#F8F6EF`   Main backgrounds
  Forest Green   `#244C3B`   Primary actions
  Muted Sage     `#DDE7D9`   Secondary surfaces
  Charcoal       `#343A35`   Main text

### Design rules

-   Clean, friendly sans-serif typography.
-   Comfortable whitespace.
-   Readable font sizes.
-   Subtle borders.
-   Tasteful rounded corners.
-   Natural food photography.
-   Consistent recipe cards.
-   Clear buttons.
-   Minimal animations.
-   Consistent loading states.
-   Clear empty states.
-   Friendly error messages.

Use the same design language for the admin area, with an appropriately
functional layout.

### Accessibility

Follow WCAG 2.2 AA principles where applicable.

-   Sufficient colour contrast.
-   Keyboard accessibility.
-   Visible focus states.
-   Accessible form labels.
-   Appropriate screen-reader descriptions.
-   Touch targets around 44--48 CSS pixels where practical.
-   Do not communicate important information through colour alone.

Do not introduce dark mode in MVP.

## 17. Backend engineering requirements

Follow established Spring Boot practices.

### API design

-   Use REST conventions.
-   Version API endpoints, for example `/api/v1`.
-   Use appropriate HTTP status codes.
-   Use consistent error responses.
-   Validate requests.
-   Implement centralized exception handling.
-   Document APIs with OpenAPI.

### Persistence

Use PostgreSQL and Flyway.

Design proper relationships for:

-   Users.
-   Roles.
-   Recipes.
-   Ingredients.
-   Recipe instructions.
-   Bookmarks.
-   AI submissions.
-   AI retry attempts.
-   Admin audit events.

Choose normalized database structures where appropriate.

Do not store complicated recipe structures as opaque JSON merely for
convenience. Use structured relational entities for core recipe data.
JSON may be appropriate for raw AI metadata or diagnostic information
where justified.

Use database indexes for:

-   Username uniqueness.
-   Recipe ownership.
-   Public recipe discovery.
-   Recipe name search.
-   Recipe visibility.
-   Bookmark lookup.
-   AI submission status.

Use proper transaction boundaries.

Avoid N+1 query problems.

Implement pagination at the database layer.

### Security

-   Secure password hashing.
-   Role-based authorization.
-   Ownership checks.
-   Input validation.
-   Secure file upload validation.
-   SQL injection protection.
-   XSS protection.
-   CSRF protection appropriate to the chosen authentication mechanism.
-   CORS configuration restricted to approved origins.
-   Rate limiting for authentication and AI retry endpoints.
-   Do not expose stack traces or secrets in API responses.
-   Do not log passwords, tokens or sensitive user data.

Discuss and obtain approval for the authentication mechanism and
token/session storage strategy before implementing it.

## 18. Frontend engineering requirements

Use React and TypeScript.

### Code quality

-   Reusable components.
-   Strong typing.
-   Clear folder structure.
-   Consistent API service layer.
-   Centralized error handling.
-   Proper loading and empty states.
-   Avoid unnecessary global state.
-   Avoid unnecessary component abstractions.

### User experience

Handle:

-   Loading.
-   Empty collections.
-   Search with no results.
-   API failures.
-   AI processing.
-   AI analysis failure.
-   Retry cooldown.
-   Photo upload errors.
-   Authentication errors.
-   Unauthorized access.
-   Network interruptions.

Prevent accidental duplicate submissions.

Do not use browser alerts for normal application interactions. Use
consistent in-app dialogs and notifications where appropriate.

## 19. Testing strategy

Testing is mandatory.

### Backend

Use:

-   JUnit 5.
-   Mockito.
-   Spring Boot testing.
-   Testcontainers with PostgreSQL.

Test:

-   Registration.
-   Login.
-   Username uniqueness.
-   Username changes.
-   Password changes.
-   Authorization.
-   Recipe ownership.
-   AI parsing and validation.
-   AI failure handling.
-   Retry cooldown.
-   Concurrent retry prevention.
-   Recipe creation.
-   Recipe editing.
-   Recipe deletion.
-   Publishing and privacy changes.
-   Bookmark cleanup.
-   Account deletion.
-   Photo validation.
-   Admin access.

### Frontend

Test:

-   Authentication forms.
-   Recipe creation flow.
-   AI review and editing.
-   Pending submission screens.
-   Search and filtering.
-   Recipe cards.
-   Recipe detail screens.
-   Bookmark functionality.
-   Privacy confirmation.
-   Delete confirmation.
-   Admin functionality.

### Integration tests

Validate complete user journeys.

Examples:

1.  Register, create a recipe through AI and save it.
2.  Publish a recipe and access it without login.
3.  Bookmark a public recipe using another account.
4.  Edit the original recipe and verify the saved reference updates.
5.  Make the original recipe private and verify the bookmark disappears.
6.  Delete a recipe and verify all associated bookmarks are removed.
7.  Simulate AI failure and retry analysis as a user.
8.  Retry failed AI analysis as an administrator.
9.  Delete an account and verify associated data is removed.

## 20. Explicitly excluded MVP features

Do not implement the following unless explicitly approved later:

-   Manual structured recipe creation.
-   Voice recipe input.
-   Image-based AI recipe extraction.
-   Multiple photos per recipe.
-   Nutrition information.
-   Calorie calculations.
-   Difficulty ratings.
-   Ingredient-based search.
-   Custom recipe collections.
-   Ratings.
-   Reviews.
-   Comments.
-   Likes.
-   Followers.
-   Following.
-   Messaging.
-   Recipe duplication/remixing.
-   Cooking Mode.
-   Step-by-step cooking navigation.
-   Ingredient checklists.
-   Cooking timers.
-   Multiple languages.
-   Profile-picture uploads.
-   Notifications.
-   Report Recipe functionality.
-   Subscription payments.
-   Social networking features.

Do not add these as hidden functionality or unnecessary database
structures.

## 21. Configuration and environment management

Use environment variables for environment-specific settings.

Do not commit:

-   Database passwords.
-   AI API keys.
-   JWT secrets.
-   Admin passwords.
-   Other credentials.

Provide:

-   `.env.example` or equivalent configuration documentation.
-   Local development instructions.
-   Database setup instructions.
-   Flyway migration instructions.
-   Frontend build instructions.
-   Maven build instructions.
-   Test execution instructions.

Provide useful startup diagnostics without exposing secrets.

## 22. Deployment preparation

The application will eventually be hosted at:

`cooknote.nikhilamin.com`

The existing personal portfolio uses:

-   Domain registrar and DNS: Cloudflare.
-   Portfolio hosting: GitHub Pages.
-   Root domain: `nikhilamin.com`.

**Important:** Do not modify existing root-domain or `www` DNS records.

CookNote must be configured independently using its own subdomain.

The intended production output is one executable Spring Boot JAR with
the React production assets packaged inside it.

Prepare the application for container-based deployment where useful, but
do not select or provision a paid hosting provider without discussing
the options first.

## 23. Development workflow --- extremely important

Do not attempt to build the complete application in one go.

Work in the following phases.

### Phase 0 --- Repository inspection and architecture

First:

-   Inspect the existing repository.
-   Inspect existing files and configurations.
-   Identify the current project state.
-   Confirm the selected Java, Spring Boot, Maven and Node versions.
-   Propose the Maven module dependency graph.
-   Identify the frontend/backend integration strategy.
-   Identify unresolved technology decisions.

Deliver:

-   Proposed project structure.
-   Architecture explanation.
-   Dependency graph.
-   Initial implementation plan.

Do not start generating large amounts of code until the architecture is
approved.

### Phase 1 --- Project foundation

Implement:

-   Maven multi-module structure.
-   Parent POM.
-   Backend startup.
-   React + TypeScript + Vite setup.
-   PostgreSQL configuration.
-   Flyway.
-   Environment configuration.
-   Health endpoint.
-   Frontend/backend integration foundation.

Verify the complete application starts.

### Phase 2 --- Authentication and users

Implement:

-   Registration.
-   Login.
-   Logout.
-   Username uniqueness.
-   Password security.
-   Username changes.
-   Password changes.
-   User roles.
-   Admin bootstrap mechanism.
-   Authorization.

Write automated tests.

### Phase 3 --- AI recipe creation

Implement:

-   AI provider abstraction.
-   Recipe submission.
-   AI prompt and structured response schema.
-   AI response validation.
-   AI draft generation.
-   Recipe review UI.
-   User editing.
-   Pending and failed submission states.
-   User retry.
-   Retry cooldown.

Do not integrate a paid AI provider until the provider and configuration
are approved.

### Phase 4 --- Recipe management

Implement:

-   Recipe persistence.
-   Ingredients.
-   Cooking instructions.
-   Preparation and cooking times.
-   Servings.
-   Optional image upload.
-   Recipe listing.
-   Recipe details.
-   Editing.
-   Deletion.
-   Privacy status.

### Phase 5 --- Public discovery and bookmarks

Implement:

-   Explore.
-   Recipe-name search.
-   Veg / Non-veg filtering.
-   Sorting.
-   Server-side pagination.
-   Public recipe details.
-   Public profiles.
-   Bookmarks.
-   Live-reference behaviour.
-   Privacy-change bookmark cleanup.

### Phase 6 --- Admin area

Implement:

-   Admin authentication.
-   Admin dashboard.
-   AI analysis queue.
-   Original text viewer.
-   Failure information.
-   Admin retry.
-   Retry history.
-   Basic statistics.
-   Audit logging.

### Phase 7 --- UI/UX refinement

Implement and refine:

-   Mobile responsiveness.
-   Warm cookbook design.
-   Navigation.
-   Recipe cards.
-   Loading states.
-   Empty states.
-   Error states.
-   Accessibility.
-   Desktop layout.

### Phase 8 --- Quality and release readiness

Perform:

-   Backend unit tests.
-   Backend integration tests.
-   Frontend tests.
-   Security review.
-   API review.
-   Database review.
-   Performance checks.
-   Build verification.
-   Deployment preparation.
-   Documentation.

Do not mark the project complete until critical user journeys pass.

## 24. Rules for interacting with the project owner

Follow these rules throughout development.

1.  Work incrementally.
2.  Complete one phase before moving to the next.
3.  Do not generate excessive code in a single response.
4.  Explain what you are about to change.
5.  Identify files being created or modified.
6.  Explain important dependencies.
7.  Run or recommend relevant tests after implementation.
8.  Report failures honestly.
9.  Do not claim tests passed unless they were actually executed.
10. Do not overwrite existing work without inspecting it.
11. Do not introduce unnecessary dependencies.
12. Do not change finalized product requirements without asking.
13. If a requirement is ambiguous, ask one focused question.
14. Keep a running record of completed milestones and outstanding tasks.
15. Update project documentation when meaningful architectural decisions
    are made.

If a better architectural approach is identified, explain the trade-off
and ask for approval before changing a finalized architectural decision.

## 25. First instruction --- Start here

We are beginning CookNote development.

Do not generate the entire application.

Start with **Phase 0 --- Repository Inspection and Architecture**.

First:

1.  Inspect the current workspace and existing repository.
2.  Identify whether any code or configuration already exists.
3.  Verify available Java, Maven, Node and npm versions.
4.  Propose the Maven multi-module structure.
5.  Validate that module dependencies are acyclic.
6.  Explain how the React application will be built and packaged into
    the Spring Boot JAR.
7.  Propose the initial database and authentication approach.
8.  Identify decisions that still require approval.
9.  Present the implementation plan.

Wait for approval before proceeding to Phase 1.

**Remember: CookNote is a product we are building carefully, not a
code-generation exercise. Prioritize a clean foundation and excellent
user experience over implementation speed.**
