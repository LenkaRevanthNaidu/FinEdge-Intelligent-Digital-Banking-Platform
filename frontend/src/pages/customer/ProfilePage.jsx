import { useState } from 'react'
import { post } from '../../api/client.js'
import { useUser } from '../../auth/session.js'
import { DocumentList } from '../../components/DocumentList.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, ErrorNote, Field, Loaded, Note, PageHeader } from '../../components/ui.jsx'
import { calendarDate, dateTime, label } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'
import { EmailConfirmation } from './EmailConfirmation.jsx'

export function ProfilePage() {
  const user = useUser()
  const profile = useApi('/customers/me')
  const submissions = useApi('/kyc/submissions/me')
  const email = useApi('/email-confirmation')
  const toast = useToast()

  return (
    <>
      <PageHeader title="Profile and KYC" />
      <Loaded from={profile}>
        {(data) => (
          <>
            <Card title="Your details">
              <Details items={[
                ['Name', `${data.firstName} ${data.lastName}`],
                ['Email', user.email + confirmation(email.data)],
                ['Phone', data.phone],
                ['Date of birth', calendarDate(data.dateOfBirth)],
                ['Identity check', <Badge key="kyc" code={data.kycStatus} />],
              ]} />
            </Card>
            <EmailConfirmation status={email} />
            {(data.kycStatus === 'NOT_SUBMITTED' || data.kycStatus === 'REJECTED') && (
              <KycForm onSent={() => {
                toast('Your documents were sent.')
                profile.reload()
                submissions.reload()
              }} />
            )}
          </>
        )}
      </Loaded>
      <Loaded from={submissions}>
        {(items) => items.map((item) => (
          <Card key={item.id} title={`Sent ${dateTime(item.submittedAt)}`} actions={<Badge code={item.status} />} className="stack">
            {item.rejectionReason && <Note tone="warning">Reason: {item.rejectionReason}</Note>}
            <Details items={[[label(item.idType), item.idNumber], ['Address', item.address]]} />
            <DocumentList submission={item} />
          </Card>
        ))}
      </Loaded>
    </>
  )
}

function confirmation(email) {
  if (email?.confirmed) return ' (confirmed)'
  return email?.confirmedForDemo ? ' (confirmed for the demo only)' : ''
}

const MAX_BYTES = 5 * 1024 * 1024
const FILES = { identityProof: 'Identity proof', addressProof: 'Address proof' }

function KycForm({ onSent }) {
  const { values, field } = useForm({ idType: 'PASSPORT', idNumber: '', address: '' })
  const [files, setFiles] = useState({})
  const [tooLarge, setTooLarge] = useState({})
  const send = useAction(async () => {
    const large = Object.fromEntries(Object.keys(FILES)
      .filter((name) => files[name].size > MAX_BYTES).map((name) => [name, 'This file is larger than 5 MB.']))
    setTooLarge(large)
    if (Object.keys(large).length > 0) return
    const form = new FormData()
    Object.entries({ ...values, ...files }).forEach(([name, value]) => form.append(name, value))
    await post('/kyc/submissions', form)
    onSent()
  })
  const problem = { ...send.error?.fields, ...tooLarge }

  return (
    <Card title="Verify your identity" className="narrow">
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        send.run()
      }}>
        <Note tone="warning">This is a simulation. Do not use a real identity number or real documents.</Note>
        <div className="two-columns">
          <Field label="Document type">
            {(props) => (
              <select {...props} {...field('idType')}>
                {['PASSPORT', 'NATIONAL_ID', 'DRIVING_LICENCE'].map((type) => <option key={type} value={type}>{label(type)}</option>)}
              </select>
            )}
          </Field>
          <Field label="Document number" error={problem.idNumber}>
            {(props) => (
              <input {...props} {...field('idNumber')} required pattern="[A-Za-z0-9\-]{5,30}" title="5 to 30 letters or digits" autoComplete="off" />
            )}
          </Field>
        </div>
        <Field label="Address" error={problem.address}>
          {(props) => <textarea {...props} {...field('address')} required maxLength={300} rows={2} autoComplete="off" />}
        </Field>
        {Object.entries(FILES).map(([name, text]) => (
          <Field key={name} label={text} error={problem[name]} hint="PDF, PNG or JPEG, up to 5 MB.">
            {(props) => (
              <input {...props} type="file" required accept=".pdf,.png,.jpg,.jpeg"
                onChange={(event) => setFiles((current) => ({ ...current, [name]: event.target.files[0] }))} />
            )}
          </Field>
        ))}
        {send.error && <ErrorNote>{send.error.message}</ErrorNote>}
        <div><Button type="submit" busy={send.busy}>Send documents</Button></div>
      </form>
    </Card>
  )
}
