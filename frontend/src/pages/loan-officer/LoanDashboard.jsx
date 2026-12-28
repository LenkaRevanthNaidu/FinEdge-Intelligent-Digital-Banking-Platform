import { CountCard } from '../../components/CountCard.jsx'
import { Card, Empty, Loaded, PageHeader } from '../../components/ui.jsx'
import { useApi } from '../../lib/useApi.js'
import { LoanTable } from './LoanQueuePage.jsx'

export function LoanDashboard() {
  const waiting = useApi('/loans/review?status=PENDING&size=5')
  return (
    <>
      <PageHeader title="Dashboard" />
      <div className="grid">
        <CountCard label="Waiting for a decision" list="/loans/review?status=PENDING" to="/loan-review" link="Review" />
        <CountCard label="Active loans" list="/loans/review?status=ACTIVE" to="/loan-review" link="See loans" />
        <CountCard label="Repaid loans" list="/loans/review?status=CLOSED" to="/loan-review" link="See loans" />
      </div>
      <Card title="Waiting longest">
        <Loaded from={waiting}>
          {({ items }) => (items.length === 0 ? <Empty title="No loans to decide." /> : <LoanTable caption="Loans waiting longest" rows={items} />)}
        </Loaded>
      </Card>
    </>
  )
}
