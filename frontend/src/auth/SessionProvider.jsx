import { useEffect, useState } from 'react'
import { ApiError, restoreSession, watchSession } from '../api/client.js'
import { Button, ErrorNote, Spinner } from '../components/ui.jsx'
import { SessionContext } from './session.js'

export function SessionProvider({ children }) {
  const [user, setUser] = useState(null)
  const [state, setState] = useState({ ready: false, error: null })

  const open = () => restoreSession().then(
    () => setState({ ready: true, error: null }),
    (error) => setState({ ready: false, error }),
  )

  useEffect(() => {
    const stop = watchSession((next) => {
      // Refreshing gives an equal user object. Keeping the old one avoids redrawing every page.
      setUser((current) => (current && next && current.id === next.id ? current : next))
    })
    open()
    return stop
  }, [])

  const tryAgain = () => {
    setState({ ready: false, error: null })
    open()
  }

  if (state.error) {
    const message = state.error instanceof ApiError ? state.error.message : 'Something went wrong. Try again.'
    return (
      <main className="splash">
        <ErrorNote>{message}</ErrorNote>
        <Button onClick={tryAgain}>Try again</Button>
      </main>
    )
  }
  if (!state.ready) return <main className="splash"><Spinner label="Opening FinEdge" /></main>
  return <SessionContext value={user}>{children}</SessionContext>
}
