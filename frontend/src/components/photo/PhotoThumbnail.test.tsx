import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { PhotoThumbnail } from './PhotoThumbnail';
import { photo } from './testData';

describe('PhotoThumbnail', () => {
  it('shows the thumbnail version as a decorative, lazily loaded image', () => {
    const { container } = render(<PhotoThumbnail photo={photo()} />);

    const image = container.querySelector('img');
    expect(image).toHaveAttribute('src', photo().thumbnailUrl);
    expect(image).toHaveAttribute('alt', '');
    expect(image).toHaveAttribute('loading', 'lazy');
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.queryByTestId('photo-placeholder')).not.toBeInTheDocument();
  });

  it('shows the placeholder when there is no photo', () => {
    const { container } = render(<PhotoThumbnail photo={null} />);

    expect(container.querySelector('img')).toBeNull();
    expect(screen.getByTestId('photo-placeholder')).toHaveAttribute('aria-hidden', 'true');
  });

  it('falls back to the placeholder when the image cannot be loaded', () => {
    const { container } = render(<PhotoThumbnail photo={photo()} />);

    fireEvent.error(container.querySelector('img') as HTMLImageElement);

    expect(container.querySelector('img')).toBeNull();
    expect(screen.getByTestId('photo-placeholder')).toBeInTheDocument();
  });
});
