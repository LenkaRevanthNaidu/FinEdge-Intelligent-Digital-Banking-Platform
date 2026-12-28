/**
 * Money requests carry an Idempotency-Key. If the answer gets lost, the customer presses the button again,
 * and the same key tells the backend "this is the same request", so the money moves once.
 * The key changes only when the details change or after a success.
 */
export function createKeyKeeper() {
  let details = null
  let key = null
  return {
    keyFor(body) {
      const text = JSON.stringify(body)
      if (text !== details) {
        details = text
        key = randomKey()
      }
      return key
    },
    forget() {
      details = null
    },
  }
}

function randomKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
}
