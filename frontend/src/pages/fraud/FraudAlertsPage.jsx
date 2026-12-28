import { useState } from 'react'
import { Link } from 'react-router'
import { Badge, Card, Empty, Loaded, PageHeader, Pager, Table, Tabs } from '../../components/ui.jsx'
import { accountNumber, dateTime, label, money } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

export function FraudAlertsPage() {
  const [{ status, page }, setView] = useState({ status: 'OPEN', page: 0 })
  const alerts = useApi(`/fraud/alerts?status=${status}&page=${page}`)
  return (
    <>
      <PageHeader title="Fraud alerts">Transfers that broke one or more rules, highest risk first.</PageHeader>
      <Tabs label="Alert status" options={['OPEN', 'INVESTIGATING', 'CONFIRMED_FRAUD', 'FALSE_POSITIVE']} value={status}
        onChange={(next) => setView({ status: next, page: 0 })} />
      <Card>
        <Loaded from={alerts}>
          {(data) => (data.items.length === 0 ? <Empty title="No alerts here." /> : (
            <>
              <FraudTable rows={data.items} caption={`${label(status)} alerts`} />
              <Pager page={data} onChange={(next) => setView({ status, page: next })} />
            </>
          ))}
        </Loaded>
      </Card>
    </>
  )
}

/** Also on the dashboard. */
export function FraudTable({ rows, caption }) {
  return (
    <Table caption={caption} rows={rows} columns={[
      { title: 'Account', cell: (alert) => <Link className="number" to={`/fraud/${alert.id}`}>{accountNumber(alert.accountNumber)}</Link> },
      { title: 'Severity', cell: (alert) => <Badge code={alert.severity} /> },
      { title: 'Risk score', align: 'end', cell: (alert) => alert.riskScore },
      { title: 'Amount', align: 'end', cell: (alert) => money(alert.amount) },
      { title: 'Rules', cell: (alert) => alert.reasons.map(label).join(', ') },
      { title: 'Found', cell: (alert) => dateTime(alert.createdAt) },
    ]} />
  )
}
