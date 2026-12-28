import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { post, put } from '../../api/client.js'
import { History } from '../../components/History.jsx'
import { ReasonDialog } from '../../components/ReasonDialog.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, Dialog, Empty, ErrorNote, Field, Loaded, PageHeader } from '../../components/ui.jsx'
import { AMOUNT_HINT, accountNumber, calendarDate, isAmount, label, money } from '../../lib/format.js'
import { createKeyKeeper } from '../../lib/idempotency.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'

export function CustomerPage() {
  const { id } = useParams()
  const customer = useApi(`/customers/${id}`)
  const accounts = useApi(`/customers/${id}/accounts`)
  const [open, setOpen] = useState(null) // {what: 'deposit' | 'status', account} or {what: 'reverse', transfer}
  const [history, setHistory] = useState({ id: null, version: 0 })
  const [keys] = useState(createKeyKeeper) // lives here, so a lost answer survives closing the dialog
  const toast = useToast()
  const done = (text) => {
    toast(text)
    setOpen(null)
    accounts.reload()
    setHistory((current) => ({ ...current, version: current.version + 1 }))
  }
  const freezing = open?.account?.status === 'ACTIVE'

  return (
    <>
      <PageHeader title={customer.data ? `${customer.data.firstName} ${customer.data.lastName}` : 'Customer'}>
        <Link to="/customers">My customers</Link>
      </PageHeader>
      <Loaded from={customer}>
        {(data) => (
          <Card>
            <Details items={[
              ['Phone', data.phone],
              ['Date of birth', calendarDate(data.dateOfBirth)],
              ['Identity check', <Badge key="kyc" code={data.kycStatus} />],
            ]} />
          </Card>
        )}
      </Loaded>
      {customer.data && (
        <Loaded from={accounts}>
          {(items) => (items.length === 0 ? <Card><Empty title="This customer has no accounts." /></Card> : (
            <div className="grid">
              {items.map((account) => (
                <section className="card account-card" key={account.id}>
                  <div className="top"><h2>{label(account.type)}</h2><Badge code={account.status} /></div>
                  <div>
                    <div className="number">{accountNumber(account.accountNumber)}</div>
                    <div className="stat-value">{money(account.balance)}</div>
                  </div>
                  <div className="actions">
                    {account.status === 'ACTIVE' && <Button onClick={() => setOpen({ what: 'deposit', account })}>Deposit cash</Button>}
                    <Button variant="secondary" onClick={() => setOpen({ what: 'status', account })}>
                      {account.status === 'ACTIVE' ? 'Freeze' : 'Unfreeze'}
                    </Button>
                    <Button variant="secondary" aria-pressed={history.id === account.id}
                      onClick={() => setHistory((current) => ({ ...current, id: account.id }))}>Transactions</Button>
                  </div>
                </section>
              ))}
            </div>
          ))}
        </Loaded>
      )}
      {history.id && (
        <Card title={`Transactions of the ${accounts.data?.find((account) => account.id === history.id)?.type.toLowerCase() ?? ''} account`}>
          <History key={`${history.id}-${history.version}`} accountId={history.id}
            onReverse={(transfer) => setOpen({ what: 'reverse', transfer })} />
        </Card>
      )}
      {open?.what === 'deposit' && (
        <DepositDialog account={open.account} keys={keys} onClose={() => setOpen(null)}
          onDone={(receipt) => done(`${money(receipt.amount)} was deposited.`)} />
      )}
      {open?.what === 'reverse' && (
        <ReverseDialog transfer={open.transfer} keys={keys} onClose={() => setOpen(null)}
          onDone={({ amount, remaining }) => done(/[1-9]/.test(remaining)
            ? `${money(amount)} was returned. ${money(remaining)} is still missing.`
            : `${money(amount)} was returned.`)} />
      )}
      {open?.what === 'status' && (
        <ReasonDialog
          title={`${freezing ? 'Freeze' : 'Unfreeze'} this ${open.account.type.toLowerCase()} account?`} label="Reason"
          hint={freezing ? 'No money can leave or reach a frozen account.' : 'Money can move again. Check first that no fraud investigation is open.'}
          confirm={freezing ? 'Freeze account' : 'Unfreeze account'} danger={freezing} onClose={() => setOpen(null)}
          onSubmit={async (reason) => {
            await put(`/accounts/${open.account.id}/status`, { status: freezing ? 'FROZEN' : 'ACTIVE', reason })
            done(freezing ? 'The account is frozen.' : 'The account is active again.')
          }}
        />
      )}
    </>
  )
}

function ReverseDialog({ transfer, keys, onClose, onDone }) {
  const [reason, setReason] = useState('')
  const [receiverAgreed, setReceiverAgreed] = useState(false)
  const reverse = useAction(async () => {
    const path = `/transfers/${transfer.transactionId}/reversals`
    const body = { reason: reason.trim(), receiverAgreed }
    const reversal = await post(path, body, { headers: { 'Idempotency-Key': keys.keyFor({ path, ...body }) } })
    keys.forget()
    onDone(reversal)
  })
  return (
    <Dialog title="Reverse this transfer?" onClose={() => !reverse.busy && onClose()}>
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        reverse.run()
      }}>
        <p className="muted">
          {money(transfer.amount)} to account {accountNumber(transfer.counterparty)}. If the receiver has spent
          some of it, only what is left comes back, and you can reverse the rest later.
        </p>
        <Field label="Reason">
          {(props) => <textarea {...props} required rows={3} maxLength={300} value={reason} onChange={(event) => setReason(event.target.value)} />}
        </Field>
        <label className="check">
          <input type="checkbox" required checked={receiverAgreed} onChange={(event) => setReceiverAgreed(event.target.checked)} />
          The receiver agreed to give the money back
        </label>
        {reverse.error && <ErrorNote>{reverse.error.message}</ErrorNote>}
        <div className="actions">
          <Button type="submit" variant="danger" busy={reverse.busy} disabled={!reason.trim() || !receiverAgreed}>Reverse transfer</Button>
          <Button variant="secondary" disabled={reverse.busy} onClick={onClose}>Cancel</Button>
        </div>
      </form>
    </Dialog>
  )
}

function DepositDialog({ account, keys, onClose, onDone }) {
  const { values, field } = useForm({ amount: '', description: '' })
  const [amountError, setAmountError] = useState(null)
  const deposit = useAction(async () => {
    const amount = values.amount.trim()
    setAmountError(isAmount(amount) ? null : AMOUNT_HINT)
    if (!isAmount(amount)) return
    const body = { toAccountNumber: account.accountNumber, amount, description: values.description.trim() }
    const receipt = await post('/deposits', body, { headers: { 'Idempotency-Key': keys.keyFor(body) } })
    keys.forget()
    onDone(receipt)
  })
  return (
    <Dialog title="Deposit cash" onClose={() => !deposit.busy && onClose()}>
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        deposit.run()
      }}>
        <p className="muted">Into {account.type.toLowerCase()} account {accountNumber(account.accountNumber)}. The money is simulated.</p>
        <Field label="Amount in rupees" error={amountError ?? deposit.error?.fields?.amount}>
          {(props) => <input {...props} {...field('amount')} inputMode="decimal" autoComplete="off" required />}
        </Field>
        <Field label="Description (optional)">{(props) => <input {...props} {...field('description')} maxLength={140} />}</Field>
        {deposit.error && <ErrorNote>{deposit.error.message}</ErrorNote>}
        <div><Button type="submit" busy={deposit.busy}>Deposit</Button></div>
      </form>
    </Dialog>
  )
}
