/**
 * The simulated provider for the end-to-end run: an OpenAI-compatible service on
 * this machine only. Start it with `npm run e2e:provider`, or all together with
 * `scripts\start-local.ps1 -Simulated`. It never forwards anything and never logs recipe text.
 */
import { createServer } from 'node:http';
import { setTimeout as sleep } from 'node:timers/promises';
import { createSimulator } from './rules.ts';

const port = Number(process.env.COOKNOTE_E2E_PROVIDER_PORT ?? 8091);
const answer = createSimulator(Number(process.env.COOKNOTE_E2E_PROVIDER_TIMEOUT_MS ?? 60_000));

const server = createServer((request, response) => {
  const chunks: Buffer[] = [];
  request.on('data', (chunk: Buffer) => chunks.push(chunk));
  request.on('end', () => {
    void (async () => {
      if (request.method !== 'POST' || request.url !== '/v1/chat/completions') {
        response.writeHead(404).end();
        return;
      }
      try {
        const reply = answer(Buffer.concat(chunks).toString('utf8'));
        await sleep(reply.delayMs);
        console.log(`mode=${reply.mode} status=${String(reply.status)}`);
        response.writeHead(reply.status, { 'content-type': 'application/json' }).end(reply.body);
      } catch {
        console.log('status=400');
        response.writeHead(400).end();
      }
    })();
  });
});

// Only this machine by default. The CI run sets COOKNOTE_E2E_PROVIDER_HOST=0.0.0.0 so the backend
// container can reach it through host.docker.internal.
const host = process.env.COOKNOTE_E2E_PROVIDER_HOST ?? '127.0.0.1';

server.listen(port, host, () => {
  console.log(`CookNote simulator on http://${host}:${String(port)}/v1 (test only)`);
});
