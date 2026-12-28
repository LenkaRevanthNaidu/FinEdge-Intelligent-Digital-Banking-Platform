import { useState } from 'react'
import { useAction } from '../lib/useAction.js'
import { Button, Dialog, ErrorNote, Field } from './ui.jsx'

/** Asks for a written reason, then calls onSubmit(reason). The caller closes the dialog after a success. */
export function ReasonDialog({ title, label, hint, confirm, danger = true, maxLength = 300, onSubmit, onClose }) {
  const [reason, setReason] = useState('')
  const submit = useAction(() => onSubmit(reason.trim()))
  return (
    <Dialog title={title} onClose={() => !submit.busy && onClose()}>
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        submit.run()
      }}>
        <Field label={label} hint={hint}>
          {(props) => (
            <textarea {...props} required rows={3} maxLength={maxLength} value={reason}
              onChange={(event) => setReason(event.target.value)} />
          )}
        </Field>
        {submit.error && <ErrorNote>{submit.error.message}</ErrorNote>}
        <div className="actions">
          <Button type="submit" variant={danger ? 'danger' : 'primary'} busy={submit.busy} disabled={!reason.trim()}>{confirm}</Button>
          <Button variant="secondary" disabled={submit.busy} onClick={onClose}>Cancel</Button>
        </div>
      </form>
    </Dialog>
  )
}
