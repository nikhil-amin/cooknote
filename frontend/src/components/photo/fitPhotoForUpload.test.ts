import { describe, expect, it, vi } from 'vitest';
import {
  type DecodedImage,
  fitPhotoForUpload,
  type ImageTools,
  UPLOAD_LIMIT_BYTES,
} from './fitPhotoForUpload';

function fileOf(bytes: number, name = 'dish.png', type = 'image/png'): File {
  return new File([new Uint8Array(bytes)], name, { type, lastModified: 1700000000000 });
}

function tools(width: number, height: number, sizes: number[]) {
  const closed = vi.fn();
  const image: DecodedImage = { width, height, close: closed };
  const encode = vi.fn<ImageTools['encode']>(() =>
    Promise.resolve(new Blob([new Uint8Array(sizes.shift() ?? 0)], { type: 'image/jpeg' })),
  );
  const decode = vi.fn(() => Promise.resolve(image));
  return { tools: { decode, encode } satisfies ImageTools, decode, encode, closed };
}

describe('fitPhotoForUpload', () => {
  it('sends a photo under the limit as it is', async () => {
    const file = fileOf(UPLOAD_LIMIT_BYTES);
    const fake = tools(4000, 3000, []);

    expect(await fitPhotoForUpload(file, fake.tools)).toBe(file);
    expect(fake.decode).not.toHaveBeenCalled();
  });

  it('draws a large photo again as a smaller JPEG', async () => {
    const fake = tools(4000, 3000, [1_000_000]);

    const fitted = await fitPhotoForUpload(fileOf(UPLOAD_LIMIT_BYTES + 1), fake.tools);

    expect(fitted.type).toBe('image/jpeg');
    expect(fitted.name).toBe('dish.jpg');
    expect(fitted.size).toBe(1_000_000);
    expect(fake.encode).toHaveBeenCalledWith(expect.anything(), 2560, 1920, 0.9);
    expect(fake.closed).toHaveBeenCalled();
  });

  it('tries smaller sizes until the photo fits', async () => {
    const fake = tools(3000, 6000, [UPLOAD_LIMIT_BYTES + 10, 2_000_000]);

    const fitted = await fitPhotoForUpload(fileOf(5_000_000), fake.tools);

    expect(fitted.size).toBe(2_000_000);
    expect(fake.encode).toHaveBeenLastCalledWith(expect.anything(), 1024, 2048, 0.85);
  });

  it('keeps a small image at its own size', async () => {
    const fake = tools(800, 600, [500_000]);

    await fitPhotoForUpload(fileOf(4_000_000), fake.tools);

    expect(fake.encode).toHaveBeenCalledWith(expect.anything(), 800, 600, 0.9);
  });

  it('sends the original when the browser cannot read it, so the server explains why', async () => {
    const file = fileOf(4_000_000);
    const decode = vi.fn(() => Promise.reject(new Error('not an image')));

    expect(await fitPhotoForUpload(file, { decode, encode: vi.fn() })).toBe(file);
  });

  it('sends the original when no size fits', async () => {
    const file = fileOf(4_000_000);
    const big = UPLOAD_LIMIT_BYTES + 1;
    const fake = tools(9000, 9000, [big, big, big]);

    expect(await fitPhotoForUpload(file, fake.tools)).toBe(file);
    expect(fake.encode).toHaveBeenCalledTimes(3);
  });
});
