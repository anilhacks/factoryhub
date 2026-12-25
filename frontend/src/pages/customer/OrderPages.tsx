import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { orderStatusTone } from '../../lib/orders'
import { formatInr } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { downloadFile } from '../../lib/upload'
import { ClientOrderJourney } from '../shared/OrderJourney'
import { PoForm } from '../shared/PoForm'
import { CustomerDispatchCard, CustomerPaymentCard } from './FulfilmentCards'
import { CustomerQualityCard } from './QualityCard'

/** The company's orders (FR-CO-15). Prices and terms are factoryHub's; nothing about who makes the parts. */
export function CustomerOrdersPage() {
  const orders = useQuery({ queryKey: ['my-orders'], queryFn: async () => unwrap(await api.GET('/api/v1/my-orders')) })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Orders &amp; tracking</h1>
        <p className="page-sub">Your purchase orders against accepted quotations. Place an order from the accepted quotation on the RFQ.</p>
      </div>
      <div className="table-wrap">
        {orders.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {orders.isError && (
          <div className="p-5">
            <FormError message={errorMessage(orders.error)} />
          </div>
        )}
        {orders.data && orders.data.length === 0 && <p className="p-5 text-sm text-muted">No orders yet.</p>}
        {orders.data && orders.data.length > 0 && (
          <table className="data-table min-w-[760px]">
            <thead>
              <tr>
                <th scope="col">Order</th>
                <th scope="col">RFQ</th>
                <th scope="col">Your PO</th>
                <th scope="col">Status</th>
                <th scope="col">Total (incl. GST)</th>
                <th scope="col">Placed</th>
              </tr>
            </thead>
            <tbody>
              {orders.data.map((row) => (
                <tr key={row.id}>
                  <td className="font-mono text-xs">
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={row.id}>
                      {row.orderNumber ?? 'Being checked'}
                    </Link>
                  </td>
                  <td>
                    <div className="font-semibold">{row.rfqTitle || 'Untitled'}</div>
                    <div className="font-mono text-xs text-muted">{row.leadNumber ?? ''}</div>
                  </td>
                  <td>{row.poNumber}</td>
                  <td>
                    <StatusChip label={row.statusName} tone={orderStatusTone(row.status)} />
                  </td>
                  <td className="whitespace-nowrap">{formatInr(row.total)}</td>
                  <td className="whitespace-nowrap text-xs">{formatDate(row.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

export function CustomerOrderPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const [editing, setEditing] = useState(false)
  const order = useQuery({
    queryKey: ['my-order', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{id}', { params: { path: { id } } })),
  })
  if (order.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (order.isError) return <FormError message={errorMessage(order.error)} />
  const data = order.data

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-col gap-1">
        <Link to=".." relative="path" className="text-sm text-muted hover:underline">
          ← Orders
        </Link>
        <div className="flex flex-wrap items-start gap-x-8 gap-y-4">
          <div className="flex flex-col items-start gap-2">
            <h1 className="page-title">{data.orderNumber ?? `PO ${data.poNumber}`}</h1>
            <StatusChip label={data.statusName} tone={orderStatusTone(data.status)} />
          </div>
          <ClientOrderJourney order={data} />
        </div>
        <p className="page-sub mt-1">
          <Link className="underline-offset-2 hover:underline" to={`/customer/rfqs/${data.rfqId}`}>
            {data.rfqTitle || 'RFQ'}
          </Link>{' '}
          · quotation {data.quotationNumber} · placed {formatDate(data.createdAt)}
          {data.confirmedAt ? ` · confirmed ${formatDateTime(data.confirmedAt)}` : ''}
        </p>
      </div>
      <Notice message={notice} />

      {data.returnedNote && data.mayResubmit && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Your PO needs a correction</h2>
          <p className="text-sm">{data.returnedNote}</p>
          {!editing && (
            <div>
              <Button className="h-9 min-h-9" onClick={() => setEditing(true)}>
                Send a corrected PO
              </Button>
            </div>
          )}
          {editing && (
            <PoForm
              withFile
              quotationTotal={data.total}
              initial={{ poNumber: data.poNumber, poDate: data.poDate, poValue: data.poValue, poFileId: data.poFileId, note: data.poNote }}
              submitLabel="Send corrected PO"
              hint="Attach the corrected PO, or keep the one already sent."
              onCancel={() => setEditing(false)}
              onSubmit={async (input) => {
                const updated = unwrap(await api.PUT('/api/v1/my-orders/{id}/po', { params: { path: { id } }, body: input }))
                queryClient.setQueryData(['my-order', id], updated)
                void queryClient.invalidateQueries({ queryKey: ['my-orders'] })
                setEditing(false)
                setNotice('Thank you. We will check the corrected PO.')
              }}
            />
          )}
        </div>
      )}

      {['VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED'].includes(data.status) && (
        <div id="journey-production" className="scroll-mt-4">
          <TrackingCard orderId={data.id} />
        </div>
      )}
      {['CONFIRMED', 'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED'].includes(data.status) && (
        <div id="journey-quality" className="scroll-mt-4">
          <CustomerQualityCard orderId={data.id} />
        </div>
      )}
      {['CONFIRMED', 'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED'].includes(data.status) && (
        <div id="journey-payments" className="scroll-mt-4">
          <CustomerPaymentCard orderId={data.id} />
        </div>
      )}
      {['VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED'].includes(data.status) && (
        <div id="journey-dispatch" className="scroll-mt-4">
          <CustomerDispatchCard orderId={data.id} />
        </div>
      )}

      <div id="journey-po" className="grid scroll-mt-4 gap-6 lg:grid-cols-2">
        <div className="card flex flex-col gap-2 text-sm">
          <h2 className="section-title">Your PO</h2>
          <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
            <dt className="text-muted">PO number</dt>
            <dd>{data.poNumber}</dd>
            <dt className="text-muted">PO date</dt>
            <dd>{formatDate(data.poDate)}</dd>
            <dt className="text-muted">PO value</dt>
            <dd>{formatInr(data.poValue)}</dd>
            <dt className="text-muted">PO document</dt>
            <dd>
              {data.poFileId ? (
                <button type="button" className="link-button" onClick={() => void downloadFile(data.poFileId as string)}>
                  Download
                </button>
              ) : (
                '—'
              )}
            </dd>
          </dl>
        </div>
        <div className="card flex flex-col gap-2 text-sm">
          <h2 className="section-title">Totals</h2>
          <dl className="grid grid-cols-[auto_auto] justify-start gap-x-8 gap-y-1">
            <dt className="text-muted">Parts</dt>
            <dd className="text-right">{formatInr(data.partsTotal)}</dd>
            <dt className="text-muted">Packing &amp; logistics</dt>
            <dd className="text-right">{formatInr(data.logisticsCharge)}</dd>
            <dt className="text-muted">GST</dt>
            <dd className="text-right">{formatInr(data.gstAmount)}</dd>
            <dt className="font-semibold">Total</dt>
            <dd className="text-right font-semibold">{formatInr(data.total)}</dd>
          </dl>
          <p className="text-xs text-muted">Payment: {data.paymentTerms ?? '—'}</p>
          <p className="text-xs text-muted">Delivery: {data.deliveryTerms ?? '—'}</p>
        </div>
      </div>

      <div className="card flex flex-col gap-3">
        <h2 className="section-title">Lines</h2>
        <div className="overflow-x-auto">
          <table className="data-table min-w-[720px]">
            <thead>
              <tr>
                <th>Part</th>
                <th>Qty</th>
                <th>Price / unit</th>
                <th>Amount</th>
                <th>GST</th>
                <th>Lead time</th>
              </tr>
            </thead>
            <tbody>
              {data.lines.map((line) => (
                <tr key={`${line.partLabel}-${line.partRevision}`}>
                  <td>
                    <span className="font-semibold">{line.partLabel}</span> <span className="text-xs text-muted">rev {line.partRevision}</span>
                    <span className="block text-xs">{line.description}</span>
                  </td>
                  <td>{line.quantity}</td>
                  <td className="whitespace-nowrap">{formatInr(line.unitPrice)}</td>
                  <td className="whitespace-nowrap">{formatInr(line.amount)}</td>
                  <td>{line.gstPercent}%</td>
                  <td>{line.leadTimeDays} days</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  )
}

/** On an RFQ whose quotation the customer accepted: the order link, or the form to place one with the PO (ST-19.1). */
export function PlaceOrderSection({ rfqId, quotationTotal }: { rfqId: string; quotationTotal: number }) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const orders = useQuery({ queryKey: ['my-orders'], queryFn: async () => unwrap(await api.GET('/api/v1/my-orders')) })
  const place = useMutation({
    mutationFn: async (input: Schemas['PoInput']) =>
      unwrap(await api.POST('/api/v1/rfqs/{rfqId}/orders', { params: { path: { rfqId } }, body: input })),
    onSuccess: (data) => {
      void queryClient.invalidateQueries({ queryKey: ['my-orders'] })
      void navigate(`/customer/orders/${data.id}`)
    },
  })
  if (!orders.data) return null
  const live = orders.data.find((order) => order.rfqId === rfqId && order.status !== 'CANCELLED')
  if (live) {
    return (
      <p className="text-sm">
        Order placed:{' '}
        <Link className="font-semibold underline-offset-2 hover:underline" to={`/customer/orders/${live.id}`}>
          {live.orderNumber ?? `PO ${live.poNumber}`}
        </Link>{' '}
        ({live.statusName})
      </p>
    )
  }
  return (
    <div className="flex flex-col gap-3">
      {!open && (
        <div>
          <Button variant="primary" className="h-9 min-h-9" onClick={() => setOpen(true)}>
            Place order
          </Button>
        </div>
      )}
      {open && (
        <PoForm
          withFile
          quotationTotal={quotationTotal}
          submitLabel="Place order"
          hint="Your PO must be against this quotation. We check it and confirm the order."
          onCancel={() => setOpen(false)}
          onSubmit={(input) => place.mutateAsync(input)}
        />
      )}
    </div>
  )
}

/** The order's production stages (ST-21.2): names and dates only. */
function TrackingCard({ orderId }: { orderId: string }) {
  const tracking = useQuery({
    queryKey: ['my-order-tracking', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/tracking', { params: { path: { orderId } } })),
  })
  if (!tracking.data) return null
  const data = tracking.data
  return (
    <div className="card flex flex-col gap-4">
      <div>
        <h2 className="section-title">Production</h2>
        <p className="mt-1 text-sm text-muted">
          {data.started ? (data.currentStageName ? `Now: ${data.currentStageName}` : 'Production has started.') : 'Production is scheduled and starts soon.'}
        </p>
      </div>
      <ol className="grid gap-3 sm:grid-cols-5">
        {data.stages.map((stage, index) => (
          <li key={stage.name} className={`flex flex-col gap-1 rounded-lg border p-3 text-sm ${stage.current ? 'border-ink bg-page' : 'border-line'}`}>
            <span
              className={`flex size-7 items-center justify-center rounded-full text-xs font-semibold ${
                stage.doneOn ? 'bg-ink text-white' : 'border border-line-strong text-muted'
              }`}
              aria-hidden
            >
              {stage.doneOn ? '✓' : index + 1}
            </span>
            <span className="font-semibold">{stage.name}</span>
            <span className="text-xs text-muted">{stage.doneOn ? formatDate(stage.doneOn) : stage.current ? 'In progress' : 'Pending'}</span>
          </li>
        ))}
      </ol>
    </div>
  )
}
