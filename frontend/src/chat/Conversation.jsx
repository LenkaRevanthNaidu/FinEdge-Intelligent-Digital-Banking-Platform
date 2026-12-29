import { useEffect, useRef } from 'react'
import { Icon } from '../components/Icon.jsx'
import { ErrorNote } from '../components/ui.jsx'
import { dateTime } from '../lib/format.js'
import { QUICK_QUESTIONS, useChat } from './chat.js'

/** Greeting, messages and input. The chat window and the full page both show this. */
export function Conversation({ inputRef }) {
  const chat = useChat()
  const log = useRef(null)

  // Scrolls only the messages, never the page behind the chat window.
  useEffect(() => {
    log.current.scrollTop = log.current.scrollHeight
  }, [chat.messages, chat.waitingFor, chat.error])

  return (
    <div className="conversation">
      <div className="chat-log" role="log" aria-label="Messages" tabIndex={0} ref={log}>
        <p className="bubble">
          Hello! I can explain FinEdge&apos;s rules and show your balance, latest transactions and next EMI.
          I cannot move money.
        </p>
        {chat.messages.map((message) => <Exchange key={message.id} message={message} />)}
        {chat.waitingFor && (
          <>
            <p className="bubble mine">{chat.waitingFor}</p>
            <p className="bubble typing"><span className="visually-hidden">The assistant is writing</span><i /><i /><i /></p>
          </>
        )}
        {chat.error && <ErrorNote>{chat.error.message}</ErrorNote>}
      </div>
      <div className="quick" role="group" aria-label="Quick questions">
        {QUICK_QUESTIONS.map((quick) => (
          <button key={quick.label} type="button" disabled={chat.busy} onClick={() => chat.ask(quick.question)}>
            {quick.label}
          </button>
        ))}
      </div>
      <form className="chat-form" onSubmit={(event) => {
        event.preventDefault()
        if (chat.draft.trim() && !chat.busy) chat.ask(chat.draft.trim())
      }}>
        <input
          ref={inputRef} aria-label="Your question" aria-describedby="chat-privacy" placeholder="Type your question"
          value={chat.draft} onChange={(event) => chat.setDraft(event.target.value)} maxLength={500} autoComplete="off"
        />
        <button type="submit" className="button" aria-label="Send" disabled={chat.busy || !chat.draft.trim()}>
          <Icon name="send" />
        </button>
      </form>
      <p id="chat-privacy" className="chat-privacy">
        Questions go to an external AI service. Never type passwords, codes or account numbers.
      </p>
    </div>
  )
}

/** The answer is shown as plain text, never as HTML, because a language model wrote it. */
function Exchange({ message }) {
  return (
    <>
      <p className="bubble mine">{message.question}</p>
      <div className="bubble">
        <p>{message.answer}</p>
        {message.kind === 'ACCOUNT_DATA' && (
          <p className="bubble-note">From your accounts, {dateTime(message.createdAt)}. Not sent to the AI service.</p>
        )}
        {message.sources.length > 0 && (
          <div className="bubble-note">
            {message.kind === 'PASSAGES' ? 'From our policies' : 'Sources'}
            {message.sources.map((source) => (
              <details key={source.number} open={message.kind === 'PASSAGES' && source === message.sources[0]}>
                <summary>[{source.number}] {source.section}</summary>
                <p>{source.text}</p>
              </details>
            ))}
          </div>
        )}
      </div>
    </>
  )
}
