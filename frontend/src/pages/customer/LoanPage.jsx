import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { post } from '../../api/client.js'
import { LoanSchedule } from '../../components/LoanSchedule.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, Dialog, Empty, ErrorNote, Field, Loaded, Note, PageHeader } from '../../components/ui.jsx'
import { calendarDate, date, label, money } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { AccountOptions } from './AccountOptions.jsx'

export function LoanPage() {
  const { id } = useParams()
  const loan = useApi(`/loans/${id}`)
  const [paying, setPaying] = useState(null)
  const toast = useToast()
  return (
    <>
      <PageHeader title={loan.data ? `${label(loan.data.type)} loan` : 'Loan'}><Link to="/loans">All loans</Link></PageHeader>
      <Loaded from={loan}>
        {(data) => {
          const next = data.schedule.find((line) => !line.paidAt)
          return (
            <>
              {data.status === 'REJECTED' && <Note tone="warning">Not approved: {data.rejectionReason}</Note>}
              <Card>
                <Details items={[
                  ['Status', <Badge key="status" code={data.status} />],
                  ['Amount', money(data.amount)],
                  ['EMI', money(data.monthlyInstalment)],
                  ['Rate', `${data.annualRate}% a year`],
                  ['Months', data.termMonths],
                  ['Applied', date(data.submittedAt)],
                  ...(data.schedule.length > 0 ? [['Left to repay', money(data.outstandingPrincipal)]] : []),
                ]} />
              </Card>
              {data.schedule.length > 0 && (
                <Card title="Repayment schedule">
                  <LoanSchedule schedule={data.schedule} action={(line) => (line === next
                    ? <Button onClick={() => setPaying(line)}>Pay</Button> : null)} />
                </Card>
              )}
            </>
          )
        }}
      </Loaded>
      {paying && (
        <PayDialog loanId={id} line={paying} onClose={() => setPaying(null)} onPaid={() => {
          toast(`Instalment ${paying.number} is paid.`)
          setPaying(null)
          loan.reload()
        }} />
      )}
    </>
  )
}

/** Paying needs no idempotency key: an instalment has a number and the backend collects each one once. */
function PayDialog({ loanId, line, onClose, onPaid }) {
  const accounts = useApi('/accounts')
  const [chosen, setChosen] = useState(null)
  const active = (accounts.data ?? []).filter((account) => account.status === 'ACTIVE')
  const fromAccountId = chosen ?? active[0]?.id
  const pay = useAction(async () => {
    await post(`/loans/${loanId}/repayments/${line.number}/pay`, { fromAccountId })
    onPaid()
  })
  return (
    <Dialog title={`Pay instalment ${line.number}`} onClose={() => !pay.busy && onClose()}>
      <Loaded from={accounts}>
        {() => (active.length === 0 ? <Empty title="You have no active account to pay from." /> : (
          <div className="stack">
            <p><strong>{money(line.amount)}</strong>, due {calendarDate(line.dueDate)}</p>
            <Field label="Pay from">
              {(props) => (
                <select {...props} value={fromAccountId} onChange={(event) => setChosen(event.target.value)}>
                  <AccountOptions accounts={active} />
                </select>
              )}
            </Field>
            {pay.error && <ErrorNote>{pay.error.message}</ErrorNote>}
            <div><Button busy={pay.busy} onClick={pay.run}>Pay {money(line.amount)}</Button></div>
          </div>
        ))}
      </Loaded>
    </Dialog>
  )
}
