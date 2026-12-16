import { existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { defineConfig, devices } from '@playwright/test';

// The root .env holds the local settings, including the administrator the admin journey signs in
// as. Variables already set in the environment win. A missing file is fine.
const envFile = fileURLToPath(new URL('../.env', import.meta.url));
if (existsSync(envFile)) {
  process.loadEnvFile(envFile);
}

// Runs against an already-running app (database, backend, frontend); it starts no servers. The app
// must use the simulated provider, which the global setup checks. CI runs it (the e2e job in
// .github/workflows/ci.yml); docs/testing.md shows how to do the same locally.
export default defineConfig({
  testDir: 'e2e',
  // *.test.ts files under e2e belong to Vitest.
  testMatch: '**/*.spec.ts',
  globalSetup: './e2e/global-setup.ts',
  forbidOnly: true,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: process.env.COOKNOTE_E2E_BASE_URL ?? 'http://localhost:8081',
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
