import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { RecipePhotoImage } from './RecipePhotoImage';
import { photo } from './testData';

describe('RecipePhotoImage', () => {
  it('shows the display version with its size and the recipe name as alt text', () => {
    render(<RecipePhotoImage photo={photo()} recipeName="Paneer Butter Masala" seed="paneer" />);

    const image = screen.getByRole('img', { name: 'Photo of Paneer Butter Masala' });
    expect(image).toHaveAttribute('src', photo().displayUrl);
    expect(image).toHaveAttribute('width', '1600');
    expect(image).toHaveAttribute('height', '1200');
  });
});
