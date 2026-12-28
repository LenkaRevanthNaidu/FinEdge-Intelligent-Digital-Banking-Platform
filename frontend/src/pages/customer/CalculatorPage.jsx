import { useState } from 'react'
import { post } from '../../api/client.js'
import { LoanFields } from '../../components/LoanFields.jsx'
import { Quote } from '../../components/Quote.jsx'
import { Button, Card, Empty, ErrorNote, Loaded, PageHeader } from '../../components/ui.jsx'
import { AMOUNT_HINT, isAmount } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'

export function CalculatorPage() {
  const products = useApi('/loans/products')
  return (
    <>
      <PageHeader title="EMI calculator">See what a loan costs before you apply.</PageHeader>
      <Loaded from={products}>{(data) => <Calculator products={data} />}</Loaded>
    </>
  )
}

function Calculator({ products }) {
  const form = useForm({ type: 'PERSONAL', amount: '100000', termMonths: '12' })
  const [quote, setQuote] = useState(null)
  const [amountError, setAmountError] = useState(null)
  const calculate = useAction(async () => {
    const amount = form.values.amount.trim()
    setQuote(null)
    setAmountError(isAmount(amount) ? null : AMOUNT_HINT)
    if (!isAmount(amount)) return
    setQuote(await post('/loans/quote', { type: form.values.type, amount, termMonths: Number(form.values.termMonths) }))
  })
  return (
    <div className="split">
      <Card>
        <form className="stack" onSubmit={(event) => {
          event.preventDefault()
          calculate.run()
        }}>
          <LoanFields products={products} form={form} problem={{ amount: amountError, ...calculate.error?.fields }} />
          {calculate.error && <ErrorNote>{calculate.error.message}</ErrorNote>}
          <div><Button type="submit" busy={calculate.busy}>Calculate</Button></div>
        </form>
      </Card>
      <Card title="Cost of the loan">
        {quote ? <Quote quote={quote} /> : <Empty title="Fill in the form and press Calculate." />}
      </Card>
    </div>
  )
}
