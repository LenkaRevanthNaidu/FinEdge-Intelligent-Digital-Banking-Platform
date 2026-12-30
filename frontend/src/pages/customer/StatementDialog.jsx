import { useToast } from '../../components/toast.js'
import { Button, Dialog, ErrorNote, Field } from '../../components/ui.jsx'
import { accountNumber, bankDay, label } from '../../lib/format.js'
import { saveFile } from '../../lib/saveFile.js'
import { useAction } from '../../lib/useAction.js'
import { useForm } from '../../lib/useForm.js'

/** Dates for one account, then the PDF. The backend checks the period, so its message is shown here. */
export function StatementDialog({ account, onClose }) {
  const toast = useToast()
  const form = useForm({ from: bankDay(-30), to: bankDay() })
  const { from, to } = form.values
  const save = useAction(async () => {
    await saveFile(`/accounts/${account.id}/statement?${new URLSearchParams({ from, to })}`, `FinEdge-statement-${from}-to-${to}.pdf`)
    toast('Your statement was downloaded.')
    onClose()
  })
  return (
    <Dialog title="Download statement" onClose={() => !save.busy && onClose()}>
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        save.run()
      }}>
        <p>{label(account.type)} {accountNumber(account.accountNumber)}</p>
        <Field label="From">{(props) => <input {...props} {...form.field('from')} type="date" required max={to || bankDay()} />}</Field>
        <Field label="To" hint="At most one year, up to today.">
          {(props) => <input {...props} {...form.field('to')} type="date" required min={from || undefined} max={bankDay()} />}
        </Field>
        {save.error && <ErrorNote>{save.error.message}</ErrorNote>}
        <div className="actions">
          <Button type="submit" busy={save.busy}>Download PDF</Button>
          <Button variant="secondary" disabled={save.busy} onClick={onClose}>Cancel</Button>
        </div>
      </form>
    </Dialog>
  )
}
