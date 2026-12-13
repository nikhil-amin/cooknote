import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { FoodMark } from './FoodMark';

describe('FoodMark', () => {
  it('shows Veg in words with a dot mark', () => {
    const { container } = render(<FoodMark classification="VEG" />);

    expect(screen.getByText('Veg')).toBeVisible();
    const symbol = container.querySelector('.food-mark__symbol');
    expect(symbol).toHaveAttribute('data-shape', 'dot');
    expect(symbol).toHaveAttribute('aria-hidden', 'true');
  });

  it('shows Non-veg in words with a triangle mark', () => {
    const { container } = render(<FoodMark classification="NON_VEG" />);

    expect(screen.getByText('Non-veg')).toBeVisible();
    expect(container.querySelector('.food-mark__symbol')).toHaveAttribute('data-shape', 'triangle');
  });

  it('keeps the word for assistive technology when the label is not shown', () => {
    render(
      <p data-testid="holder">
        <FoodMark classification="NON_VEG" withLabel={false} />
      </p>,
    );

    const word = screen.getByText('Non-veg');
    expect(word).toHaveClass('visually-hidden');
    expect(screen.getByTestId('holder')).toHaveTextContent('Non-veg');
  });
});
