import { Icon } from '../icons/Icon';
import { FieldErrorText, TextField } from '../forms/TextField';
import { capitalise, moveItem, newRowKey, RowButtons, useRowFocus } from './rowList';

export interface IngredientRow {
  key: string;
  name: string;
  quantity: string;
  unit: string;
}

export function ingredientRow(name = '', quantity = '', unit = ''): IngredientRow {
  return { key: newRowKey('ingredient'), name, quantity, unit };
}

export interface IngredientListEditorProps {
  rows: IngredientRow[];
  onChange: (rows: IngredientRow[]) => void;
  /** Field errors by field id (`ingredients`, `ingredients-2-name`, …). */
  errors: Partial<Record<string, string>>;
  onAnnounce: (message: string) => void;
}

function rowLabel(row: IngredientRow, index: number): string {
  const name = row.name.trim();
  return name === '' ? `ingredient ${String(index + 1)}` : name;
}

/** Ingredients of the recipe editor: edit, add, remove and reorder (FR-021, FR-022). */
export function IngredientListEditor({
  rows,
  onChange,
  errors,
  onAnnounce,
}: IngredientListEditorProps) {
  const focus = useRowFocus();

  function update(index: number, change: Partial<IngredientRow>) {
    onChange(rows.map((row, i) => (i === index ? { ...row, ...change } : row)));
  }

  function move(from: number, to: number) {
    const row = rows[from];
    if (row === undefined) {
      return;
    }
    focus.focusAfterRender(`${row.key}:${to < from ? 'up' : 'down'}`);
    onChange(moveItem(rows, from, to));
    onAnnounce(`${capitalise(rowLabel(row, from))} moved to position ${String(to + 1)}.`);
  }

  function remove(index: number) {
    const row = rows[index];
    if (row === undefined) {
      return;
    }
    const next = rows.filter((_, i) => i !== index);
    const following = next[index];
    focus.focusAfterRender(following !== undefined ? `${following.key}:remove` : 'add');
    onChange(next);
    onAnnounce(`${capitalise(rowLabel(row, index))} removed.`);
  }

  function add() {
    const row = ingredientRow();
    focus.focusAfterRender(`${row.key}:first-field`);
    onChange([...rows, row]);
    onAnnounce('Ingredient added.');
  }

  const listError = errors.ingredients;
  return (
    <fieldset className="field-group">
      <legend>Ingredients</legend>
      {listError !== undefined && <FieldErrorText id="ingredients-error" message={listError} />}
      <ul className="row-list">
        {rows.map((row, index) => (
          <li key={row.key}>
            <fieldset className="editor-row">
              <legend>Ingredient {String(index + 1)}</legend>
              <div className="editor-row__fields">
                <TextField
                  id={`ingredients-${String(index)}-name`}
                  label="Name"
                  value={row.name}
                  onChange={(name) => {
                    update(index, { name });
                  }}
                  error={errors[`ingredients-${String(index)}-name`]}
                  inputRef={focus.ref(`${row.key}:first-field`)}
                />
                <TextField
                  id={`ingredients-${String(index)}-quantity`}
                  label="Quantity"
                  value={row.quantity}
                  onChange={(quantity) => {
                    update(index, { quantity });
                  }}
                  error={errors[`ingredients-${String(index)}-quantity`]}
                />
                <TextField
                  id={`ingredients-${String(index)}-unit`}
                  label="Unit"
                  value={row.unit}
                  onChange={(unit) => {
                    update(index, { unit });
                  }}
                  error={errors[`ingredients-${String(index)}-unit`]}
                />
              </div>
              <RowButtons
                label={rowLabel(row, index)}
                index={index}
                count={rows.length}
                rowKey={row.key}
                refFor={focus.ref}
                onMove={move}
                onRemove={remove}
              />
            </fieldset>
          </li>
        ))}
      </ul>
      <div className="form__actions">
        <button
          ref={focus.ref('add')}
          id="ingredients"
          type="button"
          className="button button--quiet"
          aria-describedby={listError !== undefined ? 'ingredients-error' : undefined}
          onClick={add}
        >
          <Icon name="plus" />
          Add ingredient
        </button>
      </div>
    </fieldset>
  );
}
