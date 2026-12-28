import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { post } from '../../api/client.js'
import { useUser } from '../../auth/session.js'
import { ReasonDialog } from '../../components/ReasonDialog.jsx'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Details, ErrorNote, Loaded, Note, PageHeader } from '../../components/ui.jsx'
import { accountNumber, dateTime, money } from '../../lib/format.js'
import { createKeyKeeper } from '../../lib/idempotency.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'

const RULES = {
  HIGH_VALUE: 'The amount is unusually high.',
  VELOCITY: 'The customer made many transfers in a short time.',
  NEW_BENEFICIARY: 'The money went to a beneficiary added very recently.',
  EMPTIED_ACCOUNT: 'The transfer took almost all the money in the account.',
}

export function FraudAlertPage() {
  const user = useUser()
  const { id } = useParams()
  const alert = useApi(`/fraud/alerts/${id}`)
  const [closing, setClosing] = useState(null) // {fraud: true | false}
  const toast = useToast()
  const [keys] = useState(createKeyKeeper)
  const giveBack = useAction(async () => {
    const path = `/fraud/alerts/${id}/return-money`
    await post(path, undefined, { headers: { 'Idempotency-Key': keys.keyFor(path) } })
    keys.forget()
    toast('The money went back to the sender.')
    alert.reload()
  })
  const act = useAction(async (action, text) => {
    await post(`/fraud/alerts/${id}/${action}`)
    toast(text)
    alert.reload()
  })

  return (
    <>
      <PageHeader title="Fraud alert"><Link to="/fraud">All alerts</Link></PageHeader>
      <Loaded from={alert}>
        {(data) => {
          const { investigation } = data
          const canReturn = data.status === 'CONFIRMED_FRAUD' && investigation.analystId === user.id
            && data.returnedAmount !== data.amount
          const mine = data.status === 'INVESTIGATING' && investigation?.analystId === user.id
          return (
            <>
              <div className="split">
                <Card title="Transfer" actions={<Badge code={data.status} />}>
                  <Details items={[
                    ['Sent from', accountNumber(data.accountNumber)],
                    ['Amount', money(data.amount)],
                    ...(data.status === 'CONFIRMED_FRAUD' ? [['Returned to the sender', money(data.returnedAmount)]] : []),
                    ['Found', dateTime(data.createdAt)],
                    ['Transaction', data.transactionId],
                    ['Customer', data.customerId],
                  ]} />
                </Card>
                <Card title={`Risk score ${data.riskScore}`} actions={<Badge code={data.severity} />}>
                  <ul className="list">{data.reasons.map((rule) => <li key={rule}>{RULES[rule] ?? rule}</li>)}</ul>
                </Card>
              </div>
              <Card title="Investigation" className="stack">
                {investigation && (
                  <Details items={[
                    ['Started', dateTime(investigation.startedAt)],
                    ['Account frozen by this alert', investigation.frozeAccount ? 'Yes' : 'No'],
                    ...(investigation.closedAt ? [['Closed', dateTime(investigation.closedAt)], ['Notes', investigation.notes]] : []),
                  ]} />
                )}
                {act.error && <ErrorNote>{act.error.message}</ErrorNote>}
                {data.status === 'OPEN' && (
                  <div><Button busy={act.busy} onClick={() => act.run('investigate', 'You are investigating this alert.')}>Start investigation</Button></div>
                )}
                {data.status === 'INVESTIGATING' && !mine && <Note>Another analyst is investigating this alert.</Note>}
                {giveBack.error && <ErrorNote>{giveBack.error.message}</ErrorNote>}
                {canReturn && (
                  <>
                    <Note>Returning the money takes what the receiver still has, up to the missing amount. You can repeat it later for the rest.</Note>
                    <div><Button busy={giveBack.busy} onClick={() => giveBack.run()}>Return money to the sender</Button></div>
                  </>
                )}
                {mine && (
                  <div className="actions">
                    {!investigation.frozeAccount && (
                      <Button variant="secondary" busy={act.busy} onClick={() => act.run('freeze-account', 'The account is frozen.')}>Freeze account</Button>
                    )}
                    <Button variant="danger" onClick={() => setClosing({ fraud: true })}>Confirm fraud</Button>
                    <Button variant="secondary" onClick={() => setClosing({ fraud: false })}>False alarm</Button>
                  </div>
                )}
              </Card>
            </>
          )
        }}
      </Loaded>
      {closing && (
        <ReasonDialog
          title={closing.fraud ? 'Confirm this fraud?' : 'Close as a false alarm?'} label="Notes" maxLength={1000}
          hint={closing.fraud ? 'The account is frozen and stays frozen. After this you can return the money to the sender.' : 'If this alert froze the account, it is unfrozen.'}
          confirm={closing.fraud ? 'Confirm fraud' : 'Close alert'} danger={closing.fraud} onClose={() => setClosing(null)}
          onSubmit={async (notes) => {
            await post(`/fraud/alerts/${id}/close`, { confirmedFraud: closing.fraud, notes })
            toast('The alert is closed.')
            setClosing(null)
            alert.reload()
          }}
        />
      )}
    </>
  )
}
