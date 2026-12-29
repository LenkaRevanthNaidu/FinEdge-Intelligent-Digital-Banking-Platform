import { cleanup, fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { App } from '../App.jsx'
import { SessionContext } from '../auth/session.js'
import { openCheckout } from '../lib/razorpay.js'

let asked

beforeEach(() => {
  asked = []
  vi.stubGlobal('fetch', async (url, options) => {
    if (String(url).endsWith('/assistant/messages')) {
      asked.push(JSON.parse(options.body))
      const { question } = asked.at(-1)
      return new Response(JSON.stringify({
        id: `m${asked.length}`, conversationId: 'c1', question, answer: `Answer to: ${question}`,
        kind: 'ACCOUNT_DATA', sources: [], createdAt: '2026-12-29T10:00:00Z',
      }))
    }
    if (String(url).endsWith('/assistant/conversations')) return new Response('[]')
    return new Response(JSON.stringify({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, unread: 0 }))
  })
})
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function open(path, role = 'CUSTOMER') {
  const user = role && { id: role, email: `${role}@example.com`, roles: [role] }
  render(<SessionContext value={user}><MemoryRouter initialEntries={[path]}><App /></MemoryRouter></SessionContext>)
}

const chatButton = () => screen.queryByRole('button', { name: 'Ask the assistant' })
const chatWindow = () => screen.queryByRole('dialog', { name: 'FinEdge Assistant' })

it('is a button on the pages of a customer and no longer a link in the menu', () => {
  open('/notifications')
  expect(chatButton()).toBeTruthy()
  expect(chatWindow()).toBeNull()
  expect(within(screen.getByRole('navigation', { name: 'Main menu' })).queryByText('AI assistant')).toBeNull()
})

it.each([['BANK_EMPLOYEE'], ['LOAN_OFFICER'], ['FRAUD_ANALYST'], ['ADMIN'], [null]])('is not there for %s', (role) => {
  open('/', role)
  expect(chatButton()).toBeNull()
})

it('keeps the conversation on the next page and on the full page', async () => {
  open('/notifications')
  fireEvent.click(chatButton())
  fireEvent.click(screen.getByRole('button', { name: 'My balance' }))
  await screen.findByText('Answer to: What is my balance?')

  fireEvent.click(within(screen.getByRole('navigation', { name: 'Main menu' })).getByText('Dashboard'))
  expect(within(chatWindow()).getByText('Answer to: What is my balance?')).toBeTruthy()

  fireEvent.click(screen.getByRole('link', { name: 'Open full page' }))
  expect(chatWindow()).toBeNull()
  expect(chatButton()).toBeNull()
  expect(await screen.findByText('Answer to: What is my balance?')).toBeTruthy()

  fireEvent.click(screen.getByRole('button', { name: 'Late fee' }))
  await screen.findByText('Answer to: What is the late fee for a loan?')
  expect(asked.map((body) => body.conversationId)).toEqual([null, 'c1'])
})

it('goes from the full page back to the small window on the page before', async () => {
  open('/notifications')
  fireEvent.click(chatButton())
  fireEvent.click(screen.getByRole('button', { name: 'My balance' }))
  await screen.findByText('Answer to: What is my balance?')
  fireEvent.click(screen.getByRole('link', { name: 'Open full page' }))
  fireEvent.click(screen.getByRole('button', { name: 'Minimize' }))

  expect(screen.getByRole('heading', { level: 1, name: 'Notifications' })).toBeTruthy()
  expect(within(chatWindow()).getByText('Answer to: What is my balance?')).toBeTruthy()
})

it('closes with Escape and gives the focus back to the button', () => {
  open('/notifications')
  fireEvent.click(chatButton())
  expect(document.activeElement).toBe(screen.getByLabelText('Your question'))
  fireEvent.keyDown(document.activeElement, { key: 'Escape' })
  expect(chatWindow()).toBeNull()
  expect(document.activeElement).toBe(chatButton())
})

it('marks the page while the Razorpay window is open, which hides the button', async () => {
  let options
  vi.stubGlobal('Razorpay', function Razorpay(given) {
    options = given
    this.open = () => {}
  })
  const append = vi.spyOn(document.head, 'append').mockImplementation((script) => script.onload())
  const paying = openCheckout({ keyId: 'rzp_test_x', razorpayOrderId: 'order_1', amountInPaise: 100, currency: 'INR' })
  await vi.waitFor(() => expect(options).toBeTruthy())
  expect(document.body.classList.contains('paying')).toBe(true)
  options.modal.ondismiss()
  expect(await paying).toBeNull()
  expect(document.body.classList.contains('paying')).toBe(false)
  append.mockRestore()
})
