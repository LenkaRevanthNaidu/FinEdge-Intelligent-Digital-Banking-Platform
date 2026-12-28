import { post } from '../api/client.js'
import { openCheckout } from './razorpay.js'

/**
 * One payment from start to end: create the order, open Razorpay's window, report the result.
 * Returns the payment as the backend sees it, PAID or still PENDING. An error with mayBePaid set to true
 * means that the customer paid, but the backend could not record it yet.
 */
export async function payOnline(path, body) {
  const checkout = await post(path, body)
  const proof = await openCheckout(checkout)
  const order = `/payments/orders/${checkout.paymentOrderId}`
  // A closed window does not prove that nothing was paid, so the backend asks Razorpay.
  if (!proof) return post(`${order}/check`)
  try {
    return await post(`${order}/confirm`, proof)
  } catch (error) {
    error.mayBePaid = true
    throw error
  }
}
