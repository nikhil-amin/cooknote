import type { SummaryItem } from '../../components/forms/FormErrorSummary';

/** Field errors as error-summary links, in the order the fields appear on screen. */
export function summaryItems(
  fieldErrors: Partial<Record<string, string>>,
  fieldOrder: string[],
): SummaryItem[] {
  const items: SummaryItem[] = [];
  for (const fieldId of fieldOrder) {
    const message = fieldErrors[fieldId];
    if (message !== undefined) {
      items.push({ fieldId, message });
    }
  }
  return items;
}
