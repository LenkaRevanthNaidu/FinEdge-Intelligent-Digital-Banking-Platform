import { useState } from 'react'
import { post } from '../../api/client.js'
import { Badge, Button, Card, Empty, ErrorNote, Loaded, PageHeader, Pager } from '../../components/ui.jsx'
import { NOTIFICATIONS_READ } from '../../lib/events.js'
import { dateTime } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

export function NotificationsPage() {
  const [page, setPage] = useState(0)
  const notifications = useApi(`/notifications?page=${page}`)
  const markRead = useAction(async (id) => {
    await post(`/notifications/${id}/read`)
    notifications.reload()
    window.dispatchEvent(new Event(NOTIFICATIONS_READ))
  })
  return (
    <>
      <PageHeader title="Notifications" />
      {markRead.error && <ErrorNote>{markRead.error.message}</ErrorNote>}
      <Card>
        <Loaded from={notifications}>
          {(data) => (data.items.length === 0 ? <Empty title="Nothing here yet." /> : (
            <>
              <ul className="list">
                {data.items.map((item) => (
                  <li key={item.id} className={item.readAt ? '' : 'unread'}>
                    <div>
                      <strong>{item.title}</strong> <Badge code={item.type} />
                      <div>{item.message}</div>
                      <div className="muted">{dateTime(item.createdAt)}</div>
                    </div>
                    {!item.readAt && (
                      <Button variant="secondary" disabled={markRead.busy} aria-label={`Mark "${item.title}" as read`}
                        onClick={() => markRead.run(item.id)}>Mark as read</Button>
                    )}
                  </li>
                ))}
              </ul>
              <Pager page={data} onChange={setPage} />
            </>
          ))}
        </Loaded>
      </Card>
    </>
  )
}
