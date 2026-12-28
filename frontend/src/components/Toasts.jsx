import { useCallback, useEffect, useState } from 'react'
import { ToastContext } from './toast.js'

const VISIBLE_MS = 5000

export function Toasts({ children }) {
  const [message, setMessage] = useState(null)
  const show = useCallback((text) => setMessage({ text }), [])

  useEffect(() => {
    if (!message) return undefined
    const timer = setTimeout(() => setMessage(null), VISIBLE_MS)
    return () => clearTimeout(timer)
  }, [message])

  return (
    <ToastContext value={show}>
      {children}
      <div className="toast-area" role="status">{message && <div className="toast">{message.text}</div>}</div>
    </ToastContext>
  )
}
