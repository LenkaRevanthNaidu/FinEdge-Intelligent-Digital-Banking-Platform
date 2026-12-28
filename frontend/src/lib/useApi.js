import { useCallback, useEffect, useState } from 'react'
import { get } from '../api/client.js'

/**
 * Loads a path and loads it again when the path changes. Pass null to wait.
 * reload() keeps the old data on screen until the new data arrives.
 */
export function useApi(path) {
  const [result, setResult] = useState({ path: null, data: null, error: null })
  const [version, setVersion] = useState(0)

  useEffect(() => {
    if (path === null) return undefined
    const controller = new AbortController()
    get(path, { signal: controller.signal }).then(
      (data) => {
        // The shared session refresh ignores the signal, so an old answer can still arrive here.
        if (!controller.signal.aborted) setResult({ path, data, error: null })
      },
      (error) => {
        if (!controller.signal.aborted) setResult({ path, data: null, error })
      },
    )
    return () => controller.abort()
  }, [path, version])

  const reload = useCallback(() => setVersion((current) => current + 1), [])
  const current = result.path === path
  return {
    data: current ? result.data : null,
    error: current ? result.error : null,
    loading: path !== null && !current,
    reload,
  }
}
