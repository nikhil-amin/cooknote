import { useEffect, useEffectEvent, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { PageShell } from '../../components/PageShell';
import { SEARCH_MAX } from '../recipes/listQuery';
import { useDebouncedValue } from '../recipes/useDebouncedValue';
import { ExploreCard } from './ExploreCard';
import { listPublicRecipes, type PublicRecipeSummary } from './exploreApi';
import { type ExploreFilters, fromSearchParams, toSearchParams } from './exploreQuery';
import { useInfiniteScroll } from '../../components/useInfiniteScroll';
import '../recipes/recipes.css';
import './explore.css';

const END = 'You’ve reached the end.';
const SEARCH_DELAY_MS = 300;

const TYPE_OPTIONS = [
  { value: null, label: 'All' },
  { value: 'VEG', label: 'Veg' },
  { value: 'NON_VEG', label: 'Non-veg' },
] as const;

/** What the server answered, and for which query (`key`). */
type Load =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | {
      state: 'loaded';
      key: string;
      query: ExploreFilters;
      items: PublicRecipeSummary[];
      nextCursor: string | null;
    };

const recipes = (count: number) => (count === 1 ? 'recipe' : 'recipes');

/** Public recipes from everyone, newest published first (005 FR-012–FR-020). */
export function ExplorePage() {
  const signedIn = useAuth().status === 'signed-in';
  const [searchParams, setSearchParams] = useSearchParams();
  const query = fromSearchParams(searchParams);
  const key = toSearchParams(query).toString();

  const searchRef = useRef<HTMLInputElement>(null);
  const [text, setText] = useState(query.q);
  const [urlText, setUrlText] = useState(query.q);
  // The URL changed from outside the field (a link, Back, Clear): the field follows it.
  if (query.q !== urlText) {
    setUrlText(query.q);
    if (query.q !== text.trim()) {
      setText(query.q);
    }
  }

  function show(next: ExploreFilters, replace = false) {
    setSearchParams(toSearchParams(next), { replace });
  }

  // Typing updates the URL after a pause, replacing the history entry, so Back skips keystrokes.
  const settled = useDebouncedValue(text, SEARCH_DELAY_MS);
  const applySearch = useEffectEvent((value: string) => {
    if (value === text && value.trim() !== query.q) {
      show({ ...query, q: value }, true);
    }
  });
  useEffect(() => {
    applySearch(settled);
  }, [settled]);

  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [moreBusy, setMoreBusy] = useState(false);
  const [moreError, setMoreError] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState('');
  // Set when the button loaded the last page: it disappears, so focus moves to the end message.
  const [focusEnd, setFocusEnd] = useState(false);
  const endRef = useRef<HTMLParagraphElement>(null);
  // State is too slow to stop a second call in the same moment.
  const inFlight = useRef(false);
  // Which first load is current, so a page that arrives late is dropped.
  const generation = useRef(0);

  const loadFirstPage = useEffectEvent((current: number) => {
    const requested = query;
    const requestedKey = key;
    void listPublicRecipes(requested, null).then((outcome) => {
      if (generation.current !== current) {
        return;
      }
      setMoreBusy(false);
      setMoreError(null);
      setFocusEnd(false);
      if (!outcome.ok) {
        setLoad({ state: 'error', message: outcome.failure.message ?? '' });
        return;
      }
      const { items, nextCursor } = outcome.value;
      setLoad({ state: 'loaded', key: requestedKey, query: requested, items, nextCursor });
      setAnnouncement(
        items.length === 0
          ? 'No recipes match'
          : `${String(items.length)} ${recipes(items.length)} shown`,
      );
    });
  });
  // A new search or filter starts again from the first page.
  useEffect(() => {
    const current = ++generation.current;
    inFlight.current = false;
    loadFirstPage(current);
  }, [key, attempt]);

  useEffect(() => {
    if (focusEnd) {
      endRef.current?.focus();
    }
  }, [focusEnd]);

  function restart() {
    setLoad({ state: 'loading' });
    setAttempt((value) => value + 1);
  }

  async function loadMore(fromButton: boolean) {
    if (
      load.state !== 'loaded' ||
      load.key !== key ||
      load.nextCursor === null ||
      inFlight.current
    ) {
      return;
    }
    inFlight.current = true;
    const current = generation.current;
    setMoreBusy(true);
    setMoreError(null);
    const outcome = await listPublicRecipes(load.query, load.nextCursor);
    if (generation.current !== current) {
      return;
    }
    inFlight.current = false;
    setMoreBusy(false);
    if (!outcome.ok) {
      if (outcome.failure.fieldErrors.cursor !== undefined) {
        restart();
        return;
      }
      setMoreError(outcome.failure.message ?? '');
      return;
    }
    const { items, nextCursor } = outcome.value;
    setLoad({ ...load, items: [...load.items, ...items], nextCursor });
    const added = `${String(items.length)} more ${recipes(items.length)} loaded`;
    setAnnouncement(nextCursor === null ? `${added}. ${END}` : added);
    setFocusEnd(fromButton && nextCursor === null);
  }

  function clear() {
    setText('');
    show({ q: '', classification: null });
    searchRef.current?.focus();
  }

  const loaded = load.state === 'loaded' ? load : null;
  const empty = loaded !== null && loaded.items.length === 0 && loaded.nextCursor === null;
  const filtered = loaded !== null && loaded.key !== '';
  const hasMore = loaded !== null && loaded.nextCursor !== null;
  const sentinelRef = useInfiniteScroll(
    () => void loadMore(false),
    hasMore && loaded.key === key && !moreBusy && moreError === null,
  );

  return (
    <PageShell title="Explore" wide>
      <div className="stack">
        <p>Recipes shared by CookNote cooks.</p>

        <search className="recipe-search" role="search">
          <div className="field">
            <label className="field__label" htmlFor="explore-search">
              Search recipes
            </label>
            <input
              ref={searchRef}
              id="explore-search"
              className="field__input"
              type="search"
              maxLength={SEARCH_MAX}
              value={text}
              onChange={(event) => {
                setText(event.target.value);
              }}
            />
          </div>
          <fieldset className="recipe-search__types">
            <legend className="field__label">Show</legend>
            {TYPE_OPTIONS.map((option) => (
              <label key={option.label} className="recipe-search__type">
                <input
                  type="radio"
                  name="type"
                  checked={query.classification === option.value}
                  onChange={() => {
                    show({ q: text, classification: option.value });
                  }}
                />
                {option.label}
              </label>
            ))}
          </fieldset>
        </search>

        <p className="visually-hidden" role="status" data-testid="explore-announcement">
          {announcement}
        </p>

        {load.state === 'loading' && <p role="status">Loading recipes…</p>}
        {load.state === 'error' && (
          <div className="stack">
            <p className="notice notice--warning">{load.message}</p>
            <div className="form__actions">
              <button type="button" className="button button--secondary" onClick={restart}>
                Try again
              </button>
            </div>
          </div>
        )}
        {empty && filtered && (
          <div className="stack">
            <p>No recipes match your search.</p>
            <div className="form__actions">
              <button type="button" className="button button--secondary" onClick={clear}>
                Clear search and filters
              </button>
            </div>
          </div>
        )}
        {empty && !filtered && (
          <div className="stack">
            <p>No recipes have been shared yet.</p>
            {signedIn && (
              <>
                <p>Make one of your recipes public from its page to share it here.</p>
                <p>
                  <Link className="nav-link" to="/">
                    My Recipes
                  </Link>
                </p>
              </>
            )}
          </div>
        )}
        {loaded !== null && loaded.items.length > 0 && (
          <>
            <ul className="recipe-cards">
              {loaded.items.map((item) => (
                <ExploreCard
                  key={item.id}
                  recipe={item}
                  exploreSearch={loaded.key === '' ? '' : `?${loaded.key}`}
                />
              ))}
            </ul>
            {moreError !== null && <p className="notice notice--warning">{moreError}</p>}
            {!hasMore && (
              <p ref={endRef} tabIndex={-1} className="explore-end" data-testid="explore-end">
                {END}
              </p>
            )}
          </>
        )}
        {hasMore && (
          <>
            <div className="form__actions">
              {/* aria-disabled, not disabled, so focus stays here while loading. */}
              <button
                type="button"
                className="button button--secondary"
                aria-disabled={moreBusy ? true : undefined}
                onClick={() => void loadMore(true)}
              >
                {moreBusy ? 'Loading…' : 'Load more'}
              </button>
            </div>
            <div ref={sentinelRef} className="explore-sentinel" aria-hidden="true" />
          </>
        )}
      </div>
    </PageShell>
  );
}
