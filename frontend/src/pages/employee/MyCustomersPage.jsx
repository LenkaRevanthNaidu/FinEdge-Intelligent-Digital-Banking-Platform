import { Link } from 'react-router'
import { CustomerList } from '../../components/CustomerList.jsx'
import { PageHeader } from '../../components/ui.jsx'

export function MyCustomersPage() {
  return (
    <>
      <PageHeader title="My customers">An administrator assigns customers to you.</PageHeader>
      <CustomerList
        empty="No customers here." name={(customer) => (
          <Link to={`/customers/${customer.id}`}>{customer.firstName} {customer.lastName}</Link>
        )}
      />
    </>
  )
}
