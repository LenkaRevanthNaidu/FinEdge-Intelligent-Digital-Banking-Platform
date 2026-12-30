import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { Toasts } from '../../components/Toasts.jsx'
import { useApi } from '../../lib/useApi.js'
import { EmailConfirmation } from './EmailConfirmation.jsx'

let state
let sent

function Page() {
  return <EmailConfirmation status={useApi('/email-confirmation')} />
}

beforeEach(() => {
  sent = []
  state = { email: 'asha@example.com', confirmed: false, codeRequested: false }
  vi.stubGlobal('fetch', async (path, { method, body }) => {
    if (method === 'POST') sent.push([path, body && JSON.parse(body)])
    if (method === 'POST' && path.endsWith('/confirm')) {
      if (JSON.parse(body).code !== '123456') {
        return new Response(JSON.stringify({ detail: 'Wrong code. Attempts left: 4.', code: 'EMAIL_CODE_WRONG' }), { status: 422 })
      }
      state = { ...state, confirmed: true }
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
