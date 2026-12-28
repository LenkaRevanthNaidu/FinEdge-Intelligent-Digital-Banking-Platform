import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { openCheckout } from '../../lib/razorpay.js'
import { AddMoneyPage } from './AddMoneyPage.jsx'

vi.mock('../../lib/razorpay.js', () => ({ openCheckout: vi.fn() }))

const PROOF = { razorpayPaymentId: 'pay_1', razorpaySignature: 'abc' }
let answers
let sent

beforeEach(() => {
  sent = []
  answers = {
    'GET /payments/settings': { enabled: true, minimumAmount: '1.00', maximumAmount: '100000.00' },
    'GET /accounts': [{ id: 'a1', type: 'SAVINGS', status: 'ACTIVE', accountNumber: '100000000001', balance: '0.00' }],
    'GET /payments/orders': [],
    'POST /payments/orders': { paymentOrderId: 'p1', razorpayOrderId: 'order_1' },
    'POST /payments/orders/p1/confirm': { id: 'p1', accountId: 'a1', amount: '500.00', status: 'PAID' },
    'POST /payments/orders/p1/check': { id: 'p1', accountId: 'a1', amount: '500.00', status: 'PENDING' },
  }
  vi.stubGlobal('fetch', async (url, { method, body }) => {
    const call = `${method} ${url.replace('/api/v1', '')}`
    if (method === 'POST') sent.push([call, body && JSON.parse(body)])
    const answer = answers[call]
    return new Response(JSON.stringify(answer), { status: answer.code ? 502 : 200 })
  })
})
afterEach(cleanup)

const open = () => render(<MemoryRouter><AddMoneyPage /></MemoryRouter>)

async function pay(amount) {
  open()
  await userEvent.type(await screen.findByLabelText('Amount in rupees'), amount)
  await userEvent.click(screen.getByRole('button', { name: 'Continue to Razorpay' }))
}

it('shows a receipt only after the backend confirmed the proof', async () => {
  openCheckout.mockResolvedValue(PROOF)
  await pay('500')
  expect(await screen.findByRole('heading', { name: 'Money added' })).toBeTruthy()
  expect(sent).toEqual([
    ['POST /payments/orders', { accountId: 'a1', amount: '500' }],
    ['POST /payments/orders/p1/confirm', PROOF],
  ])
})

it('asks the backend when the window was closed', async () => {
  openCheckout.mockResolvedValue(null)
  await pay('500')
  expect(await screen.findByText(/not finished/)).toBeTruthy()
  expect(sent.at(-1)[0]).toBe('POST /payments/orders/p1/check')
})

it('warns against paying twice when the confirmation fails', async () => {
  openCheckout.mockResolvedValue(PROOF)
  answers['POST /payments/orders/p1/confirm'] = { code: 'PAYMENT_PROVIDER_UNAVAILABLE', detail: 'No answer.' }
  await pay('500')
  expect(await screen.findByText(/do not pay again/)).toBeTruthy()
  expect(screen.queryByRole('heading', { name: 'Money added' })).toBeNull()
})

it('has no form while the backend has no keys', async () => {
  answers['GET /payments/settings'].enabled = false
  open()
  expect(await screen.findByText(/not set up yet/)).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Continue to Razorpay' })).toBeNull()
})
