import { Link } from 'react-router'
import { CountCard } from '../../components/CountCard.jsx'
import { Card, ErrorNote, Loaded, Note, PageHeader } from '../../components/ui.jsx'
import { dateTime } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

export function AdminDashboard() {
  const report = useApi('/reports/reconciliation')
  return (
    <>
      <PageHeader title="Dashboard" />
      <div className="grid">
        <CountCard label="Customers without an employee" list="/customers?unassigned=true" to="/customers" link="Assign" />
        <CountCard label="Customers" list="/customers" to="/customers" link="See all" />
        <CountCard label="Users" list="/admin/users" to="/users" link="Manage users" />
      </div>
      <Card title="Do the books balance?" actions={<Link to="/reports">Full report</Link>} className="stack">
        <Loaded from={report}>
          {(data) => (
            <>
              {data.balanced
                ? <Note tone="good">Yes, across {data.transactionsChecked} transactions.</Note>
                : <ErrorNote>No. The full report shows the differences.</ErrorNote>}
              <p className="muted">Checked {dateTime(data.checkedAt)}</p>
            </>
          )}
        </Loaded>
      </Card>
    </>
  )
}
