/**
 * Makes a large photo small enough to upload. In production the backend runs on AWS Lambda, which
 * takes requests of at most 6 MB, and a photo travels base64-encoded, so it grows by a third. A photo
 * over {@link UPLOAD_LIMIT_BYTES} is drawn again as a JPEG, at most {@link STEPS}[0] pixels on its
 * longest side (the server keeps at most 1600), and sent instead. Smaller photos go as they are, and
 * so does a photo the browser can't draw, so the server's own checks still decide.
 */

/** 3 MiB: safely under Lambda's limit once encoded, with the recipe text beside it. */
export const UPLOAD_LIMIT_BYTES = 3 * 1024 * 1024;

/** Longest side and JPEG quality, tried in turn until the photo fits. */
export const STEPS: readonly (readonly [number, number])[] = [
  [2560, 0.9],
  [2048, 0.85],
  [1600, 0.8],
];

/** A decoded image: its size, and how to free it. */
export interface DecodedImage {
  width: number;
  height: number;
  close(): void;
}

/** What the browser does; tests pass their own. */
export interface ImageTools {
  decode(file: File): Promise<DecodedImage>;
  encode(image: DecodedImage, width: number, height: number, quality: number): Promise<Blob | null>;
}

const browserTools: ImageTools = {
  // createImageBitmap applies the photo's own orientation (EXIF), as the server does.
  decode: (file) => createImageBitmap(file),
  encode: (image, width, height, quality) =>
    new Promise((resolve) => {
      const canvas = document.createElement('canvas');
      canvas.width = width;
      canvas.height = height;
      const context = canvas.getContext('2d');
      if (context === null) {
        resolve(null);
        return;
      }
      // JPEG has no transparency: transparent parts of a PNG become white, not black.
      context.fillStyle = '#ffffff';
      context.fillRect(0, 0, width, height);
      context.drawImage(image, 0, 0, width, height);
      canvas.toBlob(resolve, 'image/jpeg', quality);
    }),
};

export async function fitPhotoForUpload(
  file: File,
  tools: ImageTools = browserTools,
): Promise<File> {
  if (file.size <= UPLOAD_LIMIT_BYTES) {
    return file;
  }
  let image: DecodedImage;
  try {
    image = await tools.decode(file);
  } catch {
    return file;
  }
  try {
    for (const [edge, quality] of STEPS) {
      const scale = Math.min(1, edge / Math.max(image.width, image.height));
      const width = Math.max(1, Math.round(image.width * scale));
      const height = Math.max(1, Math.round(image.height * scale));
      const blob = await tools.encode(image, width, height, quality);
      if (blob !== null && blob.size <= UPLOAD_LIMIT_BYTES) {
        return new File([blob], jpegName(file.name), {
          type: 'image/jpeg',
          lastModified: file.lastModified,
        });
      }
    }
  } catch {
    return file;
  } finally {
    image.close();
  }
  return file;
}

function jpegName(name: string): string {
  const dot = name.lastIndexOf('.');
  return `${dot > 0 ? name.slice(0, dot) : name}.jpg`;
}
