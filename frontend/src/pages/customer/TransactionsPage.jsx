import { useSearchParams } from 'react-router'
import { History } from '../../components/History.jsx'
import { Card, Empty, Field, Loaded, PageHeader } from '../../components/ui.jsx'
import { useApi } from '../../lib/useApi.js'
import { AccountOptions } from './AccountOptions.jsx'

export function TransactionsPage() {
  const accounts = useApi('/accounts')
  const [params, setParams] = useSearchParams()
  return (
    <>
      <PageHeader title="Transactions" />
      <Loaded from={accounts}>
        {(items) => {
          if (items.length === 0) return <Card><Empty title="You have no accounts yet." /></Card>
          const account = items.find((item) => item.id === params.get('account')) ?? items[0]
          return (
            <Card className="stack">
              <div className="narrow">
                <Field label="Account">
                  {(props) => (
                    <select {...props} value={account.id} onChange={(event) => setParams({ account: event.target.value }, { replace: true })}>
                      <AccountOptions accounts={items} />
                    </select>
                  )}
                </Field>
              </div>
              <History key={account.id} accountId={account.id} />
            </Card>
          )
        }}
      </Loaded>
    </>
  )
}
