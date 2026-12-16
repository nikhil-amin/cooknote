/**
 * The simulated provider for the end-to-end run: an OpenAI-compatible test service. In CI,
 * deploy/ci/compose.e2e.yml runs it in a container next to the app; `npm run e2e:provider` runs it
 * on this machine. It never forwards anything and never logs recipe text.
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

// Only this machine by default. deploy/ci/compose.e2e.yml sets COOKNOTE_E2E_PROVIDER_HOST=0.0.0.0 so
// the backend container can reach it.
const host = process.env.COOKNOTE_E2E_PROVIDER_HOST ?? '127.0.0.1';

server.listen(port, host, () => {
  console.log(`CookNote simulator on http://${host}:${String(port)}/v1 (test only)`);
});
