import { Icon } from '../icons/Icon';
import { TextAreaField } from '../forms/TextAreaField';
import { FieldErrorText } from '../forms/TextField';
import { moveItem, newRowKey, RowButtons, useRowFocus } from './rowList';

export interface TextRow {
  key: string;
  text: string;
}

export function textRow(prefix: string, text = ''): TextRow {
  return { key: newRowKey(prefix), text };
}

export interface StepListEditorProps {
  rows: TextRow[];
  onChange: (rows: TextRow[]) => void;
  /** Field errors by field id (`steps`, `steps-0`, …). */
  errors: Partial<Record<string, string>>;
  onAnnounce: (message: string) => void;
}

/** Steps of the recipe editor, as a numbered list: edit, add, remove and reorder (FR-021). */
export function StepListEditor({ rows, onChange, errors, onAnnounce }: StepListEditorProps) {
  const focus = useRowFocus();

  function move(from: number, to: number) {
    const row = rows[from];
    if (row === undefined) {
      return;
    }
    focus.focusAfterRender(`${row.key}:${to < from ? 'up' : 'down'}`);
    onChange(moveItem(rows, from, to));
    onAnnounce(`Step ${String(from + 1)} moved to position ${String(to + 1)}.`);
  }

  function remove(index: number) {
    const next = rows.filter((_, i) => i !== index);
    const following = next[index];
    focus.focusAfterRender(following !== undefined ? `${following.key}:remove` : 'add');
    onChange(next);
    onAnnounce(`Step ${String(index + 1)} removed.`);
  }

  function add() {
    const row = textRow('step');
    focus.focusAfterRender(`${row.key}:first-field`);
    onChange([...rows, row]);
    onAnnounce('Step added.');
  }

  const listError = errors.steps;
  return (
    <fieldset className="field-group">
      <legend>Steps</legend>
      {listError !== undefined && <FieldErrorText id="steps-error" message={listError} />}
      <ol className="row-list">
        {rows.map((row, index) => (
          <li key={row.key} className="editor-row">
            <TextAreaField
              id={`steps-${String(index)}`}
              label={`Step ${String(index + 1)}`}
              value={row.text}
              rows={3}
              onChange={(text) => {
                onChange(rows.map((current, i) => (i === index ? { ...current, text } : current)));
              }}
              error={errors[`steps-${String(index)}`]}
              textAreaRef={focus.ref(`${row.key}:first-field`)}
            />
            <RowButtons
              label={`step ${String(index + 1)}`}
              index={index}
              count={rows.length}
              rowKey={row.key}
              refFor={focus.ref}
              onMove={move}
              onRemove={remove}
            />
          </li>
        ))}
      </ol>
      <div className="form__actions">
        <button
          ref={focus.ref('add')}
          id="steps"
          type="button"
          className="button button--quiet"
          aria-describedby={listError !== undefined ? 'steps-error' : undefined}
          onClick={add}
        >
          <Icon name="plus" />
          Add step
        </button>
      </div>
    </fieldset>
  );
}
