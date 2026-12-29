import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { AuditPage } from './AuditPage.jsx'

const RECORDS = [
  {
    id: 2, createdAt: '2026-12-28T10:00:00Z', actorEmail: 'employee@test.local', action: 'ACCOUNT_STATUS_CHANGED',
    entityType: 'BANK_ACCOUNT', entityId: 'aaaaaaaa-1111', entityEmail: null, details: { status: 'FROZEN', reason: 'LOST CARD' },
  },
  {
    id: 1, createdAt: '2026-12-28T09:00:00Z', actorEmail: null, action: 'LOAN_LATE_FEE_CHARGED',
    entityType: 'LOAN', entityId: 'bbbbbbbb-2222', entityEmail: null, details: { fee: '500.00' },
  },
]
let asked

beforeEach(() => {
  asked = []
  vi.stubGlobal('fetch', async (url) => {
    if (url.endsWith('/actions')) return new Response(JSON.stringify(['ACCOUNT_STATUS_CHANGED', 'KYC_APPROVED']))
    asked.push(url)
    return new Response(JSON.stringify({ items: RECORDS, page: 0, size: 20, totalItems: 41, totalPages: 3 }))
  })
})
afterEach(cleanup)

const open = (path = '/audit') => render(<MemoryRouter initialEntries={[path]}><AuditPage /></MemoryRouter>)

it('shows who did what in plain words', async () => {
  open()
  expect(await screen.findByText('employee@test.local')).toBeTruthy()
  expect(screen.getByText('Frozen')).toBeTruthy()
  expect(screen.getByText('LOST CARD')).toBeTruthy()
  expect(screen.getByText('The bank’s system')).toBeTruthy()
  expect(screen.getByText('₹500.00')).toBeTruthy()
})

it('searches, turns the page and goes back to page one for a new search', async () => {
  open()
  await userEvent.selectOptions(await screen.findByLabelText('What'), await screen.findByRole('option', { name: 'KYC approved' }))
  await userEvent.type(screen.getByLabelText('Who (email)'), 'employee@test.local')
  await userEvent.click(screen.getByRole('button', { name: 'Search' }))
  await userEvent.click(await screen.findByRole('button', { name: 'Next' }))
  expect(asked.at(-1)).toBe('/api/v1/admin/audit?actor=employee%40test.local&action=KYC_APPROVED&page=1')
  await userEvent.click(await screen.findByRole('button', { name: 'Search' }))
  expect(asked.at(-1)).toBe('/api/v1/admin/audit?actor=employee%40test.local&action=KYC_APPROVED')
})

it('opens the story of one record and leaves it again', async () => {
  open()
  await userEvent.click(await screen.findByRole('link', { name: 'Bank account aaaaaaaa' }))
  expect(asked.at(-1)).toBe('/api/v1/admin/audit?entityType=BANK_ACCOUNT&entityId=aaaaaaaa-1111')
  expect(await screen.findByText('Only records about bank account aaaaaaaa-1111')).toBeTruthy()
  await userEvent.click(screen.getByRole('button', { name: 'Clear filters' }))
  expect(asked.at(-1)).toBe('/api/v1/admin/audit?')
})
