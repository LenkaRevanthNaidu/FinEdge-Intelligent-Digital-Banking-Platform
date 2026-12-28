import { Link, useNavigate } from 'react-router'
import { register } from '../api/client.js'
import { AuthFrame } from '../components/AuthFrame.jsx'
import { Button, ErrorNote, Field } from '../components/ui.jsx'
import { bankDay } from '../lib/format.js'
import { useAction } from '../lib/useAction.js'
import { useForm } from '../lib/useForm.js'

export function RegisterPage() {
  const navigate = useNavigate()
  const { values, field } = useForm({
    firstName: '', lastName: '', email: '', phone: '', dateOfBirth: '', password: '',
  })
  const signUp = useAction(async () => {
    const user = await register({ ...values, email: values.email.trim(), phone: values.phone.replace(/[\s-]/g, '') })
    navigate('/login', { state: { registeredEmail: user.email } })
  })
  const problem = signUp.error?.fields ?? {}

  return (
    <AuthFrame title="Open a profile">
      <form
        className="stack"
        onSubmit={(event) => {
          event.preventDefault()
          signUp.run()
        }}
      >
        <div className="two-columns">
          <Field label="First name" error={problem.firstName}>
            {(props) => <input {...props} {...field('firstName')} autoComplete="given-name" required maxLength={80} />}
          </Field>
          <Field label="Last name" error={problem.lastName}>
            {(props) => <input {...props} {...field('lastName')} autoComplete="family-name" required maxLength={80} />}
          </Field>
        </div>
        <Field label="Email" error={problem.email}>
          {(props) => <input {...props} {...field('email')} type="email" autoComplete="username" required maxLength={254} />}
        </Field>
        <div className="two-columns">
          <Field label="Phone" error={problem.phone}>
            {(props) => <input {...props} {...field('phone')} type="tel" autoComplete="tel" required placeholder="+919876543210" />}
          </Field>
          <Field label="Date of birth" error={problem.dateOfBirth} hint="You must be 18 or older.">
            {(props) => <input {...props} {...field('dateOfBirth')} type="date" autoComplete="bday" required max={bankDay()} />}
          </Field>
        </div>
        <Field label="Password" error={problem.password} hint="12 to 72 characters.">
          {(props) => (
            <input {...props} {...field('password')} type="password" autoComplete="new-password" required minLength={12} maxLength={72} />
          )}
        </Field>
        {signUp.error && <ErrorNote>{signUp.error.message}</ErrorNote>}
        <Button type="submit" busy={signUp.busy}>Open profile</Button>
      </form>
      <p className="muted">Already a customer? <Link to="/login">Log in</Link></p>
    </AuthFrame>
  )
}
