import { Link } from 'react-router'
import { post } from '../../api/client.js'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, Empty, ErrorNote, Loaded, Note, PageHeader } from '../../components/ui.jsx'
import { accountNumber, date, label, money } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { KycPrompt } from './KycPrompt.jsx'

const TYPES = {
  SAVINGS: 'For money you keep.',
  CURRENT: 'For everyday payments.',
}

export function AccountsPage() {
  const accounts = useApi('/accounts')
  const profile = useApi('/customers/me')
  const toast = useToast()
  const open = useAction(async (type) => {
    await post('/accounts', { type })
    toast(`Your ${type.toLowerCase()} account is open.`)
    accounts.reload()
  })

  return (
    <>
      <PageHeader title="Accounts">You can have one savings and one current account.</PageHeader>
      {profile.data && <KycPrompt status={profile.data.kycStatus} />}
      {open.error && <ErrorNote>{open.error.message}</ErrorNote>}
      <Loaded from={accounts}>
        {(items) => {
          const missing = Object.keys(TYPES).filter((type) => !items.some((account) => account.type === type))
          const canOpen = profile.data?.kycStatus === 'VERIFIED'
          return (
            <>
              {items.length === 0 && !canOpen && <Card><Empty title="You have no accounts yet." /></Card>}
              {items.some((account) => account.status === 'FROZEN') && (
                <Note tone="warning">Money cannot leave or reach a frozen account. Contact the bank to have it checked.</Note>
              )}
              <div className="grid">
                {items.map((account) => (
                  <section className="card account-card" key={account.id}>
                    <div className="top"><h2>{label(account.type)} account</h2><Badge code={account.status} /></div>
                    <div>
                      <div className="muted">Available balance</div>
                      <div className="stat-value">{money(account.balance)}</div>
                    </div>
                    <Details items={[
                      ['Account number', accountNumber(account.accountNumber)],
                      ['Opened', date(account.openedAt)],
                    ]} />
                    <div className="actions">
                      <Link className="button secondary" to={`/transactions?account=${account.id}`}>Transactions</Link>
                      {account.status === 'ACTIVE' && (
                        <>
                          <Link className="button secondary" to={`/transfer?from=${account.id}`}>Transfer</Link>
                          <Link className="button secondary" to={`/add-money?to=${account.id}`}>Add money</Link>
                        </>
                      )}
                    </div>
                  </section>
                ))}
                {canOpen && missing.map((type) => (
                  <section className="card account-card offer" key={type}>
                    <h2>{label(type)} account</h2>
                    <p className="muted">{TYPES[type]}</p>
                    <div>
                      <Button variant="secondary" busy={open.busy} onClick={() => open.run(type)}>
                        Open {type.toLowerCase()} account
                      </Button>
                    </div>
                  </section>
                ))}
              </div>
            </>
          )
        }}
      </Loaded>
    </>
  )
}
