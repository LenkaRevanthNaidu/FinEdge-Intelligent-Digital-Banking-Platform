const rupees = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'USD' })
const dates = new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeZone: 'Asia/Kolkata' })
const moments = new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Kolkata' })
const calendarDates = new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeZone: 'UTC' })

/**
 * The backend sends money as text, such as "1500.50". Intl formats that text digit by digit.
 * Number("1500.50") would turn it into a floating point value, so never do sums with it here.
 */
export const money = (amount) => (amount == null ? '–' : rupees.format(amount))

export const date = (instant) => (instant ? dates.format(new Date(instant)) : '–')
export const dateTime = (instant) => (instant ? moments.format(new Date(instant)) : '–')

/** For plain dates such as a birthday, which must not shift with the time zone. */
export const calendarDate = (day) => (day ? calendarDates.format(new Date(`${day}T00:00:00Z`)) : '–')

/** Today in the bank's time zone as yyyy-mm-dd, moved by a number of days. */
export function bankDay(offset = 0) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(Date.now() + offset * 86_400_000)
}

export const accountNumber = (number) => (number ? number.replace(/(\d{4})(?=\d)/g, '$1 ') : '–')

/** LOAN_DISBURSEMENT becomes "Loan disbursement", and KYC_APPROVED becomes "KYC approved". */
export function label(code) {
  if (!code) return '–'
  const words = code.replaceAll('_', ' ').toLowerCase().replace(/\b(kyc|otp)\b/g, (short) => short.toUpperCase())
  return words[0].toUpperCase() + words.slice(1)
}

export const fileSize = (bytes) => (bytes < 1024 * 1024 ? `${Math.ceil(bytes / 1024)} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`)

/** What the backend accepts: up to 15 digits, at most 2 decimals, more than zero. */
export const isAmount = (text) => /^\d{1,15}(\.\d{1,2})?$/.test(text) && /[1-9]/.test(text)
export const AMOUNT_HINT = 'Enter an amount such as 1500 or 1500.50.'
