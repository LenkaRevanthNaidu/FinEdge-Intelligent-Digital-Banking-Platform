import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { login } from '../api/client.js'
import { AuthFrame } from '../components/AuthFrame.jsx'
import { Button, ErrorNote, Field, Note } from '../components/ui.jsx'
import { useAction } from '../lib/useAction.js'

export function LoginPage() {
  const { state } = useLocation()
  const navigate = useNavigate()
  const registeredEmail = state?.registeredEmail
  const [email, setEmail] = useState(registeredEmail ?? '')
  const [password, setPassword] = useState('')
  const signIn = useAction(async () => {
    // Every login opens the dashboard, whatever address was open before. Going there first avoids a flash of that page.
    navigate('/', { replace: true, state })
    await login(email.trim(), password)
  })

  return (
    <AuthFrame title="Log in">
      {registeredEmail && <Note tone="good">Your profile is ready. Log in to continue.</Note>}
      {state?.passwordChanged && <Note tone="good">Your password was changed. Log in with the new one.</Note>}
      <form
        className="stack"
        onSubmit={(event) => {
          event.preventDefault()
          signIn.run()
        }}
      >
        <Field label="Email">
          {(props) => (
            <input {...props} type="email" autoComplete="username" required maxLength={254} value={email}
              onChange={(event) => setEmail(event.target.value)} />
          )}
        </Field>
        <Field label="Password">
          {(props) => (
            <input {...props} type="password" autoComplete="current-password" required value={password}
              onChange={(event) => setPassword(event.target.value)} />
          )}
        </Field>
        {signIn.error && <ErrorNote>{signIn.error.message}</ErrorNote>}
        <Button type="submit" busy={signIn.busy}>Log in</Button>
      </form>
      <p className="muted"><Link to="/forgot-password">Forgot password?</Link></p>
      <p className="muted">New here? <Link to="/register">Open a profile</Link></p>
    </AuthFrame>
  )
}
