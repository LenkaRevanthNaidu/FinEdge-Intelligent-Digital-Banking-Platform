import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { resetPassword } from '../api/client.js'
import { AuthFrame } from '../components/AuthFrame.jsx'
import { Button, ErrorNote, Field } from '../components/ui.jsx'
import { useAction } from '../lib/useAction.js'

/** The link in the mail opens this page. Its token stands behind the #, which browsers never send to a server. */
export function ResetPasswordPage() {
  const { hash } = useLocation()
  const navigate = useNavigate()
  const token = new URLSearchParams(hash.slice(1)).get('token')
  const [password, setPassword] = useState('')
  const save = useAction(async () => {
    await resetPassword(token, password)
    navigate('/login', { replace: true, state: { passwordChanged: true } })
  })

  return (
    <AuthFrame title="Choose a new password">
      {token ? (
        <form className="stack" onSubmit={(event) => {
          event.preventDefault()
          save.run()
        }}>
          <Field label="New password" hint="12 to 72 characters. You are logged out on all devices." error={save.error?.fields?.password}>
            {(props) => (
              <input {...props} type="password" autoComplete="new-password" required minLength={12} maxLength={72}
                value={password} onChange={(event) => setPassword(event.target.value)} />
            )}
          </Field>
          {save.error && <ErrorNote>{save.error.message}</ErrorNote>}
          <Button type="submit" busy={save.busy}>Save password</Button>
        </form>
      ) : <ErrorNote>This link is not complete. Open it from the mail again, or ask for a new one.</ErrorNote>}
      <p className="muted"><Link to="/forgot-password">Ask for a new link</Link></p>
    </AuthFrame>
  )
}
