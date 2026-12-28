import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { Toasts } from '../../components/Toasts.jsx'
import { DayEndPage } from './DayEndPage.jsx'

let sent
let simulationEnabled

beforeEach(() => {
  // jsdom has no dialog methods
  HTMLDialogElement.prototype.showModal = function open() { this.open = true }
  HTMLDialogElement.prototype.close = function close() { this.open = false }
  sent = []
  simulationEnabled = true
  vi.stubGlobal('fetch', async (url, { method, body }) => {
    if (method === 'POST') sent.push([url, JSON.parse(body)])
    return new Response(JSON.stringify({
      nextDay: '2026-12-28', realToday: '2026-12-29', simulationEnabled, maxDaysPerRequest: 92,
      savingsAnnualRate: '3.00', closedDays: [],
    }))
  })
})
afterEach(cleanup)

it('closes days only after the administrator confirmed it', async () => {
  render(<Toasts><DayEndPage /></Toasts>)
  await userEvent.click(await screen.findByRole('button', { name: 'Close days' }))
  expect(sent).toEqual([])
  await userEvent.click(within(document.querySelector('dialog')).getByRole('button', { name: 'Close days' }))
  expect(await screen.findByText(/The bank is closed up to 28/)).toBeTruthy()
  expect(sent).toEqual([['/api/v1/day-end/close', { lastDay: '2026-12-28' }]])
})

it('offers nothing to close when the simulation is off', async () => {
  simulationEnabled = false
  render(<Toasts><DayEndPage /></Toasts>)
  expect(await screen.findByText('No day is closed yet.')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Close days' })).toBeNull()
})
