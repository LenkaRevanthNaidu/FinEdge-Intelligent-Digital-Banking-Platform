import { useState } from 'react'
import { Link } from 'react-router'
import { BalanceChart } from '../../components/BalanceChart.jsx'
import { TransactionTable } from '../../components/TransactionTable.jsx'
import { Badge, Card, Empty, Loaded, PageHeader } from '../../components/ui.jsx'
import { bankDay, label, money } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'
import { KycPrompt } from './KycPrompt.jsx'

export function DashboardPage() {
  const profile = useApi('/customers/me')
  const summary = useApi('/accounts/summary')
  const [chosen, setChosen] = useState(null)

  return (
    <>
      <PageHeader title={profile.data ? `Hello, ${profile.data.firstName}` : 'Dashboard'} />
      {profile.data && <KycPrompt status={profile.data.kycStatus} />}
      <Loaded from={summary}>
        {({ accounts, totalBalance }) => {
          if (accounts.length === 0) {
            return (
              <Card><Empty title="You have no accounts yet.">
                {profile.data?.kycStatus === 'VERIFIED' && <Link to="/accounts">Open your first account</Link>}
              </Empty></Card>
            )
          }
          const account = accounts.find((item) => item.id === chosen) ?? accounts[0]
          return (
            <>
              <div className="grid">
                <section className="card stat balance-card">
                  <div className="muted">Total balance</div>
                  <div className="stat-value">{money(totalBalance)}</div>
                  <div className="muted">{accounts.length === 1 ? '1 account' : `${accounts.length} accounts`}</div>
                </section>
                {accounts.map((item) => (
                  <section className="card stat" key={item.id}>
                    <div className="card-header" style={{ margin: 0 }}>
                      <span className="muted">{label(item.type)} {item.maskedNumber}</span>
                      <Badge code={item.status} />
                    </div>
                    <div className="stat-value">{money(item.balance)}</div>
                    <Link to={`/transactions?account=${item.id}`}>Transactions</Link>
                  </section>
                ))}
              </div>
              <div className="actions">
                <Link className="button" to="/transfer">Transfer money</Link>
                <Link className="button secondary" to="/add-money">Add money</Link>
                <Link className="button secondary" to="/loans">Loans</Link>
                {accounts.length > 1 && (
                  <select
                    aria-label="Account shown below" style={{ width: 'auto', marginLeft: 'auto' }}
                    value={account.id} onChange={(event) => setChosen(event.target.value)}
                  >
                    {accounts.map((item) => (
                      <option key={item.id} value={item.id}>{label(item.type)} {item.maskedNumber}</option>
                    ))}
                  </select>
                )}
              </div>
              <Activity accountId={account.id} />
            </>
          )
        }}
      </Loaded>
    </>
  )
}

function Activity({ accountId }) {
  const [since] = useState(() => bankDay(-30))
  const month = useApi(`/accounts/${accountId}/transactions?from=${since}&size=100`)
  return (
    <Loaded from={month}>
      {({ items, totalItems }) => (
        <>
          <Card title={totalItems > items.length ? 'Balance over the last 100 transactions' : 'Balance over the last 30 days'}>
            {items.length > 1
              ? <BalanceChart points={items.map((line) => ({ at: line.createdAt, balance: line.balanceAfter })).reverse()} />
              : <Empty title="The chart starts after two transactions." />}
          </Card>
          <Card title="Latest transactions" actions={<Link to={`/transactions?account=${accountId}`}>See all</Link>}>
            <TransactionTable lines={items.slice(0, 5)} empty="Nothing in the last 30 days." />
          </Card>
        </>
      )}
    </Loaded>
  )
}
