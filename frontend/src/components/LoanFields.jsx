import { label, money } from '../lib/format.js'
import { Field } from './ui.jsx'

/** The three inputs that the calculator and the application form share. products comes from /loans/products. */
export function LoanFields({ products, form, problem }) {
  const product = products[form.values.type]
  return (
    <>
      <Field label="Loan type" hint={`${product.annualRate}% a year, up to ${money(product.maxAmount)}`}>
        {(props) => (
          <select {...props} {...form.field('type')}>
            {Object.keys(products).map((type) => <option key={type} value={type}>{label(type)}</option>)}
          </select>
        )}
      </Field>
      <Field label="Amount in rupees" error={problem.amount}>
        {(props) => <input {...props} {...form.field('amount')} inputMode="decimal" autoComplete="off" required />}
      </Field>
      <Field label="Months to repay" error={problem.termMonths} hint={`3 to ${product.maxMonths}`}>
        {(props) => <input {...props} {...form.field('termMonths')} type="number" min={3} max={product.maxMonths} required />}
      </Field>
    </>
  )
}
