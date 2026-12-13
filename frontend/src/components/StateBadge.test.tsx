import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { StateBadge, type BadgeState } from './StateBadge';

describe('StateBadge', () => {
  it.each<[BadgeState, string]>([
    ['IN_REVIEW', 'In review'],
    ['NEEDS_ATTENTION', 'Needs attention'],
    ['PRIVATE', 'Private'],
    ['PUBLIC', 'Public'],
  ])('shows %s as "%s" with a decorative icon', (state, word) => {
    const { container } = render(<StateBadge state={state} />);

    const badge = screen.getByText(word);
    expect(badge).toBeVisible();
    const icon = container.querySelector('svg');
    expect(icon).not.toBeNull();
    expect(icon).toHaveAttribute('aria-hidden', 'true');
    expect(container.firstElementChild).toHaveTextContent(word);
  });
});
