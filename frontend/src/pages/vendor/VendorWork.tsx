import { useQuery } from '@tanstack/react-query'
import { ListCard, ListRow, StatTile } from '../../components/ui/Dashboard'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, unwrap } from '../../lib/api/client'
import { vendorPoTone } from '../../lib/orders'
import { formatDate, formatDateTime } from '../../lib/statuses'

/**
 * RFQs to quote, POs to answer and production stages due (ST-26.2), from the vendor's own lists: Ref No. and PO
 * Number only, never the client. Shown once the vendor may take work; payments arrive with EP-23.
 */
export function VendorWork() {
  const rfqs = useQuery({ queryKey: ['vendor-rfqs'], queryFn: async () => unwrap(await api.GET('/api/v1/vendor-rfqs')), retry: false })
  const pos = useQuery({ queryKey: ['vendor-pos'], queryFn: async () => unwrap(await api.GET('/api/v1/vendor-pos')), retry: false })
  const due = useQuery({
    queryKey: ['vendor-production-due'],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-production/due', { params: { query: { days: 7 } } })),
    retry: false,
  })
  if (!rfqs.data && !pos.data) return null

  const toQuote = (rfqs.data ?? []).filter((rfq) => rfq.editable).sort((a, b) => a.dueAt.localeCompare(b.dueAt))
  const toAnswer = (pos.data ?? []).filter((po) => po.status === 'ISSUED')
  const stages = due.data ?? []
  const late = stages.filter((stage) => stage.late)

  return (
    <>
      <div className="grid gap-4 sm:grid-cols-3">
        <StatTile label="RFQs to quote" value={toQuote.length} to="/vendor/rfqs" />
        <StatTile label="POs to acknowledge" value={toAnswer.length} to="/vendor/purchase-orders" alert />
        <StatTile label="Late production stages" value={late.length} to="/vendor/purchase-orders" alert hint={`${stages.length} due in the next 7 days or late`} />
      </div>
      <div className="grid gap-6 lg:grid-cols-2">
        <ListCard title="RFQs to quote" empty="No RFQs waiting for your quote." count={toQuote.length} more={{ to: '/vendor/rfqs', label: 'All RFQs' }}>
          {toQuote.slice(0, 6).map((rfq) => (
            <ListRow
              key={rfq.refNo}
              to={`/vendor/rfqs/${rfq.refNo}`}
              title={rfq.refNo}
              sub={`${rfq.partCount} part${rfq.partCount === 1 ? '' : 's'} · due ${formatDateTime(rfq.dueAt)}`}
              right={<StatusChip label={rfq.quotedAt ? 'Quoted, editable' : 'To quote'} tone={rfq.quotedAt ? 'info' : 'warning'} />}
            />
          ))}
        </ListCard>
        <ListCard
          title="Production stages due"
          empty="No stages due in the next 7 days."
          count={stages.length}
          more={{ to: '/vendor/purchase-orders', label: 'All POs' }}
        >
          {stages.slice(0, 6).map((stage) => (
            <ListRow
              key={stage.poNumber}
              to={`/vendor/purchase-orders/${stage.poNumber}`}
              title={`${stage.poNumber} · ${stage.stageName}`}
              sub={`Ref No. ${stage.refNo} · planned ${formatDate(stage.plannedDate)}`}
              right={<StatusChip label={stage.late ? 'Late' : 'Due soon'} tone={stage.late ? 'danger' : 'info'} />}
            />
          ))}
        </ListCard>
      </div>
      {toAnswer.length > 0 && (
        <ListCard title="Purchase orders to acknowledge" empty="" count={toAnswer.length}>
          {toAnswer.map((po) => (
            <ListRow
              key={po.poNumber}
              to={`/vendor/purchase-orders/${po.poNumber}`}
              title={po.poNumber}
              sub={`Ref No. ${po.refNo} · issued ${formatDateTime(po.issuedAt)} · due ${formatDate(po.dueDate)}`}
              right={<StatusChip label={po.statusName} tone={vendorPoTone(po.status)} />}
            />
          ))}
        </ListCard>
      )}
    </>
  )
}
