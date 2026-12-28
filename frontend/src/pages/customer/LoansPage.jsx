import { useState } from 'react'
import { Link } from 'react-router'
import { post } from '../../api/client.js'
import { LoanFields } from '../../components/LoanFields.jsx'
import { Quote } from '../../components/Quote.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Dialog, Empty, ErrorNote, Field, Loaded, Note, PageHeader, Table } from '../../components/ui.jsx'
import { AMOUNT_HINT, date, isAmount, label, money } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'
import { AccountOptions } from './AccountOptions.jsx'

export function LoansPage() {
  const loans = useApi('/loans')
  const [applying, setApplying] = useState(false)
  const toast = useToast()
  const pending = loans.data?.some((loan) => loan.status === 'PENDING')

  return (
    <>
      <PageHeader title="Loans" actions={loans.data && !pending && <Button onClick={() => setApplying(true)}>Apply for a loan</Button>} />
      {pending && <Note>A loan officer is looking at your application. You can apply again after the decision.</Note>}
      <Card title="Your loans">
        <Loaded from={loans}>
          {(items) => (items.length === 0 ? <Empty title="You have no loans.">Try the <Link to="/calculator">EMI calculator</Link> first.</Empty> : (
            <Table caption="Your loans" rows={items} columns={[
              { title: 'Loan', cell: (loan) => <Link to={`/loans/${loan.id}`}>{label(loan.type)} loan</Link> },
              { title: 'Status', cell: (loan) => <Badge code={loan.status} /> },
              { title: 'Applied', cell: (loan) => date(loan.submittedAt) },
              { title: 'Amount', align: 'end', cell: (loan) => money(loan.amount) },
              { title: 'EMI', align: 'end', cell: (loan) => money(loan.monthlyInstalment) },
              { title: 'Months', align: 'end', cell: (loan) => loan.termMonths },
            ]} />
          ))}
        </Loaded>
      </Card>
      {applying && (
        <ApplyDialog onClose={() => setApplying(false)} onDone={() => {
          setApplying(false)
          toast('Your application was sent.')
          loans.reload()
        }} />
      )}
    </>
  )
}

function ApplyDialog({ onClose, onDone }) {
  const products = useApi('/loans/products')
  const accounts = useApi('/accounts')
  return (
    <Dialog title="Apply for a loan" onClose={onClose}>
      <Loaded from={products}>
        {(offers) => (
          <Loaded from={accounts}>
            {(items) => {
              const active = items.filter((account) => account.status === 'ACTIVE')
              return active.length === 0
                ? <Empty title="You need an active account first."><Link to="/accounts">Go to accounts</Link></Empty>
                : <ApplyForm products={offers} accounts={active} onDone={onDone} />
            }}
          </Loaded>
        )}
      </Loaded>
    </Dialog>
  )
}

/** Two steps: fill in, then see the exact cost before anything is sent. */
function ApplyForm({ products, accounts, onDone }) {
  const form = useForm({ type: 'PERSONAL', amount: '', termMonths: '12', monthlyIncome: '', accountId: accounts[0].id })
  const [problem, setProblem] = useState({})
  const [offer, setOffer] = useState(null) // {quote, application}: the cost of exactly what will be sent
  const showCost = useAction(async () => {
    const application = {
      ...form.values, amount: form.values.amount.trim(), monthlyIncome: form.values.monthlyIncome.trim(),
      termMonths: Number(form.values.termMonths),
    }
    const wrong = {}
    if (!isAmount(application.amount)) wrong.amount = AMOUNT_HINT
    if (!isAmount(application.monthlyIncome)) wrong.monthlyIncome = AMOUNT_HINT
    setProblem(wrong)
    if (Object.keys(wrong).length > 0) return
    const { type, amount, termMonths } = application
    setOffer({ application, quote: await post('/loans/quote', { type, amount, termMonths }) })
  })
  const apply = useAction(async () => {
    await post('/loans', offer.application)
    onDone()
  })

  if (offer) {
    return (
      <div className="stack">
        <Quote quote={offer.quote} />
        {apply.error && <ErrorNote>{apply.error.message}</ErrorNote>}
        <div className="actions">
          <Button busy={apply.busy} onClick={apply.run}>Send application</Button>
          <Button variant="secondary" disabled={apply.busy} onClick={() => {
            apply.clear()
            setOffer(null)
          }}>Change</Button>
        </div>
      </div>
    )
  }
  return (
    <form className="stack" onSubmit={(event) => {
      event.preventDefault()
      showCost.run()
    }}>
      <LoanFields products={products} form={form} problem={{ ...problem, ...showCost.error?.fields }} />
      <Field label="Monthly income in rupees" error={problem.monthlyIncome} hint="All your instalments together can be at most half of it.">
        {(props) => <input {...props} {...form.field('monthlyIncome')} inputMode="decimal" autoComplete="off" required />}
      </Field>
      <Field label="Pay the money into">
        {(props) => <select {...props} {...form.field('accountId')}><AccountOptions accounts={accounts} /></select>}
      </Field>
      {showCost.error && <ErrorNote>{showCost.error.message}</ErrorNote>}
      <div><Button type="submit" busy={showCost.busy}>See the cost</Button></div>
    </form>
  )
}
