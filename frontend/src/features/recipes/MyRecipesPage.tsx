import { useEffect, useEffectEvent, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { FoodSymbol } from '../../components/FoodMark';
import { Icon } from '../../components/icons/Icon';
import { PageShell } from '../../components/PageShell';
import { useNavigationNotice } from '../../components/useNavigationNotice';
import {
  DEFAULT_QUERY,
  fromSearchParams,
  SEARCH_MAX,
  SORT_OPTIONS,
  toSearchParams,
} from './listQuery';
import { InReviewGroup } from './InReviewGroup';
import { RecipeCard } from './RecipeCard';
import {
  listRecipes,
  type RecipeListParams,
  type RecipeSort,
  type RecipeSummary,
  type RecipeVisibility,
} from './recipesApi';
import { useDebouncedValue } from './useDebouncedValue';
import './recipes.css';

const SEARCH_DELAY_MS = 300;

const TYPE_OPTIONS = [
  { value: null, label: 'All' },
  { value: 'VEG', label: 'Veg' },
  { value: 'NON_VEG', label: 'Non-veg' },
] as const;

/** What the server answered, and for which query (`key`). */
type Load =
  | { state: 'loading' }
  | { state: 'error'; key: string; message: string }
  | {
      state: 'loaded';
      key: string;
      filtered: boolean;
      items: RecipeSummary[];
      hasMore: boolean;
      page: number;
    };

function resultCount(count: number): string {
  if (count === 0) {
    return 'No recipes match';
  }
  return `${String(count)} ${count === 1 ? 'recipe' : 'recipes'} shown`;
}

/** My Recipes, the home screen (004 FR-001–FR-006; contracts/ui-screens.md). */
export function MyRecipesPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const query = fromSearchParams(searchParams);
  const key = toSearchParams(query).toString();
  const flash = useNavigationNotice('flash');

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

  function show(next: RecipeListParams, replace = false) {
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

  const loadFirstPage = useEffectEvent((isCurrent: () => boolean) => {
    const requested = query;
    const requestedKey = key;
    void listRecipes(requested, 0).then((outcome) => {
      if (!isCurrent()) {
        return;
      }
      setMoreError(null);
      setLoad(
        outcome.ok
          ? {
              state: 'loaded',
              key: requestedKey,
              filtered: requested.q !== '' || requested.classification !== null,
              items: outcome.value.items,
              hasMore: outcome.value.hasMore,
              page: 0,
            }
          : { state: 'error', key: requestedKey, message: outcome.failure.message ?? '' },
      );
    });
  });
  useEffect(() => {
    let current = true;
    loadFirstPage(() => current);
    return () => {
      current = false;
    };
  }, [key, attempt]);

  async function loadMore() {
    if (load.state !== 'loaded' || load.key !== key || moreBusy) {
      return;
    }
    setMoreBusy(true);
    setMoreError(null);
    const outcome = await listRecipes(query, load.page + 1);
    setMoreBusy(false);
    if (!outcome.ok) {
      setMoreError(outcome.failure.message ?? null);
      return;
    }
    setLoad((previous) => {
      // The query changed while this page was loading: drop it.
      if (previous.state !== 'loaded' || previous.key !== load.key) {
        return previous;
      }
      const known = new Set(previous.items.map((item) => item.id));
      return {
        ...previous,
        items: [...previous.items, ...outcome.value.items.filter((item) => !known.has(item.id))],
        hasMore: outcome.value.hasMore,
        page: previous.page + 1,
      };
    });
  }

  // An entry became a recipe: re-read the pages already shown, without losing the place.
  async function refreshShown() {
    if (load.state !== 'loaded' || load.key !== key) {
      setAttempt((value) => value + 1);
      return;
    }
    const items: RecipeSummary[] = [];
    let hasMore = false;
    for (let page = 0; page <= load.page; page++) {
      const outcome = await listRecipes(query, page);
      if (!outcome.ok) {
        return;
      }
      items.push(...outcome.value.items);
      hasMore = outcome.value.hasMore;
    }
    setLoad((previous) =>
      previous.state === 'loaded' && previous.key === load.key
        ? { ...previous, items, hasMore }
        : previous,
    );
  }

  function showVisibility(id: string, visibility: RecipeVisibility) {
    setLoad((previous) =>
      previous.state === 'loaded'
        ? {
            ...previous,
            items: previous.items.map((item) => (item.id === id ? { ...item, visibility } : item)),
          }
        : previous,
    );
  }

  const [entryCount, setEntryCount] = useState<number | null>(null);
  const searching = query.q !== '' || query.classification !== null;

  function clear() {
    setText('');
    show(DEFAULT_QUERY);
    searchRef.current?.focus();
  }

  const loaded = load.state === 'loaded' ? load : null;
  const emptyCollection = loaded !== null && loaded.items.length === 0 && !loaded.filtered;
  // With entries but no recipes yet, only the In review group shows.
  const onlyEntries = emptyCollection && !searching && (entryCount ?? 0) > 0;
  const noResults = loaded !== null && loaded.items.length === 0 && loaded.filtered;

  return (
    <PageShell title="My Recipes" wide>
      {/* Announces the result count after each change; shown as the count line under the title. */}
      <p
        className={loaded !== null && loaded.items.length > 0 ? 'count-line' : 'visually-hidden'}
        role="status"
      >
        {loaded !== null && !emptyCollection ? resultCount(loaded.items.length) : ''}
      </p>
      <div className="stack stack--loose">
        {typeof flash === 'string' && (
          <p className="confirmation" role="status">
            {flash}
          </p>
        )}
        <search className="recipe-search" role="search" hidden={onlyEntries}>
          <div className="field recipe-search__field">
            <label className="visually-hidden" htmlFor="recipe-search">
              Search recipes
            </label>
            <Icon name="search" className="recipe-search__icon" />
            <input
              ref={searchRef}
              id="recipe-search"
              className="field__input recipe-search__input"
              type="search"
              placeholder="Search recipes"
              maxLength={SEARCH_MAX}
              value={text}
              onChange={(event) => {
                setText(event.target.value);
              }}
            />
          </div>
          <fieldset className="chip-group">
            <legend className="visually-hidden">Show</legend>
            {TYPE_OPTIONS.map((option) => (
              <label key={option.label} className="chip">
                <input
                  type="radio"
                  name="type"
                  checked={query.classification === option.value}
                  onChange={() => {
                    show({ ...query, q: text, classification: option.value });
                  }}
                />
                <span className="chip__face">
                  {option.value !== null && <FoodSymbol classification={option.value} />}
                  {option.label}
                </span>
              </label>
            ))}
          </fieldset>
          <div className="field recipe-search__sort">
            <label className="visually-hidden" htmlFor="recipe-sort">
              Sort by
            </label>
            <Icon name="sort" className="recipe-search__sort-icon" />
            <select
              id="recipe-sort"
              className="field__input"
              value={query.sort}
              onChange={(event) => {
                show({ ...query, q: text, sort: event.target.value as RecipeSort });
              }}
            >
              {SORT_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
        </search>

        <InReviewGroup
          hidden={searching}
          onCount={setEntryCount}
          onEntryLeft={() => void refreshShown()}
        />

        {load.state === 'loading' && <RecipeCardsLoading />}
        {load.state === 'error' && (
          <EmptyState
            icon="alert"
            tone="error"
            action={
              <button
                type="button"
                className="button button--secondary"
                onClick={() => {
                  setLoad({ state: 'loading' });
                  setAttempt((value) => value + 1);
                }}
              >
                Try again
              </button>
            }
          >
            <p>{load.message}</p>
          </EmptyState>
        )}
        {emptyCollection && entryCount === 0 && (
          <EmptyState
            icon="book"
            action={
              <Link className="button button--primary button-link" to="/recipes/new">
                <Icon name="plus" />
                Add Recipe
              </Link>
            }
          >
            <p>You haven’t saved any recipes yet.</p>
          </EmptyState>
        )}
        {noResults && (
          <EmptyState
            icon="search"
            action={
              <button type="button" className="button button--secondary" onClick={clear}>
                Clear search and filters
              </button>
            }
          >
            <p>No recipes match your search.</p>
          </EmptyState>
        )}
        {loaded !== null && loaded.items.length > 0 && (
          <div className="stack">
            <ul className="recipe-cards">
              {loaded.items.map((item) => (
                <RecipeCard
                  key={item.id}
                  recipe={item}
                  listSearch={key === '' ? '' : `?${key}`}
                  onVisibilityChange={(visibility) => {
                    showVisibility(item.id, visibility);
                  }}
                />
              ))}
            </ul>
            {moreError !== null && <p className="notice notice--warning">{moreError}</p>}
            {loaded.hasMore && (
              <div className="form__actions list-more">
                {/* aria-disabled, not disabled, so focus stays here while loading. */}
                <button
                  type="button"
                  className="button button--secondary"
                  aria-disabled={moreBusy ? true : undefined}
                  onClick={() => void loadMore()}
                >
                  {moreBusy && <Icon name="spinner" className="button__spinner" />}
                  {moreBusy ? 'Loading…' : 'Load more'}
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </PageShell>
  );
}

/** Skeleton packets in the final shape, with the status text kept for tests and screen readers. */
export function RecipeCardsLoading({ label = 'Loading recipes…' }: { label?: string }) {
  return (
    <div className="stack">
      <p className="loading-line" role="status">
        {label}
      </p>
      <ul className="recipe-cards skeleton-cards" aria-hidden="true">
        {[0, 1, 2, 3].map((index) => (
          <li key={index} className="skeleton-card">
            <div className="skeleton skeleton-card__window" />
            <div className="skeleton-card__body">
              <div className="skeleton skeleton-card__line" />
              <div className="skeleton skeleton-card__line skeleton-card__line--short" />
              <div className="skeleton skeleton-card__strip" />
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
