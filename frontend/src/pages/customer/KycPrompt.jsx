import { Link } from 'react-router'
import { Note } from '../../components/ui.jsx'

/** Accounts and loans need a verified identity. This says what the customer has to do for it. */
export function KycPrompt({ status }) {
  if (status === 'VERIFIED') return null
  if (status === 'PENDING_REVIEW') {
    return <Note tone="warning">A bank employee is checking your documents. You can open accounts after that.</Note>
  }
  return (
    <Note tone="warning">
      {status === 'REJECTED' ? 'Your documents were not accepted.' : 'Verify your identity to open an account.'}
      <Link to="/profile">{status === 'REJECTED' ? 'See why and send them again' : 'Send your documents'}</Link>
    </Note>
  )
}
