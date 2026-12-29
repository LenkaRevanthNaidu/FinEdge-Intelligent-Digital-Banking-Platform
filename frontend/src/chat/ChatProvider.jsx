import { useState } from 'react'
import { del, get, post } from '../api/client.js'
import { useAction } from '../lib/useAction.js'
import { ChatContext } from './chat.js'

/**
 * Keeps the open conversation above all pages, in the layout. React Router replaces only the page,
 * so the chat stays when the customer moves on.
 */
export function ChatProvider({ children }) {
  const [conversationId, setConversationId] = useState(null) // null: a new conversation
  const [messages, setMessages] = useState([])
  const [draft, setDraft] = useState('')
  const [waitingFor, setWaitingFor] = useState(null) // the question that has no answer yet
  const [windowOpen, setWindowOpen] = useState(false)
  const [changes, setChanges] = useState(0) // tells the list of conversations to load again

  const ask = useAction(async (question) => {
    setWaitingFor(question)
    try {
      const message = await post('/assistant/messages', { conversationId, question })
      setConversationId(message.conversationId)
      setMessages((earlier) => [...earlier, message])
      setDraft((typed) => (typed.trim() === question ? '' : typed))
      setChanges((count) => count + 1)
    } finally {
      setWaitingFor(null)
    }
  })
  const change = useAction(async (work) => work())

  function show(id, loaded) {
    setConversationId(id)
    setMessages(loaded)
  }

  const chat = {
    conversationId, messages, draft, setDraft, waitingFor, changes, windowOpen, setWindowOpen,
    busy: ask.busy || change.busy,
    error: ask.error ?? change.error,
    ask: (question) => {
      change.clear()
      return ask.run(question)
    },
    startNew: () => {
      ask.clear()
      change.clear()
      show(null, [])
    },
    open: (id) => {
      ask.clear()
      return change.run(async () => show(id, await get(`/assistant/conversations/${id}`)))
    },
    remove: (onRemoved) => {
      ask.clear()
      return change.run(async () => {
        await del(`/assistant/conversations/${conversationId}`)
        show(null, [])
        setChanges((count) => count + 1)
        onRemoved()
      })
    },
  }

  return <ChatContext value={chat}>{children}</ChatContext>
}
