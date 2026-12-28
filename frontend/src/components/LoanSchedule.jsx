import { calendarDate, money } from '../lib/format.js'
import { Badge, Table } from './ui.jsx'

/** action(line) may add a button to a row. */
export function LoanSchedule({ schedule, action }) {
  const columns = [
    { title: 'No.', cell: (line) => line.number },
    { title: 'Due', cell: (line) => calendarDate(line.dueDate) },
    { title: 'Principal', align: 'end', cell: (line) => money(line.principal) },
    { title: 'Interest', align: 'end', cell: (line) => money(line.interest) },
    { title: 'EMI', align: 'end', cell: (line) => money(line.amount) },
    { title: 'Left to repay', align: 'end', cell: (line) => money(line.balanceAfter) },
    {
      title: 'Status',
      cell: (line) => action?.(line) ?? <Badge code={line.paidAt ? 'PAID' : line.overdue ? 'OVERDUE' : 'UPCOMING'} />,
    },
  ]
  return <Table caption="Repayment schedule" columns={columns} rows={schedule} rowKey={(line) => line.number} />
}
