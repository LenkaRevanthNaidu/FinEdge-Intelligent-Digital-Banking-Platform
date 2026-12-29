import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { TransferPage } from './TransferPage.jsx'

const ACCOUNTS = [{ id: 'a1', type: 'SAVINGS', status: 'ACTIVE', balance: '900.00', accountNumber: '111122223333' }]
const FRIENDS = [{ id: 'b1', nickname: 'Ravi', accountNumber: '444455556666' }]
const RECEIPT = {
  transactionId: 't1', amount: '50.00', balanceAfter: '850.00', fromAccountNumber: '111122223333',
  toAccountNumber: '444455556666', createdAt: '2026-12-28T10:00:00Z',
}
let sent
let codes

const answer = (status, body) => new Response(JSON.stringify(body), { status })

beforeEach(() => {
  // jsdom has no dialog methods
  HTMLDialogElement.prototype.showModal = function open() { this.open = true }
  HTMLDialogElement.prototype.close = function close() { this.open = false }
  sent = []
  codes = ['111111', '222222']
  let valid
  vi.stubGlobal('fetch', async (url, { method, body, headers }) => {
    if (method === 'GET') return answer(200, url.endsWith('/accounts') ? ACCOUNTS : FRIENDS)
    const { otp } = JSON.parse(body)
    sent.push([url, otp, headers['Idempotency-Key']])
    if (url.endsWith('/otp')) {
      valid = codes.shift()
      return answer(201, { expiresAt: `2026-12-28T10:0${codes.length}:00Z`, simulatedSms: `${valid} is your FinEdge code` })
    }
    if (!otp) return answer(422, { code: 'OTP_REQUIRED', detail: 'This transfer needs a one-time code.' })
    return otp === valid ? answer(201, RECEIPT) : answer(422, { code: 'OTP_WRONG', detail: 'Wrong code. Attempts left: 2.' })
  })
})
afterEach(cleanup)

it('asks for the one-time code and sends one transfer with one key', async () => {
  render(<MemoryRouter><TransferPage /></MemoryRouter>)
  await userEvent.selectOptions(await screen.findByLabelText('To'), '444455556666')
  await userEvent.type(screen.getByLabelText('Amount in rupees'), '50')
  await userEvent.click(screen.getByRole('button', { name: 'Review transfer' }))
  await userEvent.click(screen.getByRole('button', { name: 'Send money' }))

  expect(await screen.findByText('111111 is your FinEdge code')).toBeTruthy()
  await userEvent.type(screen.getByLabelText('6-digit code'), '999999')
  await userEvent.click(screen.getByRole('button', { name: 'Confirm and send' }))
  expect(await screen.findByText('Wrong code. Attempts left: 2.')).toBeTruthy()

  await userEvent.click(screen.getByRole('button', { name: 'Send a new code' }))
  expect(await screen.findByText('222222 is your FinEdge code')).toBeTruthy()
  expect(screen.queryByText('Wrong code. Attempts left: 2.')).toBeNull()
  await userEvent.type(screen.getByLabelText('6-digit code'), '222222')
  await userEvent.click(screen.getByRole('button', { name: 'Confirm and send' }))

  expect(await screen.findByText('Money sent')).toBeTruthy()
  expect(sent.map(([url, otp]) => [url, otp])).toEqual([
    ['/api/v1/transfers', undefined], ['/api/v1/transfers/otp', undefined], ['/api/v1/transfers', '999999'],
    ['/api/v1/transfers/otp', undefined], ['/api/v1/transfers', '222222'],
  ])
  expect(new Set(sent.map(([, , key]) => key)).size).toBe(1)
})
