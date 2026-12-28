import { accountNumber, dateTime, label, money } from '../lib/format.js'
import { Icon } from './Icon.jsx'
import { Empty, Table } from './ui.jsx'

export function TransactionTable({ lines, empty }) {
  if (lines.length === 0) return <Empty title={empty} />
  return (
    <Table
      caption="Transactions" className="statement" rows={lines} rowKey={(line) => line.transactionId}
      columns={[
        { title: 'Date', cell: (line) => dateTime(line.createdAt) },
        {
          title: 'Details',
          cell: (line) => (
            <div className="entry">
              <span className={line.direction === 'CREDIT' ? 'mark in' : 'mark'}>
                <Icon name={line.direction === 'CREDIT' ? 'in' : 'out'} />
              </span>
              <div>
                <div className="wrap-anywhere">{line.description || label(line.type)}</div>
                <div className="muted">{counterparty(line)}</div>
              </div>
            </div>
          ),
        },
        {
          title: 'Amount', align: 'end',
          cell: (line) => (line.direction === 'CREDIT'
            ? <span className="credit">+{money(line.amount)}</span>
            : <span className="debit">−{money(line.amount)}</span>),
        },
        { title: 'Balance', align: 'end', cell: (line) => money(line.balanceAfter) },
      ]}
    />
  )
}

/** The bank's own accounts have names instead of numbers, so only a customer's number is shown. */
function counterparty(line) {
  if (!/^\d+$/.test(line.counterparty ?? '')) return line.description ? label(line.type) : null
  return `${line.direction === 'CREDIT' ? 'From' : 'To'} ${accountNumber(line.counterparty)}`
}
