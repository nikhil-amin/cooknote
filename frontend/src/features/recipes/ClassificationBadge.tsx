import { FoodMark } from '../../components/FoodMark';
import type { Classification } from '../submissions/submissionsApi';

/** Veg or Non-veg in words with the food mark; kept so existing call sites keep working. */
export function ClassificationBadge({
  classification,
  withLabel = true,
}: {
  classification: Classification;
  withLabel?: boolean;
}) {
  return <FoodMark classification={classification} withLabel={withLabel} />;
}
