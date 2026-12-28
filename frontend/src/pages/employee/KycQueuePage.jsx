import { useState } from 'react'
import { Link } from 'react-router'
import { Card, Empty, Loaded, PageHeader, Pager, Table } from '../../components/ui.jsx'
import { dateTime, label } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

export function KycQueuePage() {
  const [page, setPage] = useState(0)
  const queue = useApi(`/kyc/submissions?page=${page}`)
  return (
    <>
      <PageHeader title="KYC review">Documents your customers sent, waiting for your decision.</PageHeader>
      <Card>
        <Loaded from={queue}>
          {(data) => (data.items.length === 0 ? <Empty title="Nothing to review.">New documents of your customers appear here.</Empty> : (
            <>
              <KycTable rows={data.items} />
              <Pager page={data} onChange={setPage} />
            </>
          ))}
        </Loaded>
      </Card>
    </>
  )
}

/** Also on the dashboard. */
export function KycTable({ rows }) {
  return (
    <Table caption="Waiting submissions" rows={rows} columns={[
      { title: 'Customer', cell: (item) => <Link to={`/kyc/${item.id}`}>{item.customerName}</Link> },
      { title: 'Document', cell: (item) => label(item.idType) },
      { title: 'Sent', cell: (item) => dateTime(item.submittedAt) },
    ]} />
  )
}
