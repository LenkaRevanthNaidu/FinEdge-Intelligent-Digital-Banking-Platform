import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { App } from './App.jsx'
import { SessionContext } from './auth/session.js'

beforeEach(() => vi.stubGlobal('fetch', async () => new Response(
  JSON.stringify({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0, unread: 0 }),
)))
afterEach(cleanup)

function open(path, role) {
  const user = role && { id: role, email: `${role}@example.com`, roles: [role] }
  render(<SessionContext value={user ?? null}><MemoryRouter initialEntries={[path]}><App /></MemoryRouter></SessionContext>)
}

const menu = () => Array.from(screen.getByRole('navigation', { name: 'Main menu' }).querySelectorAll('a'), (link) => link.textContent)

it('shows the login form at any address when nobody is logged in', () => {
  open('/fraud')
  expect(screen.getByRole('heading', { name: 'Log in' })).toBeTruthy()
})

it.each([
  ['BANK_EMPLOYEE', ['KYC review', 'My customers'], 'KYC review'],
  ['LOAN_OFFICER', ['Loan review', 'EMI calculator'], 'Loan review'],
  ['FRAUD_ANALYST', ['Fraud alerts'], 'Fraud alerts'],
  ['ADMIN', ['Reports', 'Users', 'Customers'], 'Reports'],
])('%s gets only the menu and start page of the role', (role, items, start) => {
  open('/', role)
  expect(menu()).toEqual(items)
  expect(screen.getByRole('heading', { level: 1, name: start })).toBeTruthy()
})

it('does not open a page of another role', () => {
  open('/users', 'FRAUD_ANALYST')
  expect(screen.getByRole('heading', { name: 'Page not found' })).toBeTruthy()
})
