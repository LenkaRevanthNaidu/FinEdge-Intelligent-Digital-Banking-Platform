import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { post } from '../../api/client.js'
import { LoanSchedule } from '../../components/LoanSchedule.jsx'
import { ReasonDialog } from '../../components/ReasonDialog.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, Dialog, ErrorNote, Loaded, PageHeader } from '../../components/ui.jsx'
import { dateTime, label, money } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

export function LoanReviewPage() {
  const { id } = useParams()
  const loan = useApi(`/loans/${id}`)
  const [asking, setAsking] = useState(null) // 'approve' or 'reject'
  const toast = useToast()
  const done = (text) => {
    toast(text)
    setAsking(null)
    loan.reload()
  }
  const approve = useAction(async () => {
    await post(`/loans/${id}/approve`)
    done('The loan is approved and paid out.')
  })
  return (
    <>
      <PageHeader title={loan.data ? `${label(loan.data.type)} loan for ${loan.data.customerName}` : 'Loan'}>
        <Link to="/loan-review">All loans</Link>
      </PageHeader>
      <Loaded from={loan}>
        {(data) => (
          <>
            <Card title="Application" actions={<Badge code={data.status} />} className="stack">
              <Details items={[
                ['Amount', money(data.amount)],
                ['EMI', money(data.monthlyInstalment)],
                ['Months', data.termMonths],
                ['Rate', `${data.annualRate}% a year`],
                ['Declared monthly income', money(data.monthlyIncome)],
                ['EMI as share of income', share(data.monthlyInstalment, data.monthlyIncome)],
                ['Applied', dateTime(data.submittedAt)],
                ...(data.decidedAt ? [['Decided', dateTime(data.decidedAt)]] : []),
                ...(data.rejectionReason ? [['Rejected because', data.rejectionReason]] : []),
              ]} />
              {data.status === 'PENDING' && (
                <div className="actions">
                  <Button onClick={() => {
                    approve.clear()
                    setAsking('approve')
                  }}>Approve</Button>
                  <Button variant="secondary" onClick={() => setAsking('reject')}>Reject</Button>
                </div>
              )}
            </Card>
            {data.schedule.length > 0 && <Card title="Repayment schedule"><LoanSchedule schedule={data.schedule} /></Card>}
            {asking === 'approve' && (
              <Dialog title="Approve this loan?" onClose={() => !approve.busy && setAsking(null)}>
                <div className="stack">
                  <p>{money(data.amount)} goes to {data.customerName}&apos;s account right away. This cannot be undone.</p>
                  {approve.error && <ErrorNote>{approve.error.message}</ErrorNote>}
                  <div className="actions">
                    <Button busy={approve.busy} onClick={approve.run}>Approve and pay out</Button>
                    <Button variant="secondary" disabled={approve.busy} onClick={() => setAsking(null)}>Cancel</Button>
                  </div>
                </div>
              </Dialog>
            )}
          </>
        )}
      </Loaded>
      {asking === 'reject' && (
        <ReasonDialog title="Reject this application?" label="Reason" hint="The customer sees this text." confirm="Reject"
          onClose={() => setAsking(null)} onSubmit={async (reason) => {
            await post(`/loans/${id}/reject`, { reason })
            done('The application was rejected.')
          }} />
      )}
    </>
  )
}

/** Only to help the officer judge. The backend already checked the exact limit when the customer applied. */
const share = (instalment, income) => `${((Number(instalment) / Number(income)) * 100).toFixed(1)}%`
