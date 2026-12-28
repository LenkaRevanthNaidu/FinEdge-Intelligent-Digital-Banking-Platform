import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { post } from '../../api/client.js'
import { Badge, Button, Card, Details, Empty, ErrorNote, Field, Loaded, Note, PageHeader, Table } from '../../components/ui.jsx'
import { AMOUNT_HINT, accountNumber, dateTime, isAmount, label, money } from '../../lib/format.js'
import { payOnline } from '../../lib/onlinePayment.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'
import { AccountOptions } from './AccountOptions.jsx'

export function AddMoneyPage() {
  const settings = useApi('/payments/settings')
  const accounts = useApi('/accounts')
  const payments = useApi('/payments/orders')
  const [paid, setPaid] = useState(null)

  function refresh() {
    accounts.reload()
    payments.reload()
  }

  function finish(payment) {
    setPaid(payment)
    refresh()
  }

  return (
    <>
      <PageHeader title="Add money">Pay with Razorpay in test mode. No real money moves.</PageHeader>
      <Loaded from={settings}>
        {(rules) => (
          <Loaded from={accounts}>
            {(items) => {
              if (paid) return <Receipt payment={paid} accounts={items} onAgain={() => setPaid(null)} />
              if (!rules.enabled) {
                return <Note tone="warning">Adding money is not set up yet. The backend needs Razorpay test keys.</Note>
              }
              return <AddMoneyForm accounts={items} rules={rules} onPaid={finish} onUnpaid={refresh} />
            }}
          </Loaded>
        )}
      </Loaded>
      <Loaded from={payments}>
        {(items) => items.length > 0 && <Recent payments={items} canCheck={settings.data?.enabled} onPaid={finish} />}
      </Loaded>
    </>
  )
}

function AddMoneyForm({ accounts, rules, onPaid, onUnpaid }) {
  const [params] = useSearchParams()
  const active = accounts.filter((account) => account.status === 'ACTIVE')
  const { values, field } = useForm({
    account: (active.find((account) => account.id === params.get('to')) ?? active[0])?.id ?? '',
    amount: '',
  })
  const [amountError, setAmountError] = useState(null)
  const [notice, setNotice] = useState(null)
  const pay = useAction(async (amount) => {
    try {
      const payment = await payOnline('/payments/orders', { accountId: values.account, amount })
      if (payment.status === 'PAID') onPaid(payment)
      else {
        setNotice('The payment was not finished, so no money was added.')
        onUnpaid()
      }
    } catch (error) {
      onUnpaid()
      if (error.mayBePaid) setNotice('If you paid, do not pay again. Use “Check payment” in the list below.')
      throw error
    }
  })

  if (active.length === 0) {
    return <Card><Empty title="You need an active account to add money."><Link to="/accounts">Go to accounts</Link></Empty></Card>
  }

  function submit(event) {
    event.preventDefault()
    const amount = values.amount.trim()
    setNotice(null)
    setAmountError(isAmount(amount) ? null : AMOUNT_HINT)
    if (isAmount(amount)) pay.run(amount)
  }

  return (
    <Card className="narrow">
      <form className="stack" onSubmit={submit}>
        <Field label="To account">
          {(props) => <select {...props} {...field('account')} disabled={pay.busy}><AccountOptions accounts={active} /></select>}
        </Field>
        <Field
          label="Amount in rupees" error={amountError}
          hint={`Between ${money(rules.minimumAmount)} and ${money(rules.maximumAmount)}.`}
        >
          {(props) => <input {...props} {...field('amount')} disabled={pay.busy} inputMode="decimal" autoComplete="off" required placeholder="0.00" />}
        </Field>
        {pay.error && <ErrorNote>{pay.error.message}</ErrorNote>}
        {notice && <Note tone="warning">{notice}</Note>}
        <div><Button type="submit" busy={pay.busy}>Continue to Razorpay</Button></div>
      </form>
    </Card>
  )
}

function Receipt({ payment, accounts, onAgain }) {
  if (payment.outcome === 'INSTALMENT_PAID') {
    return (
      <Card title="Instalment paid" className="narrow stack">
        <div className="stat-value">{money(payment.amount)}</div>
        <Details items={[
          ['For', purpose(payment)],
          ['Date', dateTime(payment.paidAt)],
          ['Reference', payment.transactionId],
        ]} />
        <div className="actions">
          <Link className="button" to={`/loans/${payment.loanId}`}>Open the loan</Link>
          <Button variant="secondary" onClick={onAgain}>Add money</Button>
        </div>
      </Card>
    )
  }
  const account = accounts.find((item) => item.id === payment.accountId)
  return (
    <Card title="Money added" className="narrow stack">
      {payment.loanId && <Note>{purpose(payment)} was already paid, so this money went to your account.</Note>}
      <div className="stat-value">{money(payment.amount)}</div>
      <Details items={[
        ['To', `${label(account?.type)}, ${accountNumber(account?.accountNumber)}`],
        ['Date', dateTime(payment.paidAt)],
        ['Reference', payment.transactionId],
      ]} />
      <div className="actions">
        <Button onClick={onAgain}>Add more money</Button>
        <Link className="button secondary" to={`/transactions?account=${payment.accountId}`}>Transactions</Link>
      </div>
    </Card>
  )
}

const purpose = (payment) => (payment.loanId ? `Loan instalment ${payment.instalmentNumber}` : 'Add money')

/** Where a customer finds a payment again after closing the browser too early. */
function Recent({ payments, canCheck, onPaid }) {
  const [unpaid, setUnpaid] = useState(null)
  const check = useAction(async (id) => {
    setUnpaid(null)
    const payment = await post(`/payments/orders/${id}/check`)
    if (payment.status === 'PAID') onPaid(payment)
    else setUnpaid('Razorpay has not received this payment.')
  })
  return (
    <Card title="Recent payments">
      {check.error && <ErrorNote>{check.error.message}</ErrorNote>}
      {unpaid && <Note>{unpaid}</Note>}
      <Table
        caption="Recent payments" rows={payments}
        columns={[
          { title: 'Date', cell: (payment) => dateTime(payment.createdAt) },
          { title: 'For', cell: purpose },
          { title: 'Amount', align: 'end', cell: (payment) => money(payment.amount) },
          { title: 'Status', cell: (payment) => <Badge code={payment.status} /> },
          {
            title: 'Action',
            cell: (payment) => (payment.status === 'PENDING' && canCheck
              ? <Button variant="secondary" disabled={check.busy} onClick={() => check.run(payment.id)}>Check payment</Button>
              : '–'),
          },
        ]}
      />
    </Card>
  )
}
