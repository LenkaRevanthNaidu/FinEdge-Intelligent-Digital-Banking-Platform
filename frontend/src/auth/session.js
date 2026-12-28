import { createContext, use } from 'react'

export const SessionContext = createContext(null)

/** The logged-in user: {id, email, status, roles, createdAt}, or null. */
export const useUser = () => use(SessionContext)
