import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, setAccessToken } from '../lib/api/client'
import { SessionContext, type Session } from './session'
import { sessionFromResponse } from './sessionFromResponse'

let restoreOnce: Promise<Session | null> | null = null

/** Exchanges the HttpOnly refresh cookie for a new access token; null if there is no live session. */
async function refreshSession(): Promise<Session | null> {
  const result = await api.POST('/api/v1/auth/token/refresh')
  return result.data ? sessionFromResponse(result.data) : null
}

/**
 * Restores the session once per page load. Two tabs refreshing at the same moment can make one of
 * them lose the rotation race, so a failed first attempt is retried once with the newer cookie.
 */
function restore(): Promise<Session | null> {
  restoreOnce ??= refreshSession().then(async (session) => {
    if (session) return session
    await new Promise((resolve) => setTimeout(resolve, 500))
    return refreshSession()
  })
  return restoreOnce
}

/**
 * Holds the access token in memory only (never localStorage). The refresh token lives in an
 * HttpOnly cookie the page cannot read; it restores the session after a reload and renews the
 * access token a minute before it expires.
 */
export function SessionProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [restoring, setRestoring] = useState(true)

  const signIn = useCallback((next: Session) => {
    setAccessToken(next.accessToken)
    setSession(next)
  }, [])

  const clear = useCallback(() => {
    setAccessToken(null)
    setSession(null)
  }, [])

  const signOut = useCallback(async () => {
    try {
      await api.POST('/api/v1/auth/logout')
    } finally {
      clear()
    }
  }, [clear])

  useEffect(() => {
    let active = true
    restore()
      .then((restored) => {
        if (active && restored) signIn(restored)
      })
      .catch(() => undefined)
      .finally(() => {
        if (active) setRestoring(false)
      })
    return () => {
      active = false
    }
  }, [signIn])

  const expiresIn = session?.expiresIn
  useEffect(() => {
    if (!expiresIn) return
    const timer = setTimeout(
      () => {
        refreshSession()
          .then((next) => (next ? signIn(next) : clear()))
          .catch(() => clear())
      },
      Math.max(expiresIn - 60, 15) * 1000,
    )
    return () => clearTimeout(timer)
  }, [session, expiresIn, signIn, clear])

  const value = useMemo(() => ({ session, restoring, signIn, signOut }), [session, restoring, signIn, signOut])
  return <SessionContext value={value}>{children}</SessionContext>
}
