import { useState } from 'react'
import { Link } from 'react-router'
import { BalanceChart } from '../../components/BalanceChart.jsx'
import { TransactionTable } from '../../components/TransactionTable.jsx'
import { Badge, Card, Empty, Loaded, PageHeader } from '../../components/ui.jsx'
import { bankDay, label, money } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'
import { EmailPrompt } from './EmailConfirmation.jsx'
import { KycPrompt } from './KycPrompt.jsx'

export function DashboardPage() {
  const profile = useApi('/customers/me')
  const summary = useApi('/accounts/summary')
  const [chosen, setChosen] = useState(null)

  return (
    <>
      <PageHeader title={profile.data ? `Hello, ${profile.data.firstName}` : 'Dashboard'} />
      <EmailPrompt />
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
              <div className="overview">
                <section className="balance-card">
                  <div className="muted">Total balance</div>
                  <div className="stat-value">{money(totalBalance)}</div>
                  <div className="muted">{accounts.length === 1 ? 'In 1 account' : `Across ${accounts.length} accounts`}</div>
                  <div className="actions">
                    <Link className="button" to="/transfer">Transfer money</Link>
                    <Link className="button secondary" to="/add-money">Add money</Link>
                  </div>
                </section>
                <Card title="Your accounts" actions={<Link to="/accounts">Account details</Link>}>
                  <ul className="list">
                    {accounts.map((item) => (
                      <li key={item.id}>
                        <div>
                          <div className="name">
                            <Link to={`/transactions?account=${item.id}`}>{label(item.type)} account</Link>
                            <Badge code={item.status} />
                          </div>
                          <div className="muted number">{item.maskedNumber}</div>
                        </div>
                        <strong className="number">{money(item.balance)}</strong>
                      </li>
                    ))}
                  </ul>
                </Card>
              </div>
              <div className="overview">
                <PayAgain />
                <LoanSummary />
              </div>
              {accounts.length > 1 && (
                <div className="account-switch">
                  <h2>Account activity</h2>
                  <select aria-label="Account shown below" value={account.id} onChange={(event) => setChosen(event.target.value)}>
                    {accounts.map((item) => (
                      <option key={item.id} value={item.id}>{label(item.type)} {item.maskedNumber}</option>
                    ))}
                  </select>
                </div>
              )}
              <Activity accountId={account.id} />
            </>
          )
        }}
      </Loaded>
    </>
  )
}

/** The saved people, one click away from a transfer. */
function PayAgain() {
  const beneficiaries = useApi('/beneficiaries')
  return (
    <Card title="Send money to" actions={<Link to="/beneficiaries">Manage beneficiaries</Link>}>
      <Loaded from={beneficiaries}>
        {(items) => (items.length === 0
          ? <Empty title="Nobody saved yet."><Link to="/beneficiaries">Add a beneficiary</Link></Empty>
          : (
            <ul className="people">
              {items.slice(0, 5).map((saved) => (
                <li key={saved.id}>
                  <Link to={`/transfer?to=${saved.accountNumber}`}>
                    <span className="avatar" aria-hidden="true">{saved.nickname[0].toUpperCase()}</span>
                    <span className="ellipsis">{saved.nickname}</span>
                  </Link>
                </li>
              ))}
            </ul>
          ))}
      </Loaded>
    </Card>
  )
}

function LoanSummary() {
  const loans = useApi('/loans')
  return (
    <Card title="Your loans" actions={<Link to="/loans">All loans</Link>}>
      <Loaded from={loans}>
        {(items) => {
          const open = items.filter((loan) => loan.status === 'ACTIVE' || loan.status === 'PENDING')
          if (open.length === 0) {
            return <Empty title="No running loans."><Link to="/calculator">See what a loan costs</Link></Empty>
          }
          return (
            <ul className="list">
              {open.slice(0, 3).map((loan) => (
                <li key={loan.id}>
                  <div>
                    <div className="name">
                      <Link to={`/loans/${loan.id}`}>{label(loan.type)} loan</Link>
                      <Badge code={loan.status} />
                    </div>
                    <div className="muted">{money(loan.amount)} over {loan.termMonths} months</div>
                  </div>
                  <div className="end">
                    <strong className="number">{money(loan.monthlyInstalment)}</strong>
                    <div className="muted">a month</div>
                  </div>
                </li>
              ))}
            </ul>
          )
        }}
      </Loaded>
    </Card>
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
