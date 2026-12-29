import { useEffect } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { useChat } from '../../chat/chat.js'
import { Conversation } from '../../chat/Conversation.jsx'
import { Icon } from '../../components/Icon.jsx'
import { useToast } from '../../components/toast.js'
import { Button, Card, Loaded, PageHeader } from '../../components/ui.jsx'
import { dateTime } from '../../lib/format.js'
import { useApi } from '../../lib/useApi.js'

/** The large view of the chat window, with all earlier conversations. */
export function AssistantPage() {
  const chat = useChat()
  const toast = useToast()
  const navigate = useNavigate()
  const { state } = useLocation()
  const { reload, ...conversations } = useApi('/assistant/conversations')

  useEffect(() => {
    if (chat.changes > 0) reload()
  }, [chat.changes, reload])

  /** Back to the page the customer came from, with the same chat in the small window. */
  function minimize() {
    chat.setWindowOpen(true)
    navigate(state?.from ?? '/')
  }

  return (
    <>
      <PageHeader title="FinEdge Assistant" actions={(
        <>
          <Button variant="secondary" disabled={chat.busy} onClick={chat.startNew}>New chat</Button>
          <Button variant="secondary" onClick={minimize}><Icon name="minimize" /> Minimize</Button>
          {chat.conversationId && (
            <Button variant="secondary" disabled={chat.busy}
              onClick={() => chat.remove(() => toast('The conversation was deleted.'))}>Delete chat</Button>
          )}
        </>
      )}>Ask about our rules or your own accounts.</PageHeader>
      <div className="split">
        <Card className="chat-page"><Conversation /></Card>
        <Card title="Earlier conversations">
          <Loaded from={{ ...conversations, reload }}>
            {(items) => (items.length === 0 ? <p className="muted">Your conversations appear here.</p> : (
              <ul className="list">
                {items.map((item) => (
                  <li key={item.id}>
                    <div>
                      <button type="button" className="link wrap-anywhere" disabled={chat.busy}
                        aria-current={item.id === chat.conversationId ? 'true' : undefined} onClick={() => chat.open(item.id)}>
                        {item.title}
                      </button>
                      <div className="muted">{dateTime(item.updatedAt)}</div>
                    </div>
                  </li>
                ))}
              </ul>
            ))}
          </Loaded>
        </Card>
      </div>
    </>
  )
}
