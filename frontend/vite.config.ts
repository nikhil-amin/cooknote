import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

// Ports come from the root .env (shared with Docker Compose and the backend). They are read here
// for dev-server and proxy configuration only; no COOKNOTE_ value is exposed to client code,
// because Vite only exposes variables with its own VITE_ prefix.
export default defineConfig(({ mode }) => {
  // Either setting may be absent, so lookups are typed as possibly undefined.
  const env: Partial<Record<string, string>> = {
    ...loadEnv(mode, '..', 'COOKNOTE_'),
    ...pickCookNoteEnv(process.env),
  };
  const backendPort = Number(env.COOKNOTE_BACKEND_PORT ?? 8080);
  const frontendPort = Number(env.COOKNOTE_FRONTEND_PORT ?? 5173);

  return {
    plugins: [react()],
    server: {
      port: frontendPort,
      strictPort: true,
      proxy: {
        '/api': `http://localhost:${String(backendPort)}`,
      },
    },
  };
});

function pickCookNoteEnv(source: NodeJS.ProcessEnv): Record<string, string> {
  const result: Record<string, string> = {};
  for (const [key, value] of Object.entries(source)) {
    if (key.startsWith('COOKNOTE_') && value !== undefined && value !== '') {
      result[key] = value;
    }
  }
  return result;
}
