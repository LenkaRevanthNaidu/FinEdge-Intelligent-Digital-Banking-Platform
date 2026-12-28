import { calendarDate, money } from '../lib/format.js'
import { Badge, Table } from './ui.jsx'

const hasLateFee = (line) => /[1-9]/.test(line.lateFee ?? '')

/** action(line) may add a button to a row. */
export function LoanSchedule({ schedule, action }) {
  const columns = [
    { title: 'No.', cell: (line) => line.number },
    { title: 'Due', cell: (line) => calendarDate(line.dueDate) },
    { title: 'Principal', align: 'end', cell: (line) => money(line.principal) },
    { title: 'Interest', align: 'end', cell: (line) => money(line.interest) },
    { title: 'EMI', align: 'end', cell: (line) => <>{money(line.amount)}{hasLateFee(line) && <div className="muted">+ {money(line.lateFee)} late fee</div>}</> },
    { title: 'Left to repay', align: 'end', cell: (line) => money(line.balanceAfter) },
    {
      title: 'Status',
      cell: (line) => {
        const button = action?.(line)
        return (
          <div className="actions">
            {(!button || line.overdue) && <Badge code={line.paidAt ? 'PAID' : line.overdue ? 'OVERDUE' : 'UPCOMING'} />}
            {button}
          </div>
        )
      },
    },
  ]
  return <Table caption="Repayment schedule" columns={columns} rows={schedule} rowKey={(line) => line.number} />
}
