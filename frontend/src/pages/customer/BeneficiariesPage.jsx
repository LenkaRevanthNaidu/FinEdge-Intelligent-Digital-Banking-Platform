import { useState } from 'react'
import { Link } from 'react-router'
import { del, post } from '../../api/client.js'
import { useToast } from '../../components/toast.js'
import { Button, Card, Dialog, Empty, ErrorNote, Field, Loaded, PageHeader } from '../../components/ui.jsx'
import { accountNumber } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'

export function BeneficiariesPage() {
  const beneficiaries = useApi('/beneficiaries')
  const [removing, setRemoving] = useState(null)
  const toast = useToast()
  const remove = useAction(async () => {
    await del(`/beneficiaries/${removing.id}`)
    toast(`${removing.nickname} was removed.`)
    setRemoving(null)
    beneficiaries.reload()
  })

  return (
    <>
      <PageHeader title="Beneficiaries">People you send money to.</PageHeader>
      <div className="split">
        <Card title="Saved accounts">
          <Loaded from={beneficiaries}>
            {(items) => (items.length === 0 ? <Empty title="Nobody saved yet." /> : (
              <ul className="list">
                {items.map((saved) => (
                  <li key={saved.id}>
                    <div>
                      <strong className="wrap-anywhere">{saved.nickname}</strong>
                      <div className="muted number">{accountNumber(saved.accountNumber)}</div>
                    </div>
                    <div className="actions">
                      <Link className="button secondary" to={`/transfer?to=${saved.accountNumber}`}>Send money</Link>
                      <Button variant="secondary" aria-label={`Remove ${saved.nickname}`} onClick={() => {
                        remove.clear()
                        setRemoving(saved)
                      }}>Remove</Button>
                    </div>
                  </li>
                ))}
              </ul>
            ))}
          </Loaded>
        </Card>
        <AddBeneficiary onAdded={(added) => {
          toast(`Saved. The account belongs to ${added.holderName}.`)
          beneficiaries.reload()
        }} />
      </div>
      {removing && (
        <Dialog title={`Remove ${removing.nickname}?`} onClose={() => setRemoving(null)}>
          <div className="stack">
            <p>You can add this account again later.</p>
            {remove.error && <ErrorNote>{remove.error.message}</ErrorNote>}
            <div className="actions">
              <Button variant="danger" busy={remove.busy} onClick={remove.run}>Remove</Button>
              <Button variant="secondary" onClick={() => setRemoving(null)}>Keep</Button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  )
}

function AddBeneficiary({ onAdded }) {
  const { values, field, reset } = useForm({ accountNumber: '', nickname: '' })
  const add = useAction(async () => {
    const added = await post('/beneficiaries', {
      accountNumber: values.accountNumber.replace(/\s/g, ''), nickname: values.nickname.trim(),
    })
    reset()
    onAdded(added)
  })
  const problem = add.error?.fields ?? {}
  return (
    <Card title="Add a beneficiary">
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        add.run()
      }}>
        <Field label="Account number" error={problem.accountNumber} hint="12 digits, at this bank.">
          {(props) => <input {...props} {...field('accountNumber')} inputMode="numeric" autoComplete="off" required />}
        </Field>
        <Field label="Nickname" error={problem.nickname}>
          {(props) => <input {...props} {...field('nickname')} required maxLength={60} />}
        </Field>
        {add.error && <ErrorNote>{add.error.message}</ErrorNote>}
        <div><Button type="submit" busy={add.busy}>Add beneficiary</Button></div>
      </form>
    </Card>
  )
}
