import { CountCard } from '../../components/CountCard.jsx'
import { Card, Empty, Loaded, PageHeader } from '../../components/ui.jsx'
import { useApi } from '../../lib/useApi.js'
import { FraudTable } from './FraudAlertsPage.jsx'

export function FraudDashboard() {
  const open = useApi('/fraud/alerts?status=OPEN&size=5')
  return (
    <>
      <PageHeader title="Dashboard" />
      <div className="grid">
        <CountCard label="Open alerts" list="/fraud/alerts?status=OPEN" to="/fraud" link="Investigate" />
        <CountCard label="Being investigated" list="/fraud/alerts?status=INVESTIGATING" to="/fraud" link="See alerts" />
        <CountCard label="Confirmed fraud" list="/fraud/alerts?status=CONFIRMED_FRAUD" to="/fraud" link="See alerts" />
      </div>
      <Card title="Highest risk">
        <Loaded from={open}>
          {({ items }) => (items.length === 0 ? <Empty title="No open alerts." /> : <FraudTable caption="Open alerts with the highest risk" rows={items} />)}
        </Loaded>
      </Card>
    </>
  )
}
