import type { Schemas } from '../lib/api/client'
import type { Session } from './session'

/** Session held in memory from a sign-in or refresh answer. */
export function sessionFromResponse(response: Schemas['SessionResponse']): Session {
  return {
    accessToken: response.accessToken,
    roles: response.user.roles,
    tenantId: response.user.tenantId,
    displayName: response.user.displayName,
    email: response.user.email,
    expiresIn: response.expiresIn,
  }
}
