import { Icon, type IconName } from './icons/Icon';

export type BadgeState = 'IN_REVIEW' | 'NEEDS_ATTENTION' | 'PRIVATE' | 'PUBLIC' | 'BUDGET_REACHED';

const STATES: Record<BadgeState, { word: string; icon: IconName; tone: string }> = {
  IN_REVIEW: { word: 'In review', icon: 'clock', tone: 'pending' },
  NEEDS_ATTENTION: { word: 'Needs attention', icon: 'alert', tone: 'error' },
  PRIVATE: { word: 'Private', icon: 'lock', tone: 'muted' },
  PUBLIC: { word: 'Public', icon: 'globe', tone: 'brand' },
  BUDGET_REACHED: { word: 'Budget reached', icon: 'alert', tone: 'error' },
};

/** A recipe or entry state in the one state vocabulary: an icon and the word, never colour alone. */
export function StateBadge({ state }: { state: BadgeState }) {
  const { word, icon, tone } = STATES[state];
  return (
    <span className={`state-badge state-badge--${tone}`}>
      <Icon name={icon} />
      {word}
    </span>
  );
}
