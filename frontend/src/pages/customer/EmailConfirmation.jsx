import { useState } from 'react'
import { Link } from 'react-router'
import { post } from '../../api/client.js'
import { useToast } from '../../components/toast.js'
import { Button, Card, ErrorNote, Field, Note } from '../../components/ui.jsx'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

const PATH = '/email-confirmation'

/** On the dashboard, until the customer has confirmed the address. Banking works without it. */
export function EmailPrompt() {
  const { data } = useApi(PATH)
  if (!data || data.confirmed) return null
  return (
    <Note tone="warning">
      Confirm your email to get mails about logins and money. <Link to="/profile">Confirm {data.email}</Link>
    </Note>
  )
}

/** On the profile page. status is useApi(PATH), whose answer also tells the page if the address is confirmed. */
export function EmailConfirmation({ status }) {
  const [code, setCode] = useState('')
  const toast = useToast()
  const confirm = useAction(async () => {
    await post(`${PATH}/confirm`, { code })
    toast('Your email is confirmed.')
    status.reload()
  })
  const request = useAction(async () => {
    confirm.clear()
    await post(PATH)
    setCode('')
    toast('A new code is on its way.')
    status.reload()
  })
  const busy = request.busy || confirm.busy
  const { data } = status
  if (!data || data.confirmed) return null
  const error = confirm.error ?? request.error

  return (
    <Card title="Confirm your email" className="narrow">
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        confirm.run()
      }}>
        <p>
          {data.codeRequested
            ? <>We sent a code to <strong>{data.email}</strong>. It can take a minute. Look in the spam folder too.</>
            : <>Get a code at <strong>{data.email}</strong> and type it here. Only do this if the address is yours.</>}
        </p>
        {data.codeRequested && (
          <Field label="6-digit code">
            {(props) => (
              <input {...props} className="code-input" value={code} required inputMode="numeric"
                autoComplete="one-time-code" pattern="[0-9]{6}" title="6 digits" maxLength={6}
                onChange={(event) => setCode(event.target.value.replace(/\D/g, ''))} />
            )}
          </Field>
        )}
        {error && <ErrorNote>{error.message}</ErrorNote>}
        <div className="actions">
          {data.codeRequested && (
            <Button type="submit" busy={confirm.busy} disabled={busy || code.length < 6}>Confirm email</Button>
          )}
          <Button variant={data.codeRequested ? 'secondary' : 'primary'} busy={request.busy} disabled={busy}
            onClick={request.run}>{data.codeRequested ? 'Send a new code' : 'Send me a code'}</Button>
        </div>
      </form>
    </Card>
  )
}
