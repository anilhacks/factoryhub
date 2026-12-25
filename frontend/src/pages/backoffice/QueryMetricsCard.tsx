import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { FormError } from '../../components/ui/Field'
import { api, errorMessage, unwrap } from '../../lib/api/client'

/** Open and closed queries and response times per engineer (ST-16.3); overdue threads first. */
export function QueryMetricsCard() {
  const [open, setOpen] = useState(false)
  const metrics = useQuery({
    queryKey: ['rfq-query-metrics'],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/query-metrics')),
    enabled: open,
  })
  const hours = (value?: number | null) => (value == null ? '—' : value < 48 ? `${value} h` : `${Math.round(value / 24)} days`)
  return (
    <div className="card flex flex-col gap-3">
      <button type="button" className="flex cursor-pointer items-center justify-between text-left" onClick={() => setOpen(!open)}>
        <span className="section-title">Engineering queries by engineer</span>
        <span className="text-sm text-muted">{open ? 'Hide' : 'Show'}</span>
      </button>
      {open && metrics.isError && <FormError message={errorMessage(metrics.error)} />}
      {open && metrics.data && metrics.data.length === 0 && <p className="text-sm text-muted">No queries yet.</p>}
      {open && metrics.data && metrics.data.length > 0 && (
        <div className="overflow-x-auto">
          <table className="data-table">
            <thead>
              <tr>
                <th scope="col">Engineer</th>
                <th scope="col">Open</th>
                <th scope="col">Waiting for us</th>
                <th scope="col">Waiting for clients</th>
                <th scope="col">Overdue</th>
                <th scope="col">Closed</th>
                <th scope="col">Average first answer</th>
                <th scope="col">Oldest open</th>
              </tr>
            </thead>
            <tbody>
              {metrics.data.map((row) => (
                <tr key={row.engineer.id} className={row.overdue > 0 ? 'bg-[#FBEFE0]' : undefined}>
                  <td>{row.engineer.name}</td>
                  <td>{row.open}</td>
                  <td>{row.awaitingUs}</td>
                  <td>{row.awaitingCustomer}</td>
                  <td className={row.overdue > 0 ? 'font-semibold text-[#8E1F1F]' : undefined}>{row.overdue}</td>
                  <td>{row.closed}</td>
                  <td>{hours(row.averageResponseHours)}</td>
                  <td>{hours(row.oldestOpenHours)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
