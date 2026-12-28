import { Link } from 'react-router'
import { Button, Card, ErrorNote, Loaded, Note, PageHeader, Stat, Table } from '../../components/ui.jsx'
import { dateTime, label, money } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

export function ReportsPage() {
  const report = useApi('/reports/reconciliation')
  const unassigned = useApi('/customers?unassigned=true&size=1')
  return (
    <>
      <PageHeader title="Reports" actions={<Button variant="secondary" onClick={report.reload}>Check the books again</Button>} />
      {unassigned.data?.totalItems > 0 && (
        <Note tone="warning">
          {unassigned.data.totalItems === 1 ? '1 customer has' : `${unassigned.data.totalItems} customers have`} no bank employee yet.
          <Link to="/customers">Assign customers</Link>
        </Note>
      )}
      <Loaded from={report}>
        {(data) => (
          <>
            <Card title="Do the books balance?" className="stack">
              {data.balanced
                ? <Note tone="good">Yes. Every balance matches its ledger entries, and all debits equal all credits.</Note>
                : <ErrorNote>No. Look at the differences below.</ErrorNote>}
              <p className="muted">Checked {dateTime(data.checkedAt)}</p>
            </Card>
            <div className="grid">
              <Stat label="Accounts checked" value={data.accountsChecked}>including the bank&apos;s own two</Stat>
              <Stat label="Transactions checked" value={data.transactionsChecked} />
              <Stat label="Sum of all balances" value={money(data.sumOfAllBalances)}>must be zero</Stat>
            </div>
            {data.mismatches.length > 0 && (
              <Card title="Accounts that do not match">
                <Table caption="Accounts that do not match" rows={data.mismatches} rowKey={(row) => row.accountId} columns={[
                  { title: 'Account', cell: (row) => row.accountId },
                  { title: 'Stored balance', align: 'end', cell: (row) => money(row.storedBalance) },
                  { title: 'Ledger balance', align: 'end', cell: (row) => money(row.ledgerBalance) },
                ]} />
              </Card>
            )}
            {data.unbalancedTransactions.length > 0 && (
              <Card title="Transactions that do not balance">
                <ul className="list">{data.unbalancedTransactions.map((id) => <li key={id} className="wrap-anywhere">{id}</li>)}</ul>
              </Card>
            )}
          </>
        )}
      </Loaded>
      <KycChart />
    </>
  )
}

const STATUSES = ['NOT_SUBMITTED', 'PENDING_REVIEW', 'VERIFIED', 'REJECTED']

/** A page of size 1 still carries totalItems, so four small requests give the four counts. */
function KycChart() {
  const counts = [
    useApi(`/customers?size=1&kycStatus=${STATUSES[0]}`),
    useApi(`/customers?size=1&kycStatus=${STATUSES[1]}`),
    useApi(`/customers?size=1&kycStatus=${STATUSES[2]}`),
    useApi(`/customers?size=1&kycStatus=${STATUSES[3]}`),
  ]
  const waiting = counts.find((count) => count.error) ?? counts.find((count) => count.loading) ?? counts[0]
  const largest = Math.max(1, ...counts.map((count) => count.data?.totalItems ?? 0))
  return (
    <Card title="Customers by identity check">
      <Loaded from={waiting}>
        {() => (
          <div className="bars">
            {STATUSES.map((status, index) => (
              <Bar key={status} name={label(status)} value={counts[index].data.totalItems} largest={largest} />
            ))}
          </div>
        )}
      </Loaded>
    </Card>
  )
}

function Bar({ name, value, largest }) {
  return (
    <>
      <span>{name}</span>
      <span className="track"><span className="bar" style={{ width: `${(value / largest) * 85}%` }} />{value}</span>
    </>
  )
}
