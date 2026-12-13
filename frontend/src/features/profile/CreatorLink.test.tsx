import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { CreatorLink } from './CreatorLink';

function show(username: string) {
  return render(
    <MemoryRouter>
      <p>
        <CreatorLink username={username} />
      </p>
    </MemoryRouter>,
  );
}

describe('CreatorLink', () => {
  it('reads "by" and links the username to the profile', () => {
    const { container } = show('asha_cooks');

    expect(container).toHaveTextContent('by asha_cooks');
    const link = screen.getByRole('link', { name: 'asha_cooks, view profile' });
    expect(link).toHaveTextContent('asha_cooks');
    expect(link).toHaveAttribute('href', '/cooks/asha_cooks');
  });

  it('can leave out "by" when a label already says it (011 packet strip)', () => {
    const { container } = render(
      <MemoryRouter>
        <p>
          <CreatorLink username="ravi" withBy={false} />
        </p>
      </MemoryRouter>,
    );

    expect(container).toHaveTextContent(/^ravi$/);
    expect(screen.getByRole('link', { name: 'ravi, view profile' })).toBeVisible();
  });

  it('keeps underscores and letter case in the address', () => {
    show('_Chef_K_');

    expect(screen.getByRole('link')).toHaveAttribute('href', '/cooks/_Chef_K_');
  });
});
