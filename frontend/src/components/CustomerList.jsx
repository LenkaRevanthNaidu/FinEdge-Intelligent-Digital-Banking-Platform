import { useState } from 'react'
import { calendarDate, label } from '../lib/format.js'
import { useApi } from '../lib/useApi.js'
import { Badge, Card, Empty, Field, Loaded, Pager, Table } from './ui.jsx'

const KYC = ['NOT_SUBMITTED', 'PENDING_REVIEW', 'VERIFIED', 'REJECTED']

/**
 * The backend decides who is in this list: an employee gets assigned customers, an admin gets everyone.
 */
export function CustomerList({ name, extraColumns = [], extraFilter, query = {}, empty }) {
  const [kycStatus, setKycStatus] = useState('')
  const [page, setPage] = useState(0)
  const params = new URLSearchParams({ ...query, page })
  if (kycStatus) params.set('kycStatus', kycStatus)
  const customers = useApi(`/customers?${params}`)
  return (
    <Card className="stack">
      <div className="filters">
        <Field label="Identity check">
          {(props) => (
            <select {...props} value={kycStatus} onChange={(event) => {
              setPage(0)
              setKycStatus(event.target.value)
            }}>
              <option value="">All</option>
              {KYC.map((status) => <option key={status} value={status}>{label(status)}</option>)}
            </select>
          )}
        </Field>
        {extraFilter?.(() => setPage(0))}
      </div>
      <Loaded from={customers}>
        {(data) => (data.items.length === 0 ? <Empty title={empty} /> : (
          <div>
            <Table caption="Customers" rows={data.items} columns={[
              { title: 'Name', cell: name },
              { title: 'Phone', cell: (customer) => customer.phone },
              { title: 'Date of birth', cell: (customer) => calendarDate(customer.dateOfBirth) },
              { title: 'Identity check', cell: (customer) => <Badge code={customer.kycStatus} /> },
              ...extraColumns.map((column) => ({ ...column, cell: (customer) => column.cell(customer, customers.reload) })),
            ]} />
            <Pager page={data} onChange={setPage} />
          </div>
        ))}
      </Loaded>
    </Card>
  )
}
