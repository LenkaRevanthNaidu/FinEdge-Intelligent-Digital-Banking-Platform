import { Link } from 'react-router'
import { useApi } from '../lib/useApi.js'
import { Stat } from './ui.jsx'

/** How many items a list has. A page of size 1 is enough, because totalItems counts them all. */
export function CountCard({ label, list, to, link }) {
  const { data, error } = useApi(`${list}${list.includes('?') ? '&' : '?'}size=1`)
  return (
    <Stat label={label} value={data ? data.totalItems.toLocaleString('en-IN') : error ? '–' : '…'}>
      {error ? error.message : <Link to={to}>{link}</Link>}
    </Stat>
  )
}
