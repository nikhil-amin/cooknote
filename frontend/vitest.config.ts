import { configDefaults, defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    // The rules of the end-to-end simulated provider are unit tested here too.
    include: ['src/**/*.test.{ts,tsx}', 'e2e/simulated-provider/**/*.test.ts'],
    // Playwright specs run with `npm run test:e2e`, never under Vitest.
    exclude: [...configDefaults.exclude, 'e2e/**/*.spec.ts'],
    setupFiles: ['./src/test/setup.ts'],
  },
});
