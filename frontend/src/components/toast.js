import { createContext, use } from 'react'

export const ToastContext = createContext(() => {})

/** const toast = useToast(); toast('Saved.') */
export const useToast = () => use(ToastContext)
