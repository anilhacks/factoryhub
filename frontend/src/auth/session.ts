import { createContext, useContext } from 'react'

export interface Session {
  accessToken: string
  roles: string[]
  /** Customer or vendor ID for external users; absent for factoryHub staff. */
  tenantId?: string
  displayName?: string
  email?: string
  /** Seconds until the access token expires; the provider refreshes it shortly before. */
  expiresIn?: number
}

export interface SessionContextValue {
  session: Session | null
  /** True while the provider checks the refresh cookie after a page load. */
  restoring: boolean
  signIn: (session: Session) => void
  signOut: () => Promise<void>
}

export const SessionContext = createContext<SessionContextValue | null>(null)

export function useSession(): SessionContextValue {
  const value = useContext(SessionContext)
  if (!value) throw new Error('useSession must be used inside <SessionProvider>')
  return value
}
