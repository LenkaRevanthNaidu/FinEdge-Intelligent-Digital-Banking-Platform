import { useEffect, useId, useRef } from 'react'
import { label } from '../lib/format.js'
import { Icon } from './Icon.jsx'

/** The small building blocks every page uses. */

export function PageHeader({ title, children, actions }) {
  return (
    <header className="page-header">
      <title>{`${title} · FinEdge`}</title>
      <div>
        <h1>{title}</h1>
        {children && <p className="muted">{children}</p>}
      </div>
      {actions && <div className="actions">{actions}</div>}
    </header>
  )
}

export function Card({ title, actions, children, className = '' }) {
  return (
    <section className={`card ${className}`}>
      {(title || actions) && (
        <div className="card-header">
          {title && <h2>{title}</h2>}
          {actions && <div className="actions">{actions}</div>}
        </div>
      )}
      {children}
    </section>
  )
}

export function Button({ variant = 'primary', busy = false, type = 'button', disabled, children, ...rest }) {
  return (
    <button type={type} className={`button ${variant}`} disabled={busy || disabled} aria-busy={busy} {...rest}>
      {busy && <span className="spinner small" aria-hidden="true" />}
      {children}
    </button>
  )
}

const TONES = {
  good: ['VERIFIED', 'APPROVED', 'ACTIVE', 'FALSE_POSITIVE', 'CLOSED', 'PAID'],
  warning: ['PENDING_REVIEW', 'PENDING', 'INVESTIGATING', 'MEDIUM', 'OPEN'],
  bad: ['REJECTED', 'FROZEN', 'DISABLED', 'CONFIRMED_FRAUD', 'HIGH', 'OVERDUE'],
}

export function Badge({ code }) {
  const tone = Object.keys(TONES).find((name) => TONES[name].includes(code)) ?? 'neutral'
  return <span className={`badge ${tone}`}>{label(code)}</span>
}

export function Spinner({ label: text = 'Loading' }) {
  return <div className="loading" role="status"><span className="spinner" aria-hidden="true" />{text}…</div>
}

export function ErrorNote({ children }) {
  return <div className="note bad" role="alert"><Icon name="alert" />{children}</div>
}

export function Note({ tone = 'info', children }) {
  return <div className={`note ${tone}`}>{children}</div>
}

export function Empty({ title, children }) {
  return <div className="empty"><strong>{title}</strong>{children && <div>{children}</div>}</div>
}

/** Shows the right thing for a useApi() result: a spinner, the error with a retry, or the content. */
export function Loaded({ from, children }) {
  if (from.error) {
    return (
      <div className="stack">
        <ErrorNote>{from.error.message}</ErrorNote>
        <div><Button variant="secondary" onClick={from.reload}>Try again</Button></div>
      </div>
    )
  }
  return from.data === null ? <Spinner /> : children(from.data)
}

/** Label, input, hint and error, tied together for screen readers. Children receive the input's props. */
export function Field({ label: text, error, hint, children }) {
  const id = useId()
  const describedBy = error || hint ? `${id}-help` : undefined
  return (
    <div className="field">
      <label htmlFor={id}>{text}</label>
      {children({ id, 'aria-describedby': describedBy, 'aria-invalid': error ? true : undefined })}
      {(error || hint) && <div id={describedBy} className={error ? 'field-error' : 'hint'}>{error || hint}</div>}
    </div>
  )
}

/** columns: [{title, cell(row), align}]. On a phone each row becomes a small card with these titles. */
export function Table({ caption, columns, rows, rowKey = (row) => row.id, className = '' }) {
  return (
    <div className={`table-wrap ${className}`}>
      <table>
        <caption className="visually-hidden">{caption}</caption>
        <thead>
          <tr>{columns.map((column) => <th key={column.title} className={column.align}>{column.title}</th>)}</tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={rowKey(row)}>
              {columns.map((column) => (
                <td key={column.title} className={column.align} data-title={column.title}>{column.cell(row)}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** page is the backend's PageResponse. */
export function Pager({ page, onChange }) {
  if (page.totalPages <= 1) return null
  return (
    <nav className="pager" aria-label="Pages">
      <Button variant="secondary" disabled={page.page === 0} onClick={() => onChange(page.page - 1)}>Previous</Button>
      <span>Page {page.page + 1} of {page.totalPages}</span>
      <Button variant="secondary" disabled={page.page + 1 >= page.totalPages} onClick={() => onChange(page.page + 1)}>
        Next
      </Button>
    </nav>
  )
}

export function Tabs({ label: text, options, value, onChange }) {
  return (
    <div className="tabs" role="group" aria-label={text}>
      {options.map((option) => (
        <button key={option} type="button" aria-pressed={option === value} onClick={() => onChange(option)}>
          {label(option)}
        </button>
      ))}
    </div>
  )
}

/** The browser's own dialog element: it traps focus and closes on Escape by itself. */
export function Dialog({ title, onClose, wide = false, children }) {
  const ref = useRef(null)
  const titleId = useId()
  useEffect(() => {
    const dialog = ref.current
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return (
    <dialog
      ref={ref}
      className={wide ? 'wide' : ''}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
    >
      <div className="card-header">
        <h2 id={titleId}>{title}</h2>
        <button type="button" className="icon-button" aria-label="Close" onClick={onClose}><Icon name="close" /></button>
      </div>
      {children}
    </dialog>
  )
}

export function Details({ items }) {
  return (
    <dl className="details">
      {items.map(([name, value]) => <div key={name}><dt>{name}</dt><dd>{value}</dd></div>)}
    </dl>
  )
}

export function Stat({ label: text, value, children }) {
  return (
    <section className="card stat">
      <div className="muted">{text}</div>
      <div className="stat-value">{value}</div>
      {children && <div className="muted">{children}</div>}
    </section>
  )
}
