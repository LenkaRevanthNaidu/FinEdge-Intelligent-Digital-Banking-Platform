import { describe, expect, it } from 'vitest'
import { accountNumber, bankDay, calendarDate, isAmount, label, money } from './format.js'
import { createKeyKeeper } from './idempotency.js'

describe('format', () => {
  it('shows money digit by digit, without floating point rounding', () => {
    expect(money('100000.50')).toBe('₹1,00,000.50')
    expect(money('999999999999999.99')).toBe('₹99,99,99,99,99,99,999.99')
  })

  it('accepts only amounts the backend accepts', () => {
    expect(['1', '1500.5', '0.01', '999999999999999.99'].every(isAmount)).toBe(true)
    expect(['', '0', '0.00', '-5', '1.234', '1e5', '1,000', '1234567890123456'].some(isAmount)).toBe(false)
  })

  it('does not shift a birthday', () => {
    expect(calendarDate('1995-04-20')).toBe('20 Apr 1995')
    expect(bankDay()).toMatch(/^\d{4}-\d{2}-\d{2}$/)
  })

  it('makes codes and account numbers readable', () => {
    expect(label('LOAN_DISBURSEMENT')).toBe('Loan disbursement')
    expect(label('KYC_APPROVED')).toBe('KYC approved')
    expect(accountNumber('123456789012')).toBe('1234 5678 9012')
  })
})

describe('idempotency key', () => {
  it('stays the same for a retry and changes with the details or after a success', () => {
    const keys = createKeyKeeper()
    const first = keys.keyFor({ amount: '5.00' })
    expect(first).toMatch(/^[0-9a-f]{32}$/)
    expect(keys.keyFor({ amount: '5.00' })).toBe(first)
    expect(keys.keyFor({ amount: '6.00' })).not.toBe(first)

    const second = keys.keyFor({ amount: '5.00' })
    keys.forget()
    expect(keys.keyFor({ amount: '5.00' })).not.toBe(second)
  })
})
