import { useEffect, useRef } from 'react'
import { Link, useLocation } from 'react-router'
import { Icon } from '../components/Icon.jsx'
import { useChat } from './chat.js'
import { Conversation } from './Conversation.jsx'

/** The round button on every customer page and the window above it. CSS hides both while a dialog or payment is open. */
export function ChatWidget() {
  const chat = useChat()
  const { windowOpen: open, setWindowOpen: setOpen } = chat
  const { pathname, search } = useLocation()
  const input = useRef(null)
  const button = useRef(null)

  useEffect(() => {
    if (open) input.current.focus()
  }, [open])

  function close() {
    setOpen(false)
    button.current.focus()
  }

  return (
    <div className="chat-widget">
      {open && (
        <section
          id="chat-window" className="chat-window" role="dialog" aria-label="FinEdge Assistant"
          onKeyDown={(event) => event.key === 'Escape' && close()}
        >
          <header className="chat-header">
            <span className="avatar" aria-hidden="true"><Icon name="bot" /></span>
            <div className="chat-title"><strong>FinEdge Assistant</strong><span>AI assistant</span></div>
            <button type="button" className="icon-button" aria-label="New chat" title="New chat" disabled={chat.busy} onClick={chat.startNew}>
              <Icon name="add" />
            </button>
            <Link
              to="/assistant" state={{ from: pathname + search }} onClick={() => setOpen(false)}
              className="icon-button" aria-label="Open full page" title="Open full page"
            >
              <Icon name="expand" />
            </Link>
            <button type="button" className="icon-button" aria-label="Close chat" title="Close" onClick={close}>
              <Icon name="close" />
            </button>
          </header>
          <Conversation inputRef={input} />
        </section>
      )}
      <button
        ref={button} type="button" className="chat-button" aria-label={open ? 'Hide the assistant' : 'Ask the assistant'}
        aria-expanded={open} aria-controls="chat-window" onClick={() => setOpen(!open)}
      >
        <Icon name={open ? 'close' : 'bot'} />
        {!open && <span className="chat-hint" aria-hidden="true">Need help? Ask FinEdge Assistant</span>}
      </button>
    </div>
  )
}
