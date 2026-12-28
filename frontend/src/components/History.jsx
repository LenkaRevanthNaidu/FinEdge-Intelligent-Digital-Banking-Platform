import { useState } from 'react'
import { useApi } from '../lib/useApi.js'
import { TransactionTable } from './TransactionTable.jsx'
import { Button, Field, Loaded, Pager } from './ui.jsx'

/** One account's transactions with a date filter and pages. Give it key={accountId}. */
export function History({ accountId, onReverse }) {
  const [filter, setFilter] = useState({ from: '', to: '', page: 0 })
  const query = new URLSearchParams({ page: filter.page, size: 20 })
  if (filter.from) query.set('from', filter.from)
  if (filter.to) query.set('to', filter.to)
  const history = useApi(`/accounts/${accountId}/transactions?${query}`)
  const change = (part) => setFilter((current) => ({ ...current, page: 0, ...part }))
  const filtered = Boolean(filter.from || filter.to)

  return (
    <div className="stack">
      <div className="filters">
        <Field label="From">
          {(props) => <input {...props} type="date" value={filter.from} max={filter.to || undefined} onChange={(event) => change({ from: event.target.value })} />}
        </Field>
        <Field label="To">
          {(props) => <input {...props} type="date" value={filter.to} min={filter.from || undefined} onChange={(event) => change({ to: event.target.value })} />}
        </Field>
        {filtered && <Button variant="secondary" onClick={() => change({ from: '', to: '' })}>Clear dates</Button>}
      </div>
      <Loaded from={history}>
        {(page) => (
          <div>
            <TransactionTable lines={page.items} onReverse={onReverse} empty={filtered ? 'Nothing between these dates.' : 'No transactions yet.'} />
            <Pager page={page} onChange={(number) => change({ page: number })} />
          </div>
        )}
      </Loaded>
    </div>
  )
}
