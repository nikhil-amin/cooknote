/**
 * Stops the run unless the app under test uses the simulated provider, so no journey can ever send
 * a recipe to a real one (014 FR-013, research R9). It registers a throwaway account and reads the
 * entry settings; it submits nothing.
 */
import { type FullConfig, request } from '@playwright/test';
import { PASSWORD, uniqueUsername } from './helpers.ts';

/** `COOKNOTE_AI_PROVIDER_NAME` as scripts\start-local.ps1 -Simulated sets it. */
const SIMULATOR = 'CookNote simulator';

export default async function globalSetup(config: FullConfig) {
  const baseURL = config.projects[0]?.use.baseURL;
  if (baseURL === undefined) {
    throw new Error('playwright.config.ts must set use.baseURL');
  }
  const api = await request.newContext({ baseURL });
  try {
    // The first call sets the CSRF cookie that the registration has to send back.
    await api.get('/api/v1/session');
    const token = (await api.storageState()).cookies.find((cookie) => cookie.name === 'XSRF-TOKEN');
    const registered = await api.post('/api/v1/accounts', {
      headers: { 'X-XSRF-TOKEN': token?.value ?? '' },
      data: {
        username: uniqueUsername('setup'),
        password: PASSWORD,
        passwordConfirmation: PASSWORD,
      },
    });
    const settings = await api.get('/api/v1/submissions/settings');
    if (!registered.ok() || !settings.ok()) {
      throw new Error(
        `Could not check the running app at ${baseURL} (registration ` +
          `${String(registered.status())}, settings ${String(settings.status())}).`,
      );
    }
    const { aiProvider } = (await settings.json()) as { aiProvider: string | null };
    if (aiProvider !== SIMULATOR) {
      throw new Error(
        'The running app is not using the simulated provider. ' +
          'Start it with scripts\\start-local.ps1 -Simulated',
      );
    }
  } finally {
    await api.dispose();
  }
}
