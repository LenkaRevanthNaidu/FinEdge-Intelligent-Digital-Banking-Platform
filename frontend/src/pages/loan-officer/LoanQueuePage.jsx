import { useState } from 'react'
import { Link } from 'react-router'
import { Card, Empty, Loaded, PageHeader, Pager, Table, Tabs } from '../../components/ui.jsx'
import { date, label, money } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

export function LoanQueuePage() {
  const [{ status, page }, setView] = useState({ status: 'PENDING', page: 0 })
  const loans = useApi(`/loans/review?status=${status}&page=${page}`)
  return (
    <>
      <PageHeader title="Loan review" />
      <Tabs label="Loan status" options={['PENDING', 'ACTIVE', 'REJECTED', 'CLOSED']} value={status}
        onChange={(next) => setView({ status: next, page: 0 })} />
      <Card>
        <Loaded from={loans}>
          {(data) => (data.items.length === 0 ? <Empty title={`No ${status.toLowerCase()} loans.`} /> : (
            <>
              <LoanTable rows={data.items} caption={`${label(status)} loans`} />
              <Pager page={data} onChange={(next) => setView({ status, page: next })} />
            </>
          ))}
        </Loaded>
      </Card>
    </>
  )
}

/** Also on the dashboard. */
export function LoanTable({ rows, caption }) {
  return (
    <Table caption={caption} rows={rows} columns={[
      { title: 'Customer', cell: (loan) => <span className="wrap-anywhere">{loan.customerName ?? '–'}</span> },
      { title: 'Loan', cell: (loan) => <Link to={`/loan-review/${loan.id}`}>{label(loan.type)} loan</Link> },
      { title: 'Applied', cell: (loan) => date(loan.submittedAt) },
      { title: 'Amount', align: 'end', cell: (loan) => money(loan.amount) },
      { title: 'EMI', align: 'end', cell: (loan) => money(loan.monthlyInstalment) },
      { title: 'Months', align: 'end', cell: (loan) => loan.termMonths },
    ]} />
  )
}
