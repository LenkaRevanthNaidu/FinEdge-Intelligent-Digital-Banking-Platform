import { accountNumber, label, money } from '../../lib/format.js'

export function AccountOptions({ accounts }) {
  return accounts.map((account) => (
    <option key={account.id} value={account.id}>
      {label(account.type)} {accountNumber(account.accountNumber)} · {money(account.balance)}
      {account.status === 'FROZEN' ? ' · Frozen' : ''}
    </option>
  ))
}
