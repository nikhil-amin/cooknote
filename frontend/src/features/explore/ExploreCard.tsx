import type { PublicRecipeSummary } from './exploreApi';
import { PublicPacketCard } from './PublicPacketCard';

/** One public recipe; `exploreSearch` lets the recipe screen come back to this query. */
export function ExploreCard({
  recipe,
  exploreSearch,
}: {
  recipe: PublicRecipeSummary;
  exploreSearch: string;
}) {
  return <PublicPacketCard recipe={recipe} state={{ exploreSearch }} />;
}
