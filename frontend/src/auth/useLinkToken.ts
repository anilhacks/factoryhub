import { useState } from 'react'

/**
 * Reads the one-time token from an emailed link (?token=…) and removes it from the address bar, so
 * it does not stay in history or leak through the Referer header.
 */
export function useLinkToken(): string | null {
  const [token] = useState(() => {
    const url = new URL(window.location.href)
    const value = url.searchParams.get('token')
    if (value) {
      url.searchParams.delete('token')
      window.history.replaceState(window.history.state, '', url.pathname + url.search + url.hash)
    }
    return value
  })
  return token
}
