import { TextAreaField } from '../../components/forms/TextAreaField';
import { newRowKey, useRowFocus } from '../../components/recipe-editor/rowList';
import type { TextRow } from '../../components/recipe-editor/StepListEditor';

export const NOTES_HINT = 'Notes help you review. They are not saved with the recipe.';

export interface NotesEditorProps {
  rows: TextRow[];
  onChange: (rows: TextRow[]) => void;
  onAnnounce: (message: string) => void;
}

/** "Notes from the analysis": editable for review, never sent with the recipe (FR-012). */
export function NotesEditor({ rows, onChange, onAnnounce }: NotesEditorProps) {
  const focus = useRowFocus();

  function remove(index: number) {
    const next = rows.filter((_, i) => i !== index);
    const following = next[index];
    focus.focusAfterRender(following !== undefined ? `${following.key}:remove` : 'add');
    onChange(next);
    onAnnounce(`Note ${String(index + 1)} removed.`);
  }

  function add() {
    const row = { key: newRowKey('note'), text: '' };
    focus.focusAfterRender(`${row.key}:first-field`);
    onChange([...rows, row]);
    onAnnounce('Note added.');
  }

  return (
    <fieldset className="field-group" aria-describedby="notes-hint">
      <legend>Notes from the analysis</legend>
      <p id="notes-hint" className="field__hint">
        {NOTES_HINT}
      </p>
      {rows.length === 0 && <p>No notes.</p>}
      <ul className="row-list">
        {rows.map((row, index) => (
          <li key={row.key} className="editor-row">
            <TextAreaField
              id={`notes-${String(index)}`}
              label={`Note ${String(index + 1)}`}
              value={row.text}
              rows={2}
              onChange={(text) => {
                onChange(rows.map((current, i) => (i === index ? { ...current, text } : current)));
              }}
              textAreaRef={focus.ref(`${row.key}:first-field`)}
            />
            <div className="editor-row__actions">
              <button
                ref={focus.ref(`${row.key}:remove`)}
                type="button"
                className="button button--secondary button--small"
                onClick={() => {
                  remove(index);
                }}
              >
                Remove <span className="visually-hidden">note {String(index + 1)}</span>
              </button>
            </div>
          </li>
        ))}
      </ul>
      <div className="form__actions">
        <button
          ref={focus.ref('add')}
          type="button"
          className="button button--secondary"
          onClick={add}
        >
          Add note
        </button>
      </div>
    </fieldset>
  );
}
