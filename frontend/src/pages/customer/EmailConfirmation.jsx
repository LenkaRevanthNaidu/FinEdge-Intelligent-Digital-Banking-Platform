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
  if (!data || data.confirmed || data.confirmedForDemo) return null
  return (
    <Note tone="warning">
      Confirm your email to get mails about logins and money. <Link to="/profile">Confirm {data.email}</Link>
    </Note>
  )
}

/** On the profile page. status is useApi(PATH), whose answer also tells the page if the address is confirmed. */
export function EmailConfirmation({ status }) {
  const [code, setCode] = useState('')
  const [shownCode, setShownCode] = useState(null)
  const toast = useToast()
  const confirm = useAction(async () => {
    const result = await post(`${PATH}/confirm`, { code })
    setCode('')
    setShownCode(null)
    toast(result.confirmed ? 'Your email is confirmed.' : 'Your email is confirmed for the demo only.')
    status.reload()
  })
  const request = useAction(async () => {
    confirm.clear()
    await post(PATH)
    setCode('')
    setShownCode(null)
    toast('A new code is on its way.')
    status.reload()
  })
  const show = useAction(async () => {
    confirm.clear()
    request.clear()
    const answer = await post(`${PATH}/demo-code`)
    setCode('')
    setShownCode(answer.code)
    status.reload()
  })
  const busy = request.busy || confirm.busy || show.busy
  const { data } = status
  if (!data || data.confirmed) return null
  const error = confirm.error ?? request.error ?? show.error
  const entering = data.codeRequested || shownCode !== null

  return (
    <Card title="Confirm your email" className="narrow">
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        confirm.run()
      }}>
        {data.confirmedForDemo && !entering && (
          <Note>
            Confirmed for the demo only. This address gets no real mails, and transfer codes stay on the screen. If it is
            really yours, confirm it with a code by mail.
          </Note>
        )}
        <p>
          {shownCode !== null
            ? 'Type the code below. It does not prove that the address is yours, so it gets no real mails.'
            : data.codeRequested
              ? <>We sent a code to <strong>{data.email}</strong>. It can take a minute. Look in the spam folder too.</>
              : <>Get a code at <strong>{data.email}</strong> and type it here. Only do this if the address is yours.</>}
        </p>
        {shownCode !== null && (
          <div className="sms" role="status">
            <span className="muted">Demo: this code would come by mail</span>
            <strong>{shownCode}</strong>
          </div>
        )}
        {entering && (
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
          {entering && (
            <Button type="submit" busy={confirm.busy} disabled={busy || code.length < 6}>Confirm email</Button>
          )}
          <Button variant={entering ? 'secondary' : 'primary'} busy={request.busy} disabled={busy}
            onClick={request.run}>{data.codeRequested ? 'Send a new code' : 'Send me a code'}</Button>
          {data.demoAvailable && !data.confirmedForDemo && (
            <Button variant="secondary" busy={show.busy} disabled={busy} onClick={show.run}>Show code on screen (demo)</Button>
          )}
        </div>
      </form>
    </Card>
  )
}
