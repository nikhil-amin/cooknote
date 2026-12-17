import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { COVER_TINTS, coverTint, PhotoThumbnail } from './PhotoThumbnail';
import { photo } from './testData';

describe('PhotoThumbnail', () => {
  it('shows the thumbnail version as a decorative, lazily loaded image', () => {
    const { container } = render(<PhotoThumbnail photo={photo()} seed="dal" />);

    const image = container.querySelector('img');
    expect(image).toHaveAttribute('src', photo().thumbnailUrl);
    expect(image).toHaveAttribute('alt', '');
    expect(image).toHaveAttribute('loading', 'lazy');
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.queryByTestId('photo-placeholder')).not.toBeInTheDocument();
  });

  it('shows the placeholder when there is no photo', () => {
    const { container } = render(<PhotoThumbnail photo={null} seed="dal" />);

    expect(container.querySelector('img')).toBeNull();
    expect(screen.getByTestId('photo-placeholder')).toHaveAttribute('aria-hidden', 'true');
  });

  it('falls back to the placeholder when the image cannot be loaded', () => {
    const { container } = render(<PhotoThumbnail photo={photo()} seed="dal" />);

    fireEvent.error(container.querySelector('img') as HTMLImageElement);

    expect(container.querySelector('img')).toBeNull();
    expect(screen.getByTestId('photo-placeholder')).toBeInTheDocument();
  });

  it('gives each recipe its own spice cover, the same one every time', () => {
    const seeds = ['a', 'b', 'c', 'paneer', 'dal', 'chicken', '0b9e2a3b'];
    const tints = seeds.map(coverTint);

    expect(seeds.map(coverTint)).toEqual(tints);
    tints.forEach((tint) => {
      expect(tint).toBeGreaterThanOrEqual(1);
      expect(tint).toBeLessThanOrEqual(COVER_TINTS);
    });
    expect(new Set(tints).size).toBeGreaterThan(1);
  });

  it('colours the placeholder by its seed', () => {
    render(<PhotoThumbnail photo={null} seed="dal" />);

    expect(screen.getByTestId('photo-placeholder')).toHaveClass(
      `photo-placeholder--tint-${String(coverTint('dal'))}`,
    );
  });
});
