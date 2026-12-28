import { useRef, useState } from 'react'

/** Runs one change at a time, such as a form submit, and remembers its error for the form to show. */
export function useAction(action) {
  const [state, setState] = useState({ busy: false, error: null })
  const running = useRef(false)

  async function run(...args) {
    if (running.current) return
    running.current = true
    setState({ busy: true, error: null })
    try {
      await action(...args)
      setState({ busy: false, error: null })
    } catch (error) {
      setState({ busy: false, error })
    } finally {
      running.current = false
    }
  }

  return { ...state, run, clear: () => setState({ busy: false, error: null }) }
}
