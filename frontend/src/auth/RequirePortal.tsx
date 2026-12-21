import { Navigate, Outlet } from 'react-router'
import { portalFor, type Portal } from './roles'
import { useSession } from './session'

/** Route guard: only users whose roles map to this portal may enter; others go to sign-in. */
export function RequirePortal({ portal }: { portal: Portal }) {
  const { session, restoring } = useSession()
  if (restoring) return <p className="p-6 text-sm text-muted">Loading…</p>
  if (!session) return <Navigate to="/sign-in" replace />
  if (portalFor(session.roles) !== portal) return <Navigate to="/" replace />
  return <Outlet />
}
