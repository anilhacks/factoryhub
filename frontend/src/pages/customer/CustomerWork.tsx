import { useQueries, useQuery } from '@tanstack/react-query'
import { ListCard, ListRow, StatTile } from '../../components/ui/Dashboard'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, unwrap } from '../../lib/api/client'
import { orderStatusTone } from '../../lib/orders'
import { formatInr, rfqStatusTone } from '../../lib/rfqs'
import { formatDate } from '../../lib/statuses'

const CLOSED_RFQ = ['WON', 'LOST', 'NOT_QUOTED', 'ARCHIVED']
const QUOTED_RFQ = ['QUOTED', 'FOLLOW_UP']
const CLOSED_ORDER = ['CANCELLED']

/**
 * The customer's RFQs, quotations waiting for a decision and orders by stage (ST-26.1), built from the portal's own
 * lists so it shows exactly what the customer may see: prices and stages, never who makes the parts.
 */
export function CustomerWork() {
  const rfqs = useQuery({ queryKey: ['rfqs', 'mine'], queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/mine')), retry: false })
  const orders = useQuery({ queryKey: ['my-orders'], queryFn: async () => unwrap(await api.GET('/api/v1/my-orders')), retry: false })
  const quoted = (rfqs.data ?? []).filter((rfq) => QUOTED_RFQ.includes(rfq.status)).slice(0, 5)
  const quotes = useQueries({
    queries: quoted.map((rfq) => ({
      queryKey: ['client-quotations', rfq.id],
      queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/client-quotations', { params: { path: { id: rfq.id } } })),
    })),
  })
  const live = (orders.data ?? []).filter((order) => !CLOSED_ORDER.includes(order.status))
  const inProduction = live.filter((order) => order.status === 'IN_PRODUCTION').slice(0, 5)
  const tracking = useQueries({
    queries: inProduction.map((order) => ({
      queryKey: ['my-order-tracking', order.id],
      queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/tracking', { params: { path: { orderId: order.id } } })),
    })),
  })
  if (!rfqs.data && !orders.data) return null

  const openRfqs = (rfqs.data ?? []).filter((rfq) => !CLOSED_RFQ.includes(rfq.status))
  const waiting = quoted
    .map((rfq, index) => ({ rfq, quote: quotes[index]?.data?.quotes[0] }))
    .filter((entry) => entry.quote?.mayDecide)

  return (
    <>
      <div className="grid gap-4 sm:grid-cols-3">
        <StatTile label="Open RFQs" value={openRfqs.length} to="/customer/rfqs" />
        <StatTile label="Quotations to decide" value={waiting.length} to="/customer/rfqs" alert />
        <StatTile label="Orders in progress" value={live.length} to="/customer/orders" />
      </div>
      <div className="grid gap-6 lg:grid-cols-2">
        <ListCard
          title="Quotations waiting for you"
          empty="Nothing to decide right now."
          count={waiting.length}
          more={{ to: '/customer/rfqs', label: 'All RFQs' }}
        >
          {waiting.map(({ rfq, quote }) => (
            <ListRow
              key={rfq.id}
              to={`/customer/rfqs/${rfq.id}`}
              title={rfq.title || 'Untitled RFQ'}
              sub={`${quote?.number ?? ''} · ${formatInr(quote?.total)} · ${quote?.expired ? 'expired' : `valid until ${formatDate(quote?.validUntil)}`}`}
              right={<StatusChip label={quote?.expired ? 'Expired' : 'Awaiting decision'} tone={quote?.expired ? 'danger' : 'warning'} />}
            />
          ))}
        </ListCard>
        <ListCard title="Orders" empty="No orders yet." count={live.length} more={{ to: '/customer/orders', label: 'All orders' }}>
          {live.slice(0, 6).map((order) => {
            const stage = tracking[inProduction.findIndex((candidate) => candidate.id === order.id)]?.data?.currentStageName
            return (
              <ListRow
                key={order.id}
                to={`/customer/orders/${order.id}`}
                title={order.orderNumber ?? `PO ${order.poNumber}`}
                sub={`${order.rfqTitle || 'RFQ'} · ${formatInr(order.total)}${stage ? ` · now: ${stage}` : ''}`}
                right={<StatusChip label={order.statusName} tone={orderStatusTone(order.status)} />}
              />
            )
          })}
        </ListCard>
      </div>
      <ListCard title="Open RFQs" empty="No open RFQs." count={openRfqs.length} more={{ to: '/customer/rfqs', label: 'All RFQs' }}>
        {openRfqs.slice(0, 6).map((rfq) => (
          <ListRow
            key={rfq.id}
            to={`/customer/rfqs/${rfq.id}`}
            title={rfq.title || 'Untitled RFQ'}
            sub={`${rfq.leadNumber ?? 'Draft'} · ${rfq.partCount} part${rfq.partCount === 1 ? '' : 's'}`}
            right={<StatusChip label={rfq.statusName} tone={rfqStatusTone(rfq.status)} />}
          />
        ))}
      </ListCard>
    </>
  )
}
