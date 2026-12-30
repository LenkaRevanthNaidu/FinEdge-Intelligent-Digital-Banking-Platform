import { useState } from 'react'
import { Link } from 'react-router'
import { requestPasswordReset } from '../api/client.js'
import { AuthFrame } from '../components/AuthFrame.jsx'
import { Button, ErrorNote, Field, Note } from '../components/ui.jsx'
import { useAction } from '../lib/useAction.js'

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [sent, setSent] = useState(false)
  const request = useAction(async () => {
    await requestPasswordReset(email.trim())
    setSent(true)
  })

  return (
    <AuthFrame title="Forgot password">
      {sent ? (
        // The backend answers the same for every address, so this page cannot say if one exists either.
        <Note tone="good">
          If this address has a FinEdge login and was confirmed, a link is on its way. It can take a minute. Look in the spam folder too.
        </Note>
      ) : (
        <form className="stack" onSubmit={(event) => {
          event.preventDefault()
          request.run()
        }}>
          <Field label="Email" hint="We send you a link to choose a new password.">
            {(props) => (
              <input {...props} type="email" autoComplete="username" required maxLength={254} value={email}
                onChange={(event) => setEmail(event.target.value)} />
            )}
          </Field>
          {request.error && <ErrorNote>{request.error.message}</ErrorNote>}
          <Button type="submit" busy={request.busy}>Send the link</Button>
        </form>
      )}
      <p className="muted"><Link to="/login">Back to login</Link></p>
    </AuthFrame>
  )
}
