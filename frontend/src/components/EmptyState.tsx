import type { ReactNode, Ref } from 'react';
import { Icon, type IconName } from './icons/Icon';

/**
 * The one presentation for empty lists, no results, load errors and not found (FR-017): an icon
 * in a sage circle, a title, one line of text and one action.
 */
export function EmptyState({
  icon,
  title,
  headingLevel = 2,
  tone = 'neutral',
  titleRef,
  children,
  action,
}: {
  icon: IconName;
  title?: string;
  headingLevel?: 2 | 3;
  /** `error` draws the icon in the error colour, for load failures and unavailable pages. */
  tone?: 'neutral' | 'error';
  /** Lets the page move focus to the title, which then takes focus from script only. */
  titleRef?: Ref<HTMLHeadingElement>;
  children?: ReactNode;
  action?: ReactNode;
}) {
  const Heading = headingLevel === 3 ? 'h3' : 'h2';
  return (
    <div className={tone === 'error' ? 'empty-state empty-state--error' : 'empty-state'}>
      <span className="empty-state__icon">
        <Icon name={icon} />
      </span>
      {title !== undefined && (
        <Heading
          ref={titleRef}
          tabIndex={titleRef === undefined ? undefined : -1}
          className="empty-state__title"
        >
          {title}
        </Heading>
      )}
      {children !== undefined && <div className="empty-state__body">{children}</div>}
      {action !== undefined && <div className="empty-state__action">{action}</div>}
    </div>
  );
}
