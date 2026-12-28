import { useState } from 'react'
import { post } from '../../api/client.js'
import { useToast } from '../../components/toast.js'
import { Button, Card, Details, Dialog, Empty, ErrorNote, Field, Loaded, Note, PageHeader, Table } from '../../components/ui.jsx'
import { calendarDate, money } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

export function DayEndPage() {
  const status = useApi('/day-end')
  return (
    <>
      <PageHeader title="Day end" />
      <Loaded from={status}>
        {(data) => (
          <>
            <Card className="stack">
              <p>
                Closing a day adds savings interest, collects the loan instalments that are due, and marks unpaid ones as
                overdue. Interest is paid on the last day of a month. The bank closes finished days by itself.
              </p>
              <Details items={[
                ['Next day to close', calendarDate(data.nextDay)],
                ['Real date', calendarDate(data.realToday)],
                ['Savings interest', `${data.savingsAnnualRate}% a year`],
              ]} />
            </Card>
            {data.simulationEnabled && <CloseDays key={data.nextDay} status={data} onDone={status.reload} />}
            <Card title="Closed days">
              {data.closedDays.length === 0 ? <Empty title="No day is closed yet." /> : (
                <Table caption="Closed days" rows={data.closedDays} rowKey={(day) => day.date} columns={[
                  { title: 'Day', cell: (day) => calendarDate(day.date) },
                  { title: 'Started by', cell: (day) => (day.automatic ? 'Bank' : 'Administrator') },
                  { title: 'Interest earned', align: 'end', cell: (day) => money(day.interestAccrued) },
                  { title: 'Interest paid', align: 'end', cell: (day) => money(day.interestPaid) },
                  { title: 'Instalments collected', align: 'end', cell: (day) => `${day.instalmentsCollected} (${money(day.amountCollected)})` },
                  { title: 'New overdue', align: 'end', cell: (day) => day.instalmentsOverdue },
                  { title: 'Late fees', align: 'end', cell: (day) => money(day.lateFeesCharged) },
                  { title: 'Failures', align: 'end', cell: (day) => day.failures },
                ]} />
              )}
            </Card>
          </>
        )}
      </Loaded>
    </>
  )
}

/** Sends the last day, not a number of days, so a repeated request closes nothing twice. */
function CloseDays({ status, onDone }) {
  const [lastDay, setLastDay] = useState(status.nextDay)
  const [asking, setAsking] = useState(false)
  const toast = useToast()
  const close = useAction(async () => {
    try {
      await post('/day-end/close', { lastDay })
    } finally {
      setAsking(false)
    }
    toast(`The bank is closed up to ${calendarDate(lastDay)}.`)
    onDone()
  })
  return (
    <Card title="Try it without waiting" className="stack">
      <Note tone="warning">This is for the simulation. It moves the bank&apos;s date forward for everyone, and the date cannot go back.</Note>
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        setAsking(true)
      }}>
        <Field label="Close all days up to" hint={`At most ${status.maxDaysPerRequest} days at a time.`}>
          {(props) => (
            <input {...props} type="date" required min={status.nextDay} value={lastDay} onChange={(event) => setLastDay(event.target.value)} />
          )}
        </Field>
        {close.error && <ErrorNote>{close.error.message}</ErrorNote>}
        <div><Button type="submit" busy={close.busy}>Close days</Button></div>
      </form>
      {asking && (
        <Dialog title="Move the bank's date?" onClose={() => !close.busy && setAsking(false)}>
          <div className="stack">
            <p>Every day up to <strong>{calendarDate(lastDay)}</strong> will be closed for all customers. This cannot be undone.</p>
            <div className="actions">
              <Button busy={close.busy} onClick={close.run}>Close days</Button>
              <Button variant="secondary" disabled={close.busy} onClick={() => setAsking(false)}>Cancel</Button>
            </div>
          </div>
        </Dialog>
      )}
    </Card>
  )
}
