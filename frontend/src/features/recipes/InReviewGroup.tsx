import { useCallback, useEffect, useEffectEvent, useRef, useState } from 'react';
import { isOpen, listSubmissions, type SubmissionSummary } from '../submissions/submissionsApi';
import { usePolling } from '../submissions/usePolling';
import { EntryCard } from './EntryCard';
import './recipes.css';

/** The longest wait between two looks while something is being reviewed (research R11). */
const MAX_POLL_DELAY_MS = 5_000;

interface Entries {
  items: SubmissionSummary[];
  hasMore: boolean;
  /** How many pages are shown. */
  pages: number;
}

/**
 * The owner's unfinished entries above My Recipes (010 FR-010, contracts/ui-screens.md). It keeps
 * watching while hidden, so a finished recipe still appears in a filtered list.
 */
export function InReviewGroup({
  hidden,
  onCount,
  onEntryLeft,
}: {
  hidden: boolean;
  /** The number of entries shown, once known. */
  onCount: (count: number) => void;
  /** An entry is no longer unfinished: its recipe may now be in the list. */
  onEntryLeft: () => void;
}) {
  const [entries, setEntries] = useState<Entries | null>(null);
  const [moreBusy, setMoreBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const shown = useRef<SubmissionSummary[]>([]);

  const report = useEffectEvent((items: SubmissionSummary[]) => {
    const remaining = new Set(items.map((item) => item.id));
    const left = shown.current.some((item) => !remaining.has(item.id));
    shown.current = items;
    onCount(items.length);
    if (left) {
      onEntryLeft();
    }
  });
  useEffect(() => {
    if (entries !== null) {
      report(entries.items);
    }
  }, [entries]);

  /** Reads the first `pages` pages; null if one of them could not be read. */
  const read = useCallback(async (pages: number): Promise<Entries | null> => {
    const items: SubmissionSummary[] = [];
    let hasMore = false;
    for (let page = 0; page < pages; page++) {
      const outcome = await listSubmissions(page);
      if (!outcome.ok) {
        return null;
      }
      const known = new Set(items.map((item) => item.id));
      items.push(...outcome.value.items.filter((item) => !known.has(item.id)));
      hasMore = outcome.value.hasMore;
      if (!hasMore) {
        break;
      }
    }
    return { items, hasMore, pages };
  }, []);

  useEffect(() => {
    let cancelled = false;
    void read(1).then((next) => {
      if (!cancelled) {
        // A list that cannot be read is left out; the recipes below still work.
        setEntries(next ?? { items: [], hasMore: false, pages: 1 });
      }
    });
    return () => {
      cancelled = true;
    };
  }, [read]);

  const pages = entries?.pages ?? 1;
  const refresh = useCallback(async () => {
    const next = await read(pages);
    if (next !== null) {
      setEntries(next);
    }
  }, [pages, read]);
  usePolling(
    refresh,
    entries?.items.some((item) => isOpen(item.status)) ?? false,
    undefined,
    MAX_POLL_DELAY_MS,
  );

  async function showMore() {
    setMoreBusy(true);
    setError(null);
    const next = await read(pages + 1);
    setMoreBusy(false);
    if (next === null) {
      setError('The rest could not be loaded. Try again.');
    } else {
      setEntries(next);
    }
  }

  if (hidden || entries === null || entries.items.length === 0) {
    return null;
  }
  const count = `${String(entries.items.length)}${entries.hasMore ? '+' : ''}`;
  return (
    <section className="in-review stack" aria-labelledby="in-review-title">
      <h2 id="in-review-title" className="section-title">
        In review ({count})
      </h2>
      <ul className="entry-cards">
        {entries.items.map((item) => (
          <EntryCard key={item.id} entry={item} />
        ))}
      </ul>
      {error !== null && <p className="notice notice--warning">{error}</p>}
      {entries.hasMore && (
        <div className="form__actions">
          <button
            type="button"
            className="button button--quiet"
            aria-disabled={moreBusy ? true : undefined}
            onClick={() => {
              if (!moreBusy) {
                void showMore();
              }
            }}
          >
            {moreBusy ? 'Loading…' : 'Show more'}
          </button>
        </div>
      )}
    </section>
  );
}
