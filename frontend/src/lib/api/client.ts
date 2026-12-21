import createClient, { type Middleware } from 'openapi-fetch'
import type { components, paths } from './schema'

/** Request and response shapes of the API, generated from its OpenAPI document. */
export type Schemas = components['schemas']

/** RFC 9457 problem+json as returned by the API, with its stable error code. */
export interface Problem {
  type?: string
  title?: string
  status?: number
  detail?: string
  code?: string
  errors?: { field: string; message: string }[]
}

let accessToken: string | null = null

/** Called by the session provider; the token lives in memory only. */
export function setAccessToken(token: string | null) {
  accessToken = token
}

const authMiddleware: Middleware = {
  onRequest({ request }) {
    if (accessToken) request.headers.set('Authorization', `Bearer ${accessToken}`)
    return request
  },
}

/** Typed client for the factoryHub REST API (same origin; Vite proxies /api in development). */
export const api = createClient<paths>({ baseUrl: '/' })
api.use(authMiddleware)

export class ApiError extends Error {
  readonly problem: Problem
  constructor(problem: Problem) {
    super(problem.detail ?? problem.title ?? 'Request failed')
    this.problem = problem
  }
}

/** Unwraps an openapi-fetch result for TanStack Query: returns data or throws ApiError. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.error !== undefined || result.data === undefined) {
    const problem: Problem =
      typeof result.error === 'object' && result.error !== null
        ? (result.error as Problem)
        : { status: result.response.status, title: result.response.statusText }
    throw new ApiError(problem)
  }
  return result.data
}

/** The message to show for a failed request. */
export function errorMessage(error: unknown, fallback = 'Something went wrong. Try again.'): string {
  if (error instanceof ApiError) {
    const fieldErrors = error.problem.errors?.map((e) => `${e.field}: ${e.message}`).join('; ')
    return fieldErrors ? `${error.message} (${fieldErrors})` : error.message
  }
  return fallback
}

/** The stable error code of a failed request, for example LINK_EXPIRED. */
export function errorCode(error: unknown): string | undefined {
  return error instanceof ApiError ? error.problem.code : undefined
}
