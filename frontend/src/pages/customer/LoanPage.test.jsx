import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { Toasts } from '../../components/Toasts.jsx'
import { openCheckout } from '../../lib/razorpay.js'
import { LoanPage } from './LoanPage.jsx'

vi.mock('../../lib/razorpay.js', () => ({ openCheckout: vi.fn() }))

let confirmed
let sent

beforeEach(() => {
  // jsdom has no dialog methods
  HTMLDialogElement.prototype.showModal = function open() { this.open = true }
  HTMLDialogElement.prototype.close = function close() { this.open = false }
  sent = []
  confirmed = { status: 'PAID', outcome: 'INSTALMENT_PAID' }
  vi.stubGlobal('fetch', async (url, { method, body }) => {
    const path = url.replace('/api/v1', '')
    if (method === 'POST') sent.push([path, body && JSON.parse(body)])
    return new Response(JSON.stringify({
      '/loans/l1': {
        type: 'PERSONAL', status: 'ACTIVE', amount: '30000.00', termMonths: 3, annualRate: '12.00',
        schedule: [{ number: 1, dueDate: '2027-01-28', amount: '10200.66', lateFee: '0.00', amountDue: '10200.66' }],
      },
      '/accounts': [],
      '/payments/settings': { enabled: true },
      '/payments/loan-instalments': { paymentOrderId: 'p1' },
      '/payments/orders/p1/confirm': confirmed,
      '/payments/orders/p1/check': { status: 'PENDING' },
    }[path]))
  })
})
afterEach(cleanup)

async function pay() {
  render(
    <Toasts><MemoryRouter initialEntries={['/loans/l1']}>
      <Routes><Route path="/loans/:id" element={<LoanPage />} /></Routes>
    </MemoryRouter></Toasts>,
  )
  await userEvent.click(await screen.findByRole('button', { name: 'Pay' }))
  await userEvent.click(await screen.findByRole('button', { name: /Pay with Razorpay/ }))
}

it('closes its dialog before Razorpay opens, then confirms the instalment', async () => {
  let dialogOpen
  openCheckout.mockImplementation(async () => {
    dialogOpen = document.querySelector('dialog') !== null
    return { razorpayPaymentId: 'pay_1', razorpaySignature: 'abc' }
  })
  await pay()
  expect(await screen.findByText('Instalment 1 is paid.')).toBeTruthy()
  expect(dialogOpen).toBe(false)
  expect(sent[0]).toEqual(['/payments/loan-instalments', { loanId: 'l1', instalmentNumber: 1 }])
})

it('says so when the money went to the account instead', async () => {
  confirmed = { status: 'PAID', outcome: 'ACCOUNT_CREDITED' }
  openCheckout.mockResolvedValue({ razorpayPaymentId: 'pay_1', razorpaySignature: 'abc' })
  await pay()
  expect(await screen.findByText(/went to your account/)).toBeTruthy()
})

it('keeps the instalment open when the window was closed', async () => {
  openCheckout.mockResolvedValue(null)
  await pay()
  expect(await screen.findByText(/still open/)).toBeTruthy()
})
