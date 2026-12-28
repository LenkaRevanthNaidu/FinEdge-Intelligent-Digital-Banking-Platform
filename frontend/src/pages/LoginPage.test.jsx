import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import { LoginPage } from './LoginPage.jsx'

afterEach(cleanup)

const Address = () => <output>{useLocation().pathname}</output>

it('opens the dashboard after a login, whatever page was open before', async () => {
  vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ accessToken: 't', user: { id: '1', roles: ['ADMIN'] } })))
  render(<MemoryRouter initialEntries={['/users']}><LoginPage /><Address /></MemoryRouter>)
  await userEvent.type(screen.getByLabelText('Email'), 'admin@example.com')
  await userEvent.type(screen.getByLabelText('Password'), 'secret')
  await userEvent.click(screen.getByRole('button', { name: 'Log in' }))

  expect(screen.getByRole('status', { name: '' }).textContent).toBe('/')
})
