import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { post } from '../../api/client.js'
import { Button, Card, Details, Dialog, Empty, ErrorNote, Field, Loaded, PageHeader } from '../../components/ui.jsx'
import { AMOUNT_HINT, accountNumber, dateTime, isAmount, label, money } from '../../lib/format.js'
import { createKeyKeeper } from '../../lib/idempotency.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'
import { AccountOptions } from './AccountOptions.jsx'

export function TransferPage() {
  const accounts = useApi('/accounts')
  const beneficiaries = useApi('/beneficiaries')
  const [receipt, setReceipt] = useState(null)

  return (
    <>
      <PageHeader title="Transfer money">Between your own accounts, or to a saved beneficiary.</PageHeader>
      {receipt ? <Receipt receipt={receipt} onAgain={() => setReceipt(null)} /> : (
        <Loaded from={accounts}>
          {(items) => (
            <Loaded from={beneficiaries}>
              {(saved) => (
                <TransferForm accounts={items} beneficiaries={saved} onDone={(done) => {
                  setReceipt(done)
                  accounts.reload()
                }} />
              )}
            </Loaded>
          )}
        </Loaded>
      )}
    </>
  )
}

function TransferForm({ accounts, beneficiaries, onDone }) {
  const [params] = useSearchParams()
  const active = accounts.filter((account) => account.status === 'ACTIVE')
  const { values, field } = useForm({
    from: (active.find((account) => account.id === params.get('from')) ?? active[0])?.id ?? '',
    to: beneficiaries.some((saved) => saved.accountNumber === params.get('to')) ? params.get('to') : '',
    amount: '',
    description: '',
  })
  const [amountError, setAmountError] = useState(null)
  const [review, setReview] = useState(null)
  const [keys] = useState(createKeyKeeper)
  const send = useAction(async () => {
    const receipt = await post('/transfers', review, { headers: { 'Idempotency-Key': keys.keyFor(review) } })
    keys.forget()
    onDone(receipt)
  })

  const from = active.find((account) => account.id === values.from)
  const own = active.filter((account) => account.id !== values.from)
  // The account chosen as sender cannot stay chosen as receiver.
  const targets = [
    ...own.map((account) => ({ number: account.accountNumber, name: `My ${account.type.toLowerCase()} account` })),
    ...beneficiaries.map((saved) => ({ number: saved.accountNumber, name: saved.nickname })),
  ]
  const target = targets.find((item) => item.number === values.to)

  if (active.length === 0) {
    return <Card><Empty title="You need an active account to transfer money."><Link to="/accounts">Go to accounts</Link></Empty></Card>
  }

  function check(event) {
    event.preventDefault()
    const amount = values.amount.trim()
    if (!isAmount(amount)) {
      setAmountError(AMOUNT_HINT)
      return
    }
    setAmountError(null)
    send.clear()
    setReview({ fromAccountId: from.id, toAccountNumber: target.number, amount, description: values.description.trim() })
  }

  return (
    <Card className="narrow">
      <form className="stack" onSubmit={check}>
        <Field label="From">
          {(props) => <select {...props} {...field('from')}><AccountOptions accounts={active} /></select>}
        </Field>
        <Field label="To" hint={<>Someone new? <Link to="/beneficiaries">Add a beneficiary</Link> first.</>}>
          {(props) => (
            <select {...props} {...field('to')} value={target ? target.number : ''} required>
              <option value="" disabled>Choose an account</option>
              {targets.map((item) => (
                <option key={item.number} value={item.number}>{item.name} · {accountNumber(item.number)}</option>
              ))}
            </select>
          )}
        </Field>
        <Field label="Amount in rupees" error={amountError}>
          {(props) => <input {...props} {...field('amount')} inputMode="decimal" autoComplete="off" required placeholder="0.00" />}
        </Field>
        <Field label="Description (optional)">
          {(props) => <input {...props} {...field('description')} maxLength={140} />}
        </Field>
        <div><Button type="submit">Review transfer</Button></div>
      </form>
      {review && (
        <Dialog title="Send this money?" onClose={() => !send.busy && setReview(null)}>
          <div className="stack">
            <Details items={[
              ['Amount', <strong key="amount">{money(review.amount)}</strong>],
              ['To', `${target?.name}, ${accountNumber(review.toAccountNumber)}`],
              ['From', `${label(from?.type)}, ${accountNumber(from?.accountNumber)}`],
              ...(review.description ? [['Description', review.description]] : []),
            ]} />
            {send.error && <ErrorNote>{send.error.message}</ErrorNote>}
            {(send.error?.status === 0 || send.error?.status >= 500) && (
              <p className="muted">Not sure whether it went through? Press Send again. The same transfer is never made twice.</p>
            )}
            <div className="actions">
              <Button busy={send.busy} onClick={send.run}>Send money</Button>
              <Button variant="secondary" disabled={send.busy} onClick={() => setReview(null)}>Back</Button>
            </div>
          </div>
        </Dialog>
      )}
    </Card>
  )
}

function Receipt({ receipt, onAgain }) {
  return (
    <Card title="Money sent" className="narrow stack">
      <div className="stat-value">{money(receipt.amount)}</div>
      <Details items={[
        ['From', accountNumber(receipt.fromAccountNumber)],
        ['To', accountNumber(receipt.toAccountNumber)],
        ['Date', dateTime(receipt.createdAt)],
        ['Balance after', money(receipt.balanceAfter)],
        ['Reference', receipt.transactionId],
      ]} />
      <div className="actions">
        <Button onClick={onAgain}>New transfer</Button>
        <Link className="button secondary" to="/transactions">Transactions</Link>
      </div>
    </Card>
  )
}
