import { Navigate } from 'react-router'
import { portalFor } from '../auth/roles'
import { useSession } from '../auth/session'

/** Sends a signed-in user to their portal, everyone else to sign-in. */
export function HomeRedirect() {
  const { session, restoring } = useSession()
  if (restoring) return <p className="p-6 text-sm text-muted">Loading…</p>
  const portal = session ? portalFor(session.roles) : undefined
  return <Navigate to={portal ? `/${portal}` : '/sign-in'} replace />
}
