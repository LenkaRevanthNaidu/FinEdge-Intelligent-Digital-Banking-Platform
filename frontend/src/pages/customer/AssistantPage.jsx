import { useEffect, useRef, useState } from 'react'
import { del, get, post } from '../../api/client.js'
import { useToast } from '../../components/toast.js'
import { Button, Card, ErrorNote, Field, Loaded, Note, PageHeader } from '../../components/ui.jsx'
import { dateTime } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

const EXAMPLES = [
  'What is my balance?',
  'When is my next EMI?',
  'What is the late fee for a loan?',
  'When do I need a one-time code?',
  'How is an EMI calculated?',
  'Which documents do I need for KYC?',
]

export function AssistantPage() {
  const conversations = useApi('/assistant/conversations')
  const [openId, setOpenId] = useState(null) // null: a new conversation
  const [messages, setMessages] = useState([])
  const [question, setQuestion] = useState('')
  const [waitingFor, setWaitingFor] = useState(null) // the question that has no answer yet
  const end = useRef(null)
  const toast = useToast()

  const ask = useAction(async (text) => {
    setWaitingFor(text)
    try {
      const message = await post('/assistant/messages', { conversationId: openId, question: text })
      setOpenId(message.conversationId)
      setMessages((earlier) => [...earlier, message])
      setQuestion('')
      conversations.reload()
    } finally {
      setWaitingFor(null)
    }
  })
  const change = useAction(async (work) => work())
  const busy = ask.busy || change.busy

  useEffect(() => {
    if (messages.length > 0 || waitingFor) end.current?.scrollIntoView({ block: 'nearest' })
  }, [messages, waitingFor])

  function show(id, loaded) {
    setOpenId(id)
    setMessages(loaded)
    ask.clear()
  }

  const open = (id) => change.run(async () => show(id, await get(`/assistant/conversations/${id}`)))
  const remove = () => change.run(async () => {
    await del(`/assistant/conversations/${openId}`)
    show(null, [])
    toast('The conversation was deleted.')
    conversations.reload()
  })

  return (
    <>
      <PageHeader title="AI assistant">
        Ask about FinEdge&apos;s rules or your own accounts. It cannot move money.
      </PageHeader>
      <div className="split">
        <Card title={openId ? 'Conversation' : 'New conversation'} actions={openId && (
          <>
            <Button variant="secondary" disabled={busy} onClick={() => show(null, [])}>New conversation</Button>
            <Button variant="secondary" disabled={busy} onClick={remove}>Delete</Button>
          </>
        )}>
          <div className="stack">
            {change.error && <ErrorNote>{change.error.message}</ErrorNote>}
            {messages.length === 0 && !waitingFor && (
              <div className="examples" role="group" aria-label="Example questions">
                {EXAMPLES.map((example) => (
                  <Button key={example} variant="secondary" disabled={busy} onClick={() => ask.run(example)}>
                    {example}
                  </Button>
                ))}
              </div>
            )}
            <div className="chat" role="log" aria-label="Messages">
              {messages.map((message) => <Exchange key={message.id} message={message} />)}
              {waitingFor && (
                <>
                  <p className="bubble mine">{waitingFor}</p>
                  <p className="bubble muted">Looking in the policies…</p>
                </>
              )}
              <div ref={end} />
            </div>
            <form className="stack" onSubmit={(event) => {
              event.preventDefault()
              if (question.trim()) ask.run(question.trim())
            }}>
              <Field label="Your question" error={ask.error?.fields?.question}
                hint="Questions go to an external AI service. Never type passwords, codes or account numbers.">
                {(props) => (
                  <input {...props} value={question} onChange={(event) => setQuestion(event.target.value)}
                    maxLength={500} autoComplete="off" required />
                )}
              </Field>
              {ask.error && <ErrorNote>{ask.error.message}</ErrorNote>}
              <div><Button type="submit" busy={ask.busy} disabled={busy}>Ask</Button></div>
            </form>
          </div>
        </Card>
        <Card title="Earlier conversations">
          <Loaded from={conversations}>
            {(items) => (items.length === 0 ? <p className="muted">Your conversations appear here.</p> : (
              <ul className="list">
                {items.map((item) => (
                  <li key={item.id}>
                    <div>
                      <button type="button" className="link wrap-anywhere" disabled={busy}
                        aria-current={item.id === openId ? 'true' : undefined} onClick={() => open(item.id)}>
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

/** The answer is shown as plain text, never as HTML, because a language model wrote it. */
function Exchange({ message }) {
  return (
    <>
      <p className="bubble mine">{message.question}</p>
      <div className="bubble stack">
        {message.kind === 'PASSAGES' ? <Note tone="warning">{message.answer}</Note> : <p>{message.answer}</p>}
        {message.kind === 'ACCOUNT_DATA' && (
          <p className="muted">From your accounts, {dateTime(message.createdAt)}. Not sent to the AI service.</p>
        )}
        {message.sources.length > 0 && (
          <div>
            <div className="muted">Sources</div>
            {message.sources.map((source) => (
              <details key={source.number} open={message.kind === 'PASSAGES' && source === message.sources[0]}>
                <summary>[{source.number}] {source.section} <span className="muted">({source.document})</span></summary>
                <p className="muted">{source.text}</p>
              </details>
            ))}
          </div>
        )}
      </div>
    </>
  )
}
