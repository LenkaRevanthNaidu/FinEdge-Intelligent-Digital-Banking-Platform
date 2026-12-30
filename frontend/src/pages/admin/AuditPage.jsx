import { Link, useSearchParams } from 'react-router'
import { Button, Card, Empty, Field, Loaded, PageHeader, Pager, Table } from '../../components/ui.jsx'
import { dateTime, label, money } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

const FILTERS = ['actor', 'action', 'entityType', 'entityId', 'from', 'to']

/** The filters live in the address, so the Back button works and other pages can link to a search. */
export function AuditPage() {
  const [params, setParams] = useSearchParams()
  const records = useApi(`/admin/audit?${params}`)
  const actions = useApi('/admin/audit/actions')
  const filters = Object.fromEntries(FILTERS.map((name) => [name, params.get(name) ?? '']))
  const filtered = FILTERS.some((name) => filters[name])

  return (
    <>
      <PageHeader title="Audit records">
        Who did what, and when. Records can be read here, but never changed or deleted.
      </PageHeader>
      <Card className="stack">
        <Filters key={JSON.stringify(filters)} filters={filters} filtered={filtered} actions={actions.data ?? []} onChange={setParams} />
        <Loaded from={records}>
          {(page) => (page.items.length === 0
            ? <Empty title={filtered ? 'Nothing matches these filters.' : 'Nothing is recorded yet.'} />
            : (
              <div>
                <p className="muted">{page.totalItems === 1 ? '1 record' : `${page.totalItems} records`}, newest first</p>
                <Table caption="Audit records" rows={page.items} columns={[
                  { title: 'When', cell: (record) => dateTime(record.createdAt) },
                  { title: 'Who', cell: (record) => <span className="wrap-anywhere">{record.actorEmail ?? 'The bank’s system'}</span> },
                  { title: 'What', cell: (record) => <strong>{label(record.action)}</strong> },
                  { title: 'About', cell: (record) => <About record={record} /> },
                  { title: 'Details', cell: (record) => <RecordDetails details={record.details} /> },
                ]} />
                <Pager page={page} onChange={(number) => setParams((current) => {
                  current.set('page', number)
                  return current
                })} />
              </div>
            ))}
        </Loaded>
      </Card>
    </>
  )
}

function Filters({ filters, filtered, actions, onChange }) {
  // The chosen action stays selectable while the list is loading, or if it was never recorded.
  const options = [...new Set([...actions, filters.action].filter(Boolean))].sort((a, b) => a.localeCompare(b))
  return (
    <form className="filters" onSubmit={(event) => {
      event.preventDefault()
      const typed = [...new FormData(event.currentTarget)].map(([name, value]) => [name, value.trim()])
      onChange(new URLSearchParams(typed.filter(([, value]) => value)))
    }}>
      <Field label="Who (email)">
        {(props) => <input {...props} name="actor" type="email" autoComplete="off" defaultValue={filters.actor} />}
      </Field>
      <Field label="What">
        {(props) => (
          <select {...props} name="action" defaultValue={filters.action}>
            <option value="">Everything</option>
            {options.map((action) => <option key={action} value={action}>{label(action)}</option>)}
          </select>
        )}
      </Field>
      <Field label="From">{(props) => <input {...props} name="from" type="date" defaultValue={filters.from} />}</Field>
      <Field label="To">{(props) => <input {...props} name="to" type="date" defaultValue={filters.to} />}</Field>
      {filters.entityId && (
        <>
          <input type="hidden" name="entityType" value={filters.entityType} />
          <input type="hidden" name="entityId" value={filters.entityId} />
        </>
      )}
      <Button type="submit">Search</Button>
      {filtered && <Button variant="secondary" onClick={() => onChange({})}>Clear filters</Button>}
      {filters.entityId && (
        <p className="muted wrap-anywhere">Only records about {label(filters.entityType).toLowerCase()} {filters.entityId}</p>
      )}
    </form>
  )
}

/** Opens the whole story of one loan, account, user and so on. */
function About({ record }) {
  const { entityType, entityId, entityEmail } = record
  if (!entityId) return label(entityType)
  return (
    <Link className="wrap-anywhere" title={entityId} to={`/audit?${new URLSearchParams({ entityType, entityId })}`}>
      {label(entityType)} {entityEmail ?? entityId.slice(0, entityType === 'BANK_DAY' ? undefined : 8)}
    </Link>
  )
}

function RecordDetails({ details }) {
  const entries = Object.entries(details)
  if (entries.length === 0) return '–'
  return entries.map(([name, value]) => (
    <div key={name} className="wrap-anywhere">
      <span className="muted">{label(name.replace(/([A-Z])/g, '_$1'))}:</span> {detail(name, value)}
    </div>
  ))
}

function detail(name, value) {
  if (name === 'reason') return value // a person typed it, so it stays as it is
  if (name === 'fee') return money(value)
  if (value === true) return 'Yes'
  return typeof value === 'string' && /^[A-Z_]+$/.test(value) ? label(value) : String(value)
}
