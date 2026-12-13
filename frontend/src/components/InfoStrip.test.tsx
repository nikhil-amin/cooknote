import { render, screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { InfoStrip } from './InfoStrip';

function cells(): [string | null, Element | null][] {
  return screen.getAllByRole('term').map((term) => [term.textContent, term.nextElementSibling]);
}

describe('InfoStrip', () => {
  it('shows each label over its value, in order', () => {
    render(
      <InfoStrip
        items={[
          { label: 'Total', value: '30 min' },
          { label: 'Updated', value: 'yesterday' },
        ]}
      />,
    );

    expect(cells().map(([label, value]) => [label, value?.textContent])).toEqual([
      ['Total', '30 min'],
      ['Updated', 'yesterday'],
    ]);
    expect(screen.getAllByRole('definition')).toHaveLength(2);
  });

  it('says "Not given" for a missing value, so every strip keeps its cells', () => {
    render(
      <InfoStrip
        items={[
          { label: 'Total', value: null },
          { label: 'Updated', value: 'today' },
        ]}
      />,
    );

    const [total] = cells();
    expect(total?.[1]).toHaveTextContent('Not given');
  });

  it('leaves out items without a value when asked', () => {
    const { container } = render(
      <InfoStrip
        omitEmpty
        items={[
          { label: 'Preparation time', value: '10 minutes' },
          { label: 'Servings', value: null },
        ]}
      />,
    );

    expect(cells().map(([label]) => label)).toEqual(['Preparation time']);
    expect(within(container).queryByText('Servings')).not.toBeInTheDocument();
    expect(within(container).queryByText('Not given')).not.toBeInTheDocument();
  });

  it('separates the label and value with a space for text readers', () => {
    const { container } = render(<InfoStrip items={[{ label: 'Total', value: '30 min' }]} />);

    expect(container).toHaveTextContent('Total 30 min');
  });
});
