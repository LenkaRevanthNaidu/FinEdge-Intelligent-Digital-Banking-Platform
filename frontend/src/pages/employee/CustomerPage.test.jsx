import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { Toasts } from '../../components/Toasts.jsx'
import { CustomerPage } from './CustomerPage.jsx'

const line = (id, type, direction, returnedAmount) => ({
  transactionId: id, type, direction, amount: '100.00', balanceAfter: '0.00', counterparty: '123456789012',
  description: null, createdAt: '2026-12-28T10:00:00Z', returnedAmount,
})
const ANSWERS = {
  '/api/v1/customers/7': { firstName: 'Asha', lastName: 'Rao', kycStatus: 'VERIFIED', dateOfBirth: '1990-01-01' },
  '/api/v1/customers/7/accounts': [{ id: 'a1', type: 'SAVINGS', status: 'ACTIVE', balance: '0.00', accountNumber: '111122223333' }],
  '/api/v1/accounts/a1/transactions?page=0&size=20': {
    items: [line('t1', 'TRANSFER', 'DEBIT', '30.00'), line('t2', 'TRANSFER', 'DEBIT', '100.00'), line('t3', 'TRANSFER', 'CREDIT', null)],
    page: 0, size: 20, totalItems: 3, totalPages: 1,
  },
}
let sent

beforeEach(() => {
  // jsdom has no dialog methods
  HTMLDialogElement.prototype.showModal = function open() { this.open = true }
  HTMLDialogElement.prototype.close = function close() { this.open = false }
  sent = []
  vi.stubGlobal('fetch', async (url, { method, body }) => {
    if (method === 'POST') {
      sent.push([url, JSON.parse(body)])
      return new Response(JSON.stringify({ amount: '50.00', remaining: '20.00' }), { status: 201 })
    }
    return new Response(JSON.stringify(ANSWERS[url]))
  })
})
afterEach(cleanup)

it('reverses a sent transfer once the employee gave a reason and the receiver agreed', async () => {
  render(
    <Toasts>
      <MemoryRouter initialEntries={['/customers/7']}>
        <Routes><Route path="/customers/:id" element={<CustomerPage />} /></Routes>
      </MemoryRouter>
    </Toasts>,
  )
  await userEvent.click(await screen.findByRole('button', { name: 'Transactions' }))
  // Only t1: t2 is fully returned, t3 is money that came in.
  await userEvent.click(await screen.findByRole('button', { name: 'Reverse' }))
  const dialog = within(document.querySelector('dialog'))
  const confirm = dialog.getByRole('button', { name: 'Reverse transfer' })
  await userEvent.type(dialog.getByLabelText('Reason'), 'Wrong person')
  expect(confirm.disabled).toBe(true)
  await userEvent.click(dialog.getByRole('checkbox'))
  await userEvent.click(confirm)
  expect(await screen.findByText(/50\.00 was returned\. .*20\.00 is still missing\./)).toBeTruthy()
  expect(sent).toEqual([['/api/v1/transfers/t1/reversals', { reason: 'Wrong person', receiverAgreed: true }]])
})
