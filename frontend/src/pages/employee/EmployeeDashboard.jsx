import { CountCard } from '../../components/CountCard.jsx'
import { Card, Empty, Loaded, PageHeader } from '../../components/ui.jsx'
import { useApi } from '../../lib/useApi.js'
import { KycTable } from './KycQueuePage.jsx'

export function EmployeeDashboard() {
  const waiting = useApi('/kyc/submissions?size=5')
  return (
    <>
      <PageHeader title="Dashboard" />
      <div className="grid">
        <CountCard label="KYC waiting for you" list="/kyc/submissions" to="/kyc" link="Review" />
        <CountCard label="My customers" list="/customers" to="/customers" link="See all" />
        <CountCard label="Verified customers" list="/customers?kycStatus=VERIFIED" to="/customers" link="Accounts and deposits" />
      </div>
      <Card title="Next to review">
        <Loaded from={waiting}>
          {({ items }) => (items.length === 0 ? <Empty title="Nothing to review." /> : <KycTable rows={items} />)}
        </Loaded>
      </Card>
    </>
  )
}
