import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { bankDay } from '../../lib/format.js'
import { TransactionsPage } from './TransactionsPage.jsx'

const ACCOUNTS = [{ id: 'a1', type: 'SAVINGS', status: 'ACTIVE', accountNumber: '100000000017', balance: '10.00' }]
const EMPTY = { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }
let statement
let asked
let saved

beforeEach(() => {
  asked = []
  saved = []
  statement = () => new Response('%PDF', { status: 200 })
  vi.stubGlobal('fetch', async (url) => {
    if (url.includes('/statement')) {
      asked.push(url)
      return statement()
    }
    return Response.json(url.endsWith('/accounts') ? ACCOUNTS : EMPTY)
  })
  // jsdom has no dialogs, no object addresses and no downloads
  HTMLDialogElement.prototype.showModal ??= function showModal() { this.open = true }
  HTMLDialogElement.prototype.close ??= function close() { this.open = false }
  URL.createObjectURL = () => 'blob:statement'
  URL.revokeObjectURL = () => {}
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function click() { saved.push(this.download) })
})
afterEach(() => {
  cleanup()
  vi.restoreAllMocks()
})

async function downloadStatement() {
  render(<MemoryRouter><TransactionsPage /></MemoryRouter>)
  await userEvent.click(await screen.findByRole('button', { name: 'Download statement' }))
  await userEvent.click(screen.getByRole('button', { name: 'Download PDF' }))
}

it('saves the last 30 days as a PDF and closes the dialog', async () => {
  await downloadStatement()
  const [from, to] = [bankDay(-30), bankDay()]
  await waitFor(() => expect(saved).toEqual([`FinEdge-statement-${from}-to-${to}.pdf`]))
  expect(asked).toEqual([`/api/v1/accounts/a1/statement?from=${from}&to=${to}`])
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
})

it('shows why the bank refused and saves nothing', async () => {
  statement = () => Response.json({ code: 'PERIOD_TOO_LONG', detail: 'A statement covers at most one year.' }, { status: 400 })
  await downloadStatement()
  expect(await screen.findByText('A statement covers at most one year.')).toBeTruthy()
  expect(saved).toEqual([])
})
