import { expect } from 'vitest';
import type { RecipePhoto } from './types';

export const PHOTO_ID = '6f1c2d3e-4a5b-4c6d-8e7f-901a2b3c4d5e';

export function photo(overrides: Partial<RecipePhoto> = {}): RecipePhoto {
  return {
    thumbnailUrl: `/api/v1/photos/${PHOTO_ID}/thumbnail`,
    displayUrl: `/api/v1/photos/${PHOTO_ID}/display`,
    width: 1600,
    height: 1200,
    ...overrides,
  };
}

/** A file of the given type and size, for the file chooser. */
export function photoFile(name = 'dish.jpg', type = 'image/jpeg', size = 1024): File {
  const file = new File([new Uint8Array(Math.min(size, 16))], name, { type });
  Object.defineProperty(file, 'size', { value: size });
  return file;
}

/**
 * A card shows the thumbnail version of its photo, or the placeholder without one, and never asks
 * for the display version (008 SC-003).
 */
export function expectCardPhoto(card: HTMLElement, expected: RecipePhoto | null): void {
  const image = card.querySelector('img');
  if (expected === null) {
    expect(image).toBeNull();
    expect(card.querySelector('[data-testid="photo-placeholder"]')).not.toBeNull();
  } else {
    expect(image).toHaveAttribute('src', expected.thumbnailUrl);
    expect(image).toHaveAttribute('alt', '');
  }
  expect(card.innerHTML).not.toContain('/display');
}
