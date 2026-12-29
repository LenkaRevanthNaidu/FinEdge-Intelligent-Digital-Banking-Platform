import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { ChatProvider } from '../../chat/ChatProvider.jsx'
import { Toasts } from '../../components/Toasts.jsx'
import { AssistantPage } from './AssistantPage.jsx'

const answer = {
  id: 'm1', conversationId: 'c1', question: 'Late fee?', answer: 'It is 2% [1]. <b>x</b>', kind: 'ANSWERED',
  sources: [{ number: 1, document: 'Loans and EMI', section: 'Late fee', text: '2% of the instalment' }],
}
let sent
let reply

beforeEach(() => {
  sent = []
  reply = () => new Response(JSON.stringify(answer), { status: 201 })
  vi.stubGlobal('fetch', async (path, { method, body }) => {
    if (method === 'GET') return new Response('[]')
    sent.push(JSON.parse(body))
    return reply()
  })
  render(<MemoryRouter><Toasts><ChatProvider><AssistantPage /></ChatProvider></Toasts></MemoryRouter>)
})
afterEach(cleanup)

async function ask(text) {
  await userEvent.type(screen.getByLabelText('Your question'), text)
  await userEvent.click(screen.getByRole('button', { name: 'Send' }))
}

it('shows the answer with its source and continues the same conversation', async () => {
  await ask('Late fee?')
  expect(await screen.findByText('It is 2% [1]. <b>x</b>')).toBeTruthy() // as text, not as HTML
  expect(screen.getByText('2% of the instalment')).toBeTruthy()

  await ask('When?')
  expect(sent).toEqual([{ conversationId: null, question: 'Late fee?' }, { conversationId: 'c1', question: 'When?' }])
})

it('keeps the question when the request fails', async () => {
  reply = () => new Response(JSON.stringify({ code: 'CHAT_LIMIT_REACHED', detail: 'Try again tomorrow.' }), { status: 429 })
  await ask('Late fee?')
  expect((await screen.findByRole('alert')).textContent).toContain('Try again tomorrow.')
  expect(screen.getByLabelText('Your question').value).toBe('Late fee?')
})
