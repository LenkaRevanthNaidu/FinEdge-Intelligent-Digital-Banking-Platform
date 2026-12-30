import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import { ForgotPasswordPage } from './ForgotPasswordPage.jsx'
import { LoginPage } from './LoginPage.jsx'
import { ResetPasswordPage } from './ResetPasswordPage.jsx'

afterEach(cleanup)

function open(address, answer) {
  const sent = []
  vi.stubGlobal('fetch', async (path, { body }) => {
    sent.push([path, JSON.parse(body)])
    return answer()
  })
  render(
    <MemoryRouter initialEntries={[address]}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/forgot-password" element={<ForgotPasswordPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
      </Routes>
    </MemoryRouter>,
  )
  return sent
}

it('asks for a link without saying if the address has a login', async () => {
  const sent = open('/forgot-password', () => new Response(null, { status: 202 }))
  await userEvent.type(screen.getByLabelText('Email'), 'asha@example.com')
  await userEvent.click(screen.getByRole('button', { name: 'Send the link' }))
  expect(await screen.findByText(/If this address has a FinEdge login/)).toBeTruthy()
  expect(sent).toEqual([['/api/v1/auth/password-reset', { email: 'asha@example.com' }]])
})

it('sends the token from the link with the new password and goes to the login', async () => {
  const sent = open('/reset-password#token=abc-123', () => new Response(null, { status: 204 }))
  await userEvent.type(screen.getByLabelText('New password'), 'a-brand-new-password')
  await userEvent.click(screen.getByRole('button', { name: 'Save password' }))
  expect(await screen.findByText(/Your password was changed/)).toBeTruthy()
  expect(sent).toEqual([['/api/v1/auth/password-reset/confirm', { token: 'abc-123', password: 'a-brand-new-password' }]])
})

it('shows why an old link does not work', async () => {
  open('/reset-password#token=old', () => new Response(
    JSON.stringify({ detail: 'This link was already used or is too old.', code: 'RESET_LINK_EXPIRED' }), { status: 422 }))
  await userEvent.type(screen.getByLabelText('New password'), 'a-brand-new-password')
  await userEvent.click(screen.getByRole('button', { name: 'Save password' }))
  expect(await screen.findByText(/already used or is too old/)).toBeTruthy()
})
