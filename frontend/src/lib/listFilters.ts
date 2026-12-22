import { useSearchParams } from 'react-router'

/**
 * Status and search text of a list page, kept in the address (?status=…&q=…) so they survive opening
 * a record and coming back, and can be shared as a link.
 */
export function useListFilters() {
  const [params, setParams] = useSearchParams()
  const set = (key: 'status' | 'q', value: string) =>
    setParams(
      (current) => {
        const next = new URLSearchParams(current)
        if (value) next.set(key, value)
        else next.delete(key)
        return next
      },
      { replace: true },
    )
  return {
    status: params.get('status') ?? '',
    q: params.get('q') ?? '',
    setStatus: (value: string) => set('status', value),
    setQ: (value: string) => set('q', value),
  }
}
