import { useState } from 'react'
import { Link } from 'react-router'
import { post, put } from '../../api/client.js'
import { useUser } from '../../auth/session.js'
import { useToast } from '../../components/toast.js'
import { Badge, Button, Card, Dialog, ErrorNote, Field, Loaded, PageHeader, Pager, Table } from '../../components/ui.jsx'
import { date, label } from '../../lib/format.js'
import { useAction } from '../../lib/useAction.js'
import { useApi } from '../../lib/useApi.js'
import { useForm } from '../../lib/useForm.js'

const STAFF_ROLES = {
  BANK_EMPLOYEE: 'Reviews KYC, deposits cash and freezes accounts of assigned customers.',
  LOAN_OFFICER: 'Approves and rejects loans.',
  FRAUD_ANALYST: 'Investigates fraud alerts and can freeze the account.',
  ADMIN: 'Manages users, assigns customers and reads reports.',
}

export function UsersPage() {
  const me = useUser()
  const [page, setPage] = useState(0)
  const users = useApi(`/admin/users?page=${page}`)
  const [creating, setCreating] = useState(false)
  const [changing, setChanging] = useState(null)
  const toast = useToast()
  const change = useAction(async () => {
    const status = changing.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
    await put(`/admin/users/${changing.id}/status`, { status })
    toast(`${changing.email} is now ${status.toLowerCase()}.`)
    setChanging(null)
    users.reload()
  })
  const disabling = changing?.status === 'ACTIVE'

  return (
    <>
      <PageHeader title="Users" actions={<Button onClick={() => setCreating(true)}>Add staff</Button>}>
        Customers register themselves. Staff get their login and role here.
      </PageHeader>
      <Card>
        <Loaded from={users}>
          {(data) => (
            <>
              <Table caption="Users" rows={data.items} columns={[
                { title: 'Email', cell: (user) => <span className="wrap-anywhere">{user.email}</span> },
                { title: 'Role', cell: (user) => user.roles.map(label).join(', ') },
                { title: 'Status', cell: (user) => <Badge code={user.status} /> },
                { title: 'Since', cell: (user) => date(user.createdAt) },
                { title: 'Activity', cell: (user) => <Link to={`/audit?${new URLSearchParams({ actor: user.email })}`} aria-label={`What ${user.email} did`}>What they did</Link> },
                {
                  title: 'Access', align: 'end',
                  cell: (user) => (user.id === me.id ? 'You' : (
                    <Button variant="secondary" aria-label={`${user.status === 'ACTIVE' ? 'Disable' : 'Enable'} ${user.email}`} onClick={() => {
                      change.clear()
                      setChanging(user)
                    }}>{user.status === 'ACTIVE' ? 'Disable' : 'Enable'}</Button>
                  )),
                },
              ]} />
              <Pager page={data} onChange={setPage} />
            </>
          )}
        </Loaded>
      </Card>
      {creating && (
        <StaffDialog onClose={() => setCreating(false)} onDone={(user) => {
          setCreating(false)
          toast(`${user.email} can log in now.`)
          users.reload()
        }} />
      )}
      {changing && (
        <Dialog title={`${disabling ? 'Disable' : 'Enable'} this user?`} onClose={() => !change.busy && setChanging(null)}>
          <div className="stack">
            <p className="wrap-anywhere">
              {changing.email} {disabling ? 'can no longer log in. A session that is open ends within 10 minutes.' : 'can log in again.'}
            </p>
            {change.error && <ErrorNote>{change.error.message}</ErrorNote>}
            <div className="actions">
              <Button variant={disabling ? 'danger' : 'primary'} busy={change.busy} onClick={change.run}>{disabling ? 'Disable' : 'Enable'}</Button>
              <Button variant="secondary" disabled={change.busy} onClick={() => setChanging(null)}>Cancel</Button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  )
}

function StaffDialog({ onClose, onDone }) {
  const { values, field } = useForm({ email: '', password: '', role: 'BANK_EMPLOYEE' })
  const create = useAction(async () => onDone(await post('/admin/users', { ...values, email: values.email.trim() })))
  const problem = create.error?.fields ?? {}
  return (
    <Dialog title="Add staff" onClose={() => !create.busy && onClose()}>
      <form className="stack" onSubmit={(event) => {
        event.preventDefault()
        create.run()
      }}>
        <Field label="Email" error={problem.email}>
          {(props) => <input {...props} {...field('email')} type="email" autoComplete="off" required maxLength={254} />}
        </Field>
        <Field label="Password" error={problem.password} hint="12 to 72 characters.">
          {(props) => <input {...props} {...field('password')} type="password" autoComplete="new-password" required minLength={12} maxLength={72} />}
        </Field>
        <Field label="Role" error={problem.role} hint={STAFF_ROLES[values.role]}>
          {(props) => (
            <select {...props} {...field('role')}>
              {Object.keys(STAFF_ROLES).map((role) => <option key={role} value={role}>{label(role)}</option>)}
            </select>
          )}
        </Field>
        {create.error && <ErrorNote>{create.error.message}</ErrorNote>}
        <div><Button type="submit" busy={create.busy}>Add staff</Button></div>
      </form>
    </Dialog>
  )
}
