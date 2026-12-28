import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { post } from '../../api/client.js'
import { DocumentList } from '../../components/DocumentList.jsx'
import { ReasonDialog } from '../../components/ReasonDialog.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, ErrorNote, Loaded, PageHeader } from '../../components/ui.jsx'
import { calendarDate, dateTime, label } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

export function KycReviewPage() {
  const { id } = useParams()
  const submission = useApi(`/kyc/submissions/${id}`)
  const [rejecting, setRejecting] = useState(false)
  const navigate = useNavigate()
  const toast = useToast()
  const done = (text) => {
    toast(text)
    navigate('/kyc')
  }
  const approve = useAction(async () => {
    await post(`/kyc/submissions/${id}/approve`)
    done(`${submission.data.customerName} is verified.`)
  })

  return (
    <>
      <PageHeader title={submission.data?.customerName ?? 'KYC review'}><Link to="/kyc">All waiting submissions</Link></PageHeader>
      <Loaded from={submission}>
        {(data) => (
          <div className="split">
            <Card title="Details" actions={<Badge code={data.status} />}>
              <Details items={[
                ['Name', data.customerName],
                ['Date of birth', calendarDate(data.dateOfBirth)],
                [label(data.idType), data.idNumber],
                ['Address', data.address],
                ['Sent', dateTime(data.submittedAt)],
                ...(data.rejectionReason ? [['Rejected because', data.rejectionReason]] : []),
              ]} />
            </Card>
            <Card title="Documents" className="stack">
              <DocumentList submission={data} />
              {approve.error && <ErrorNote>{approve.error.message}</ErrorNote>}
              {data.status === 'PENDING' && (
                <div className="actions">
                  <Button busy={approve.busy} onClick={approve.run}>Approve</Button>
                  <Button variant="secondary" disabled={approve.busy} onClick={() => setRejecting(true)}>Reject</Button>
                </div>
              )}
            </Card>
          </div>
        )}
      </Loaded>
      {rejecting && (
        <ReasonDialog title="Reject these documents?" label="Reason" hint="The customer sees this text and can send new documents."
          confirm="Reject" onClose={() => setRejecting(false)} onSubmit={async (reason) => {
            await post(`/kyc/submissions/${id}/reject`, { reason })
            done('The documents were rejected.')
          }} />
      )}
    </>
  )
}
