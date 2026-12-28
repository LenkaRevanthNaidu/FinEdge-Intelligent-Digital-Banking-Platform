import { useEffect, useState } from 'react'
import { get, put } from '../../api/client.js'
import { CustomerList } from '../../components/CustomerList.jsx'
import { useToast } from '../../components/toast.js'
import { Button, Dialog, Empty, ErrorNote, Field, PageHeader, Spinner } from '../../components/ui.jsx'
import { useAction } from '../../lib/useAction.js'

export function AllCustomersPage() {
  const [unassigned, setUnassigned] = useState(false)
  const [assigning, setAssigning] = useState(null) // {customer, reload}
  const toast = useToast()
  return (
    <>
      <PageHeader title="Customers">Only the assigned employee can review a customer&apos;s KYC and see the accounts.</PageHeader>
      <CustomerList
        empty="No customers here." query={unassigned ? { unassigned: true } : {}}
        name={(customer) => `${customer.firstName} ${customer.lastName}`}
        extraFilter={(firstPage) => (
          <Field label="Bank employee">
            {(props) => (
              <select {...props} value={unassigned ? 'none' : ''} onChange={(event) => {
                firstPage()
                setUnassigned(event.target.value === 'none')
              }}>
                <option value="">All</option>
                <option value="none">Not assigned</option>
              </select>
            )}
          </Field>
        )}
        extraColumns={[{
          title: 'Employee', align: 'end',
          cell: (customer, reload) => (
            <Button variant="secondary" aria-label={`Assign ${customer.firstName} ${customer.lastName}`}
              onClick={() => setAssigning({ customer, reload })}>{customer.assignedEmployeeId ? 'Change' : 'Assign'}</Button>
          ),
        }]}
      />
      {assigning && (
        <AssignDialog customer={assigning.customer} onClose={() => setAssigning(null)} onDone={(email) => {
          toast(`${assigning.customer.firstName} is assigned to ${email}.`)
          assigning.reload()
          setAssigning(null)
        }} />
      )}
    </>
  )
}

function AssignDialog({ customer, onClose, onDone }) {
  const [employees, setEmployees] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [chosen, setChosen] = useState(customer.assignedEmployeeId ?? '')
  useEffect(() => {
    const controller = new AbortController()
    loadEmployees(controller.signal).then(setEmployees, (error) => !controller.signal.aborted && setLoadError(error))
    return () => controller.abort()
  }, [])
  const assign = useAction(async () => {
    await put(`/customers/${customer.id}/assignment`, { employeeId: chosen })
    onDone(employees.find((employee) => employee.id === chosen).email)
  })
  const selected = employees?.some((employee) => employee.id === chosen) ? chosen : ''

  return (
    <Dialog title={`Assign ${customer.firstName} ${customer.lastName}`} onClose={() => !assign.busy && onClose()}>
      {loadError && <ErrorNote>{loadError.message}</ErrorNote>}
      {!employees && !loadError && <Spinner />}
      {employees?.length === 0 && <Empty title="There is no active bank employee.">Add one on the Users page.</Empty>}
      {employees?.length > 0 && (
        <form className="stack" onSubmit={(event) => {
          event.preventDefault()
          assign.run()
        }}>
          <Field label="Bank employee">
            {(props) => (
              <select {...props} required value={selected} onChange={(event) => setChosen(event.target.value)}>
                <option value="" disabled>Choose an employee</option>
                {employees.map((employee) => <option key={employee.id} value={employee.id}>{employee.email}</option>)}
              </select>
            )}
          </Field>
          {assign.error && <ErrorNote>{assign.error.message}</ErrorNote>}
          <div><Button type="submit" busy={assign.busy}>Assign</Button></div>
        </form>
      )}
    </Dialog>
  )
}

/** The users endpoint has no role filter, so read every page of it and keep the active employees. */
async function loadEmployees(signal) {
  const found = []
  for (let page = 0, pages = 1; page < pages; page += 1) {
    const result = await get(`/admin/users?size=100&page=${page}`, { signal })
    found.push(...result.items.filter((user) => user.status === 'ACTIVE' && user.roles.includes('BANK_EMPLOYEE')))
    pages = result.totalPages
  }
  return found
}
