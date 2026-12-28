import { accountNumber, dateTime, label, money } from '../lib/format.js'
import { Icon } from './Icon.jsx'
import { Button, Empty, Table } from './ui.jsx'

/** With onReverse, every sent transfer that is not fully returned gets a button. */
export function TransactionTable({ lines, empty, onReverse }) {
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
                {line.returnedAmount && <div className="muted">{money(line.returnedAmount)} was returned to the sender</div>}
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
        ...(onReverse ? [{
          title: 'Action',
          cell: (line) => line.type === 'TRANSFER' && line.direction === 'DEBIT' && line.returnedAmount !== line.amount
            && <Button variant="secondary" onClick={() => onReverse(line)}>Reverse</Button>,
        }] : []),
      ]}
    />
  )
}

/** The bank's own accounts have names instead of numbers, so only a customer's number is shown. */
function counterparty(line) {
  if (!/^\d+$/.test(line.counterparty ?? '')) return line.description ? label(line.type) : null
  return `${line.direction === 'CREDIT' ? 'From' : 'To'} ${accountNumber(line.counterparty)}`
}
