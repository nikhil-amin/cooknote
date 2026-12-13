import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { type ReactNode, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import { PageShell } from '../../components/PageShell';
import { useInfiniteScroll } from '../../components/useInfiniteScroll';
import { usePageTitleAndFocus } from '../../components/usePageTitle';
import type { PublicRecipeSummary } from '../explore/exploreApi';
import { ClassificationBadge } from '../recipes/ClassificationBadge';
import { Avatar } from './Avatar';
import { fromProfile } from './fromProfile';
import { getProfile, listProfileRecipes, type ProfileSummary } from './profileApi';
import { ProfileNotFound } from './ProfileNotFound';
import '../explore/explore.css';
import '../recipes/recipes.css';
import './profile.css';

const END = 'You’ve reached the end.';

interface Props {
  username: string;
  /** The document title; the username as the server spells it unless given. */
  pageTitle?: string;
  /** What an empty profile says; names the user unless given. */
  emptyText?: string;
  /** Shown under the header, and kept while there is no header to show. */
  children?: ReactNode;
}

type Load =
  | { state: 'loading' }
  | { state: 'not-found' }
  | { state: 'error'; message: string }
  | {
      state: 'loaded';
      summary: ProfileSummary;
      items: PublicRecipeSummary[];
      nextCursor: string | null;
    };

type Loaded = Extract<Load, { state: 'loaded' }>;

/** A user's public profile, as everyone sees it (007 FR-002 to FR-008). */
export function ProfileView(props: Props) {
  // Another username starts afresh.
  return <Profile key={props.username} {...props} />;
}

async function loadProfile(username: string): Promise<Load> {
  const [summary, page] = await Promise.all([getProfile(username), listProfileRecipes(username)]);
  if (summary.kind === 'not-found' || page.kind === 'not-found') {
    return { state: 'not-found' };
  }
  if (summary.kind === 'error') {
    return { state: 'error', message: summary.failure.message ?? '' };
  }
  if (page.kind === 'error') {
    return { state: 'error', message: page.failure.message ?? '' };
  }
  return { state: 'loaded', summary: summary.value, ...page.value };
}

function Profile({ username, pageTitle, emptyText, children }: Props) {
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    void loadProfile(username).then((next) => {
      if (!cancelled) {
        setLoad(next);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [username, attempt]);

  function restart() {
    setLoad({ state: 'loading' });
    setAttempt((value) => value + 1);
  }

  if (load.state === 'not-found') {
    return <ProfileNotFound>{children}</ProfileNotFound>;
  }
  if (load.state === 'loaded') {
    return (
      <LoadedProfile
        load={load}
        pageTitle={pageTitle}
        emptyText={emptyText}
        onChange={setLoad}
        onRestart={restart}
      >
        {children}
      </LoadedProfile>
    );
  }
  return (
    <PageShell title={pageTitle ?? 'Profile'} wide>
      <div className="stack">
        {load.state === 'loading' ? (
          <p role="status">Loading profile…</p>
        ) : (
          <>
            <p className="notice notice--warning">{load.message}</p>
            <div className="form__actions">
              <button type="button" className="button button--secondary" onClick={restart}>
                Try again
              </button>
            </div>
          </>
        )}
        {children}
      </div>
    </PageShell>
  );
}

const published = (count: number) =>
  `${String(count)} published ${count === 1 ? 'recipe' : 'recipes'}`;

function LoadedProfile({
  load,
  pageTitle,
  emptyText,
  children,
  onChange,
  onRestart,
}: {
  load: Loaded;
  pageTitle?: string;
  emptyText?: string;
  children?: ReactNode;
  onChange: (load: Load) => void;
  onRestart: () => void;
}) {
  const { summary, items, nextCursor } = load;
  const headingRef = usePageTitleAndFocus(pageTitle ?? summary.username);
  const [moreBusy, setMoreBusy] = useState(false);
  const [moreError, setMoreError] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState('');
  // Set when the button loaded the last page: it disappears, so focus moves to the end message.
  const [focusEnd, setFocusEnd] = useState(false);
  const endRef = useRef<HTMLParagraphElement>(null);
  // State is too slow to stop a second call in the same moment.
  const inFlight = useRef(false);

  useEffect(() => {
    if (focusEnd) {
      endRef.current?.focus();
    }
  }, [focusEnd]);

  async function loadMore(fromButton: boolean) {
    if (nextCursor === null || inFlight.current) {
      return;
    }
    inFlight.current = true;
    setMoreBusy(true);
    setMoreError(null);
    const outcome = await listProfileRecipes(summary.username, nextCursor);
    inFlight.current = false;
    setMoreBusy(false);
    if (outcome.kind === 'not-found') {
      onChange({ state: 'not-found' });
      return;
    }
    if (outcome.kind === 'error') {
      if (outcome.failure.fieldErrors.cursor !== undefined) {
        onRestart();
        return;
      }
      setMoreError(outcome.failure.message ?? '');
      return;
    }
    const page = outcome.value;
    onChange({ ...load, items: [...items, ...page.items], nextCursor: page.nextCursor });
    const added = `${String(page.items.length)} more ${page.items.length === 1 ? 'recipe' : 'recipes'} loaded`;
    setAnnouncement(page.nextCursor === null ? `${added}. ${END}` : added);
    setFocusEnd(fromButton && page.nextCursor === null);
  }

  const hasMore = nextCursor !== null;
  const sentinelRef = useInfiniteScroll(
    () => void loadMore(false),
    hasMore && !moreBusy && moreError === null,
  );

  return (
    <main className="page page--wide">
      <p className="page__brand">CookNote</p>
      <div className="stack">
        <div className="profile-header">
          <Avatar username={summary.username} />
          <div className="profile-header__text">
            <h1 ref={headingRef} tabIndex={-1}>
              {summary.username}
            </h1>
            <p>{published(summary.publishedRecipeCount)}</p>
          </div>
        </div>
        {children}

        <p className="visually-hidden" role="status" data-testid="profile-announcement">
          {announcement}
        </p>

        {items.length === 0 && !hasMore && (
          <p>{emptyText ?? `${summary.username} hasn’t published any recipes yet.`}</p>
        )}
        {items.length > 0 && (
          <>
            <ul className="recipe-cards">
              {items.map((item) => (
                <li key={item.id} className="recipe-card">
                  <PhotoThumbnail photo={item.photo} />
                  <h2 className="recipe-card__name">
                    <Link
                      className="nav-link"
                      to={`/recipes/${item.id}`}
                      state={fromProfile(summary.username)}
                    >
                      {item.name}
                    </Link>
                  </h2>
                  <ClassificationBadge classification={item.classification} />
                  <p>
                    {item.totalMinutes === null
                      ? 'Total time not specified'
                      : `Total ${String(item.totalMinutes)} min`}
                  </p>
                </li>
              ))}
            </ul>
            {moreError !== null && <p className="notice notice--warning">{moreError}</p>}
            {!hasMore && (
              <p ref={endRef} tabIndex={-1} className="explore-end">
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
    </main>
  );
}
