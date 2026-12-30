import { useState } from 'react'
import { Button, Field } from '../../components/ui.jsx'
import { dateTime } from '../../lib/format.js'

/** The second half of a risky transfer: the money moves only with the code. sent is what the backend answered. */
export function OtpStep({ sent, sending, resending, onConfirm, onResend, onBack }) {
  const [code, setCode] = useState('')
  const busy = sending || resending
  return (
    <form className="stack" onSubmit={(event) => {
      event.preventDefault()
      onConfirm(code)
    }}>
      <p>{sent.reason} No money has moved yet.</p>
      {sent.emailedTo && (
        <p>We sent the code to <strong>{sent.emailedTo}</strong>. It can take a minute. Look in the spam folder too.</p>
      )}
      {sent.simulatedSms && (
        <div className="sms" role="status">
          <span className="muted">Simulated SMS, in place of your phone</span>
          <span>{sent.simulatedSms}</span>
        </div>
      )}
      <Field label="6-digit code" hint={`Valid until ${dateTime(sent.expiresAt)}.`}>
        {(props) => (
          <input {...props} className="code-input" value={code} required autoFocus inputMode="numeric"
            autoComplete="one-time-code" pattern="[0-9]{6}" title="6 digits" maxLength={6}
            onChange={(event) => setCode(event.target.value.replace(/\D/g, ''))} />
        )}
      </Field>
      <div className="actions">
        <Button type="submit" busy={sending} disabled={busy || code.length < 6}>Confirm and send</Button>
        <Button variant="secondary" busy={resending} disabled={busy} onClick={onResend}>Send a new code</Button>
        <Button variant="secondary" disabled={busy} onClick={onBack}>Back</Button>
      </div>
    </form>
  )
}
