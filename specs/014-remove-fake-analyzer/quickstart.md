# Quickstart: Remove the Fake Analyzer

Validation guide for feature 014. Commands are from [CLAUDE.md](../../CLAUDE.md).

## 1. Automated checks

```powershell
cd backend;  .\mvnw verify            # unit + Testcontainers ITs against the simulated provider
cd frontend; npm run lint; npm run format:check; npm test; npm run build
```

Expected: all pass. No test contacts a live provider, because the `test` profile forces the
simulated one (research R7).

Leftover check (SC-003). Run it from the root; the only matches allowed are noted in research R11:

```powershell
git grep -n -i "fake" -- backend/src/main frontend/src
```

## 2. Not configured (US1, US2)

1. In `.env`, leave `COOKNOTE_ANALYZER` empty, then run
   `powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1`.
2. The backend log shows `Analysis: not set up; entries wait until COOKNOTE_ANALYZER is set`.
3. Sign in and open Add Recipe. The notice says AI analysis is not set up.
4. Add a recipe. It shows in My Recipes under In review and is still waiting after a minute. Open
   it: the same notice is shown, and you can edit and delete it.
5. As an administrator, open `/admin`. The dashboard says AI analysis is not set up.
6. Set `COOKNOTE_ANALYZER=fake` and restart. The app starts and logs a warning that the fake
   analyzer was removed.
7. Configure your provider (for example Groq), restart, and the waiting recipe is analysed. **Owner
   only: this makes a live call.**

## 3. End-to-end run with the simulated provider (US4)

```powershell
powershell -ExecutionPolicy Bypass -File scripts\stop-local.ps1
powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1 -Simulated
cd frontend; npm run test:e2e
```

Expected: all specs pass, including AI failure and retry, admin retry and account deletion. The
admin specs need `COOKNOTE_E2E_ADMIN_USERNAME`/`PASSWORD` as before.

To check the guard, start without `-Simulated` and run `npm run test:e2e`. The run stops at once
with "The running app is not using the simulated provider", and no recipe is submitted.

## 4. Accuracy evaluation (owner only)

With no analyzer configured, `.\mvnw -Pai-eval test` stops with "nothing to evaluate". With a
provider configured, it runs as before.
