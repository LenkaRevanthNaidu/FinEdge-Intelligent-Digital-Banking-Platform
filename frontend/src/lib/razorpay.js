const SCRIPT = 'https://checkout.razorpay.com/v1/checkout.js'
let loading = null

/** Loaded only when a customer adds money, so no other page depends on Razorpay. It must come from Razorpay's address. */
function loadScript() {
  loading ??= new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = SCRIPT
    script.onload = resolve
    script.onerror = () => {
      script.remove()
      loading = null // so that the next click tries again
      reject(new Error('Razorpay could not be loaded. Check your connection and try again.'))
    }
    document.head.append(script)
  })
  return loading
}

/**
 * Opens Razorpay's payment window. Card details are typed there and never reach FinEdge.
 * Resolves with the proof for the backend, or with null when the customer closes the window.
 */
export async function openCheckout(checkout) {
  await loadScript()
  document.body.classList.add('paying') // hides the chat button, so that it never covers the payment
  return new Promise((resolve) => {
    new window.Razorpay({
      key: checkout.keyId,
      order_id: checkout.razorpayOrderId,
      amount: checkout.amountInPaise,
      currency: checkout.currency,
      name: 'FinEdge',
      description: 'Add money (test mode, no real money)',
      theme: { color: '#0d2f2a' },
      handler: (answer) => resolve({
        razorpayPaymentId: answer.razorpay_payment_id,
        razorpaySignature: answer.razorpay_signature,
      }),
      modal: { ondismiss: () => resolve(null) },
    }).open()
  }).finally(() => document.body.classList.remove('paying'))
}
