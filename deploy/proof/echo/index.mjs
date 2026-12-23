// Throwaway function for deploy/proof/proof.sh: answers with what it received.
//   ?wait=SECONDS   answer late       ?status=CODE   answer with that status       ?image=1   a 2 MB image
import { createHash } from 'node:crypto';

const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex');
const clamp = (value, low, high) => Math.min(high, Math.max(low, Number(value) || low));

// Bytes that don't compress, the same on every call.
function imageBytes() {
  const blocks = [];
  for (let i = 0; i < 65536; i++) {
    blocks.push(createHash('sha256').update(String(i)).digest());
  }
  return Buffer.concat(blocks);
}

export const handler = async (event) => {
  // Only Amplify knows this part of the path, so a request without it came straight to the public address.
  const prefix = `/${process.env.EDGE_SECRET}/`;
  if (!process.env.EDGE_SECRET || !event.rawPath.startsWith(prefix)) {
    return { statusCode: 403, headers: { 'content-type': 'application/json' }, body: '{"code":"NOT_THROUGH_AMPLIFY"}' };
  }
  const query = event.queryStringParameters ?? {};
  if (query.wait) {
    await new Promise((resolve) => setTimeout(resolve, clamp(query.wait, 0, 55) * 1000));
  }
  if (query.image) {
    const image = imageBytes();
    return {
      statusCode: 200,
      headers: { 'content-type': 'image/webp', 'cache-control': 'private, no-store', 'x-proof-sha256': sha256(image) },
      isBase64Encoded: true,
      body: image.toString('base64'),
    };
  }
  const body = Buffer.from(event.body ?? '', event.isBase64Encoded ? 'base64' : 'utf8');
  return {
    statusCode: clamp(query.status ?? 200, 200, 599),
    headers: { 'content-type': 'application/json', 'cache-control': 'no-store' },
    cookies: [
      'PROOF_SESSION=one; Path=/; Secure; HttpOnly; SameSite=Strict',
      'PROOF_XSRF=two; Path=/; Secure; SameSite=Strict',
    ],
    body: JSON.stringify({
      requestId: event.requestContext.requestId,
      method: event.requestContext.http.method,
      path: event.rawPath.slice(prefix.length - 1),
      query: event.rawQueryString,
      sourceIp: event.requestContext.http.sourceIp,
      headers: event.headers,
      cookies: event.cookies ?? [],
      bodyBytes: body.length,
      bodySha256: sha256(body),
    }),
  };
};
