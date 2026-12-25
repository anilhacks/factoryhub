import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { FormError, inputClass } from '../../components/ui/Field'
import { SearchBox } from '../../components/ui/SearchBox'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { useListFilters } from '../../lib/listFilters'
import { formatInr, QUOTATION_FILTERS, QUOTATION_STATES } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'

/**
 * Customer quotations for the back office (EP-18): the latest version of each enquiry's quotation, newest change
 * first. Each row opens the RFQ, where the quotation is prepared, approved, sent and followed up.
 */
export function QuotationsPage() {
  const { status, q, setStatus, setQ } = useListFilters()
  const quotations = useQuery({
    queryKey: ['quotations', status, q],
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/quotations', { params: { query: { ...(status ? { status } : {}), ...(q ? { q } : {}) } } })),
    placeholderData: keepPreviousData,
  })

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Quotations</h1>
        <p className="page-sub">
          The latest quotation of each enquiry. Open one to change it, approve it, log a follow-up or send a revision.
        </p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox className="min-w-64 flex-1" label="Search" value={q} onSearch={setQ} placeholder="Quotation No., Lead No., title or client" />
        <label className="text-[13px] font-semibold text-label">
          Status
          <select className={`${inputClass} w-64`} value={status} onChange={(event) => setStatus(event.target.value)}>
            {QUOTATION_FILTERS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="table-wrap">
        {quotations.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {quotations.isError && (
          <div className="p-5">
            <FormError message={errorMessage(quotations.error)} />
          </div>
        )}
        {quotations.data && quotations.data.length === 0 && (
          <p className="p-5 text-sm text-muted">{q ? `Nothing matches “${q}”.` : 'No quotations here yet. Start one from an RFQ sent to vendors.'}</p>
        )}
        {quotations.data && quotations.data.length > 0 && (
          <table className="data-table min-w-[1040px]">
            <thead>
              <tr>
                <th scope="col">Quotation No.</th>
                <th scope="col">Enquiry</th>
                <th scope="col">Client</th>
                <th scope="col">Status</th>
                <th scope="col">Total (incl. GST)</th>
                <th scope="col">Margin</th>
                <th scope="col">Valid until</th>
                <th scope="col">Sent</th>
              </tr>
            </thead>
            <tbody>
              {quotations.data.map((row) => (
                <tr key={row.id}>
                  <td className="font-mono text-xs">
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={`/backoffice/leads/${row.rfqId}`}>
                      {row.number ?? `Draft (revision ${row.revision})`}
                    </Link>
                    {row.versions > 1 && <div className="font-sans text-muted">{row.versions} versions</div>}
                  </td>
                  <td>
                    <div className="font-semibold">{row.rfqTitle || 'Untitled'}</div>
                    <div className="font-mono text-xs text-muted">{row.leadNumber ?? '—'}</div>
                  </td>
                  <td>{row.companyName}</td>
                  <td>
                    <StatusChip label={row.statusName} tone={row.expired ? 'danger' : (QUOTATION_STATES[row.status] ?? 'neutral')} />
                  </td>
                  <td className="whitespace-nowrap">{formatInr(row.total)}</td>
                  <td>{row.marginPercent}%</td>
                  <td className="whitespace-nowrap">{formatDate(row.validUntil)}</td>
                  <td className="whitespace-nowrap text-xs">{row.sentAt ? formatDateTime(row.sentAt) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}
