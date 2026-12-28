import { money } from '../lib/format.js'

/** What a loan costs. The backend calculates every number here. */
export function Quote({ quote }) {
  return (
    <div className="stack">
      <div>
        <div className="muted">Monthly instalment (EMI)</div>
        <div className="stat-value">{money(quote.monthlyInstalment)}</div>
        <div className="muted">for {quote.termMonths} months at {quote.annualRate}% a year</div>
      </div>
      <div>
        <div className="share-bar" aria-hidden="true">
          <span style={{ flex: Number(quote.amount), background: 'var(--series-1)' }} />
          <span style={{ flex: Number(quote.totalInterest), background: 'var(--series-2)' }} />
        </div>
        <div className="legend">
          <div><i style={{ background: 'var(--series-1)' }} />You borrow<b>{money(quote.amount)}</b></div>
          <div><i style={{ background: 'var(--series-2)' }} />Interest<b>{money(quote.totalInterest)}</b></div>
          <div>You repay in total<b>{money(quote.totalPayable)}</b></div>
        </div>
      </div>
    </div>
  )
}
