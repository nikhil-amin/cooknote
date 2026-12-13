import { useEffect, useEffectEvent, useRef, useState } from 'react';
import { Link } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { Icon } from '../../components/icons/Icon';
import { PageShell } from '../../components/PageShell';
import { RecipeCardsLoading } from '../recipes/MyRecipesPage';
import { useInfiniteScroll } from '../../components/useInfiniteScroll';
import type { PublicRecipeSummary } from '../explore/exploreApi';
import { listSaved, removeSaved } from './savedApi';
import { SavedCard } from './SavedCard';
import '../recipes/recipes.css';
import './saved.css';

const END = 'That’s all your saved recipes.';

type Load =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; items: PublicRecipeSummary[]; nextCursor: string | null };

/** Where focus goes once the screen has re-rendered. */
type FocusTarget = { to: 'card'; id: string } | { to: 'empty' | 'more' | 'end' };

const recipes = (count: number) => (count === 1 ? 'recipe' : 'recipes');

/** The user's saved recipes, newest saved first (006 FR-006–FR-009). */
export function SavedPage() {
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [moreBusy, setMoreBusy] = useState(false);
  const [moreError, setMoreError] = useState<string | null>(null);
  const [removing, setRemoving] = useState<ReadonlySet<string>>(new Set());
  const [removeErrors, setRemoveErrors] = useState<Partial<Record<string, string>>>({});
  // A removal is shown as well as announced; loading messages are only announced.
  const [announcement, setAnnouncement] = useState({ text: '', visible: false });
  const [focusTarget, setFocusTarget] = useState<FocusTarget | null>(null);
  const listRef = useRef<HTMLUListElement>(null);
  const emptyRef = useRef<HTMLHeadingElement>(null);
  const moreRef = useRef<HTMLButtonElement>(null);
  const endRef = useRef<HTMLParagraphElement>(null);
  // State is too slow to stop a second call in the same moment.
  const inFlight = useRef(false);
  // Which first load is current, so a page that arrives late is dropped.
  const generation = useRef(0);

  const loadFirstPage = useEffectEvent((current: number) => {
    void listSaved(null).then((outcome) => {
      if (generation.current !== current) {
        return;
      }
      setMoreBusy(false);
      setMoreError(null);
      if (!outcome.ok) {
        setLoad({ state: 'error', message: outcome.failure.message ?? '' });
        return;
      }
      const { items, nextCursor } = outcome.value;
      setLoad({ state: 'loaded', items, nextCursor });
      if (items.length > 0) {
        setAnnouncement({
          text: `${String(items.length)} saved ${recipes(items.length)} shown`,
          visible: false,
        });
      }
    });
  });
  useEffect(() => {
    const current = ++generation.current;
    inFlight.current = false;
    loadFirstPage(current);
  }, [attempt]);

  useEffect(() => {
    if (focusTarget === null) {
      return;
    }
    if (focusTarget.to === 'card') {
      listRef.current
        ?.querySelector<HTMLElement>(`[data-recipe-id="${focusTarget.id}"] a`)
        ?.focus();
    } else {
      const refs = { empty: emptyRef, more: moreRef, end: endRef };
      refs[focusTarget.to].current?.focus();
    }
  }, [focusTarget]);

  function restart() {
    setLoad({ state: 'loading' });
    setAttempt((value) => value + 1);
  }

  async function loadMore(fromButton: boolean) {
    if (load.state !== 'loaded' || load.nextCursor === null || inFlight.current) {
      return;
    }
    inFlight.current = true;
    const current = generation.current;
    setMoreBusy(true);
    setMoreError(null);
    const outcome = await listSaved(load.nextCursor);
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
    // Cards may have been removed while this page was on its way.
    setLoad((now) =>
      now.state === 'loaded' ? { ...now, items: [...now.items, ...items], nextCursor } : now,
    );
    const added = `${String(items.length)} more ${recipes(items.length)} loaded`;
    setAnnouncement({
      text: nextCursor === null ? `${added}. ${END}` : added,
      visible: false,
    });
    // The button disappears after the last page, so focus moves to the end message.
    if (fromButton && nextCursor === null) {
      setFocusTarget({ to: 'end' });
    }
  }

  async function remove(recipe: PublicRecipeSummary) {
    setRemoving((ids) => new Set(ids).add(recipe.id));
    setRemoveErrors((errors) => ({ ...errors, [recipe.id]: undefined }));
    setAnnouncement({ text: '', visible: false });
    const outcome = await removeSaved(recipe.id);
    setRemoving((ids) => new Set([...ids].filter((id) => id !== recipe.id)));
    if (!outcome.ok) {
      setRemoveErrors((errors) => ({ ...errors, [recipe.id]: outcome.failure.message ?? '' }));
      return;
    }
    // Read from the screen as it is now: the next card, else the previous one.
    const card = listRef.current?.querySelector(`[data-recipe-id="${recipe.id}"]`);
    const neighbour = card?.nextElementSibling ?? card?.previousElementSibling;
    const neighbourId = neighbour?.getAttribute('data-recipe-id');
    const hasMorePages = moreRef.current !== null;
    // The cursor stays: it marks a position, so the next page is still right.
    setLoad((now) =>
      now.state === 'loaded'
        ? { ...now, items: now.items.filter((item) => item.id !== recipe.id) }
        : now,
    );
    setAnnouncement({ text: `Removed ${recipe.name} from Saved.`, visible: true });
    setFocusTarget(
      typeof neighbourId === 'string'
        ? { to: 'card', id: neighbourId }
        : { to: hasMorePages ? 'more' : 'empty' },
    );
  }

  const loaded = load.state === 'loaded' ? load : null;
  const hasMore = loaded !== null && loaded.nextCursor !== null;
  const empty = loaded !== null && loaded.items.length === 0 && !hasMore;
  const sentinelRef = useInfiniteScroll(
    () => void loadMore(false),
    hasMore && !moreBusy && moreError === null,
  );

  return (
    <PageShell title="Saved recipes" wide>
      <div className="stack">
        <p
          className={announcement.visible ? 'confirmation' : 'visually-hidden'}
          role="status"
          data-testid="saved-announcement"
        >
          {announcement.text}
        </p>

        {load.state === 'loading' && <RecipeCardsLoading label="Loading…" />}
        {load.state === 'error' && (
          <EmptyState
            icon="alert"
            tone="error"
            action={
              <button type="button" className="button button--secondary" onClick={restart}>
                Try again
              </button>
            }
          >
            <p>{load.message}</p>
          </EmptyState>
        )}
        {empty && (
          <EmptyState
            icon="bookmark"
            title="No saved recipes yet"
            titleRef={emptyRef}
            action={
              <Link className="button button--secondary button-link" to="/explore">
                <Icon name="compass" />
                Browse Explore
              </Link>
            }
          >
            <p>Open a recipe in Explore and choose Save to keep it here.</p>
          </EmptyState>
        )}
        {loaded !== null && loaded.items.length > 0 && (
          <>
            <ul ref={listRef} className="recipe-cards">
              {loaded.items.map((item) => (
                <SavedCard
                  key={item.id}
                  recipe={item}
                  busy={removing.has(item.id)}
                  error={removeErrors[item.id]}
                  onRemove={() => void remove(item)}
                />
              ))}
            </ul>
            {!hasMore && (
              <p ref={endRef} tabIndex={-1} className="saved-end" data-testid="saved-end">
                {END}
              </p>
            )}
          </>
        )}
        {hasMore && (
          <>
            {moreError !== null && <p className="notice notice--warning">{moreError}</p>}
            <div className="form__actions list-more">
              <button
                ref={moreRef}
                type="button"
                className="button button--secondary"
                aria-disabled={moreBusy ? true : undefined}
                onClick={() => void loadMore(true)}
              >
                {moreBusy ? 'Loading…' : 'Load more'}
              </button>
            </div>
            <div ref={sentinelRef} className="saved-sentinel" aria-hidden="true" />
          </>
        )}
      </div>
    </PageShell>
  );
}
