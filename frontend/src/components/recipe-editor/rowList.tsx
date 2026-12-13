import { useEffect, useRef } from 'react';
import { Icon } from '../icons/Icon';

let nextId = 0;

/** A key that stays with a row while it moves, so React keeps its inputs and focus. */
export function newRowKey(prefix: string): string {
  nextId += 1;
  return `${prefix}-${String(nextId)}`;
}

/** `list` with the item at `from` moved to `to`. */
export function moveItem<T>(list: readonly T[], from: number, to: number): T[] {
  const copy = [...list];
  copy.splice(to, 0, ...copy.splice(from, 1));
  return copy;
}

export type RowAction = 'up' | 'down' | 'remove' | 'first-field';

/**
 * Moves focus after the list re-renders: to the moved row's same button, to the next row (or
 * the Add button) after a removal, or to a new row's first field (contracts/ui-screens.md).
 */
export function useRowFocus() {
  const elements = useRef(new Map<string, HTMLElement>());
  const pending = useRef<string | null>(null);

  useEffect(() => {
    if (pending.current !== null) {
      elements.current.get(pending.current)?.focus();
      pending.current = null;
    }
  });

  return {
    ref:
      (target: string) =>
      (element: HTMLElement | null): void => {
        if (element === null) {
          elements.current.delete(target);
        } else {
          elements.current.set(target, element);
        }
      },
    focusAfterRender: (target: string) => {
      pending.current = target;
    },
  };
}

export function capitalise(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

export interface RowButtonsProps {
  /** Accessible name of the row, e.g. "onions" or "step 2". */
  label: string;
  index: number;
  count: number;
  rowKey: string;
  refFor: (target: string) => (element: HTMLElement | null) => void;
  onMove: (from: number, to: number) => void;
  onRemove: (index: number) => void;
}

/**
 * Move up, Move down and Remove for one row. The visible text starts the accessible name
 * ("Move up onions"), so speech users can say what they see (WCAG 2.5.3). At the ends the move buttons are marked
 * `aria-disabled` rather than disabled, so a row moved to an end keeps focus on its button.
 */
export function RowButtons({
  label,
  index,
  count,
  rowKey,
  refFor,
  onMove,
  onRemove,
}: RowButtonsProps) {
  const first = index === 0;
  const last = index === count - 1;
  return (
    <div className="editor-row__actions">
      <button
        ref={refFor(`${rowKey}:up`)}
        type="button"
        className="button button--secondary button--small"
        aria-disabled={first ? true : undefined}
        onClick={() => {
          if (!first) {
            onMove(index, index - 1);
          }
        }}
      >
        <Icon name="up" />
        Move up <span className="visually-hidden">{label}</span>
      </button>
      <button
        ref={refFor(`${rowKey}:down`)}
        type="button"
        className="button button--secondary button--small"
        aria-disabled={last ? true : undefined}
        onClick={() => {
          if (!last) {
            onMove(index, index + 1);
          }
        }}
      >
        <Icon name="down" />
        Move down <span className="visually-hidden">{label}</span>
      </button>
      <button
        ref={refFor(`${rowKey}:remove`)}
        type="button"
        className="button button--secondary button--small"
        onClick={() => {
          onRemove(index);
        }}
      >
        <Icon name="trash" />
        Remove <span className="visually-hidden">{label}</span>
      </button>
    </div>
  );
}
