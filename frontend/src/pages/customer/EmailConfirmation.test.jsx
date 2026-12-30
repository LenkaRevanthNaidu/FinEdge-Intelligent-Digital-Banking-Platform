import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router'
import { Toasts } from '../../components/Toasts.jsx'
import { useApi } from '../../lib/useApi.js'
import { EmailConfirmation, EmailPrompt } from './EmailConfirmation.jsx'

let state
let sent
let shown

function Page() {
  return <EmailConfirmation status={useApi('/email-confirmation')} />
}

beforeEach(() => {
  sent = []
  shown = false
  state = { email: 'asha@example.com', confirmed: false, confirmedForDemo: false, codeRequested: false, demoAvailable: true }
  vi.stubGlobal('fetch', async (path, { method, body }) => {
    if (method === 'POST') sent.push([path, body && JSON.parse(body)])
    if (method === 'POST' && path.endsWith('/confirm')) {
      if (JSON.parse(body).code !== '123456') {
        return new Response(JSON.stringify({ detail: 'Wrong code. Attempts left: 4.', code: 'EMAIL_CODE_WRONG' }), { status: 422 })
      }
      state = { ...state, confirmed: !shown, confirmedForDemo: shown, codeRequested: false }
    } else if (method === 'POST' && path.endsWith('/demo-code')) {
      shown = true
      state = { ...state, codeRequested: false }
      return new Response(JSON.stringify({ code: '123456', expiresAt: '2026-12-30T10:00:00Z' }))
    } else if (method === 'POST') {
      state = { ...state, codeRequested: true }
    }
    return new Response(JSON.stringify(state))
  })
  render(<Toasts><Page /></Toasts>)
})
afterEach(cleanup)

it('asks for a code, shows a wrong one and disappears after the right one', async () => {
  await userEvent.click(await screen.findByRole('button', { name: 'Send me a code' }))
  const input = await screen.findByLabelText('6-digit code')
  await userEvent.type(input, '111111')
  await userEvent.click(screen.getByRole('button', { name: 'Confirm email' }))
  expect(await screen.findByText('Wrong code. Attempts left: 4.')).toBeTruthy()

  await userEvent.clear(input)
  await userEvent.type(input, '123456')
  await userEvent.click(screen.getByRole('button', { name: 'Confirm email' }))
  expect(await screen.findByText('Your email is confirmed.')).toBeTruthy()
  await vi.waitFor(() => expect(screen.queryByText('Confirm your email')).toBeNull())
  expect(sent.at(-1)).toEqual(['/api/v1/email-confirmation/confirm', { code: '123456' }])
})

it('shows the code on the screen for a demo and says that the address gets no mails', async () => {
  await userEvent.click(await screen.findByRole('button', { name: 'Show code on screen (demo)' }))
  expect(await screen.findByText('123456')).toBeTruthy()
  await userEvent.type(await screen.findByLabelText('6-digit code'), '123456')
  await userEvent.click(screen.getByRole('button', { name: 'Confirm email' }))
  expect(await screen.findByText(/Confirmed for the demo only/)).toBeTruthy()
  expect(screen.queryByText('123456')).toBeNull()
  expect(screen.queryByRole('button', { name: 'Show code on screen (demo)' })).toBeNull()
  expect(screen.getByRole('button', { name: 'Send me a code' })).toBeTruthy()

  cleanup()
  render(<MemoryRouter><EmailPrompt /></MemoryRouter>)
  await new Promise((done) => setTimeout(done, 50))
  expect(screen.queryByText(/Confirm your email to get mails/)).toBeNull()
})

it('hides the demo button when the setting is off', async () => {
  cleanup()
  state = { ...state, demoAvailable: false }
  render(<Toasts><Page /></Toasts>)
  await screen.findByRole('button', { name: 'Send me a code' })
  expect(screen.queryByRole('button', { name: 'Show code on screen (demo)' })).toBeNull()
})
