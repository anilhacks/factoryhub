import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { SearchBox } from '../../components/ui/SearchBox'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { useListFilters } from '../../lib/listFilters'
import { ORDER_STATUSES, orderStatusTone, vendorPoTone } from '../../lib/orders'
import { formatInr } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { downloadFile } from '../../lib/upload'
import { MissingList } from '../shared/MissingList'
import { PoForm } from '../shared/PoForm'
import { StageList, UpdateLog } from '../shared/ProductionParts'
import { DispatchSection, PaymentsSection } from './FulfilmentSections'
import { QualitySection } from './QualityPages'
import { StaffOrderJourney } from '../shared/OrderJourney'
import { ReasonAction } from './ReviewParts'

type Detail = Schemas['OrderDetail']

/** Order statuses from confirmation on, when quality and payments apply. */
const FULFILMENT_STATUSES = ['CONFIRMED', 'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED']
type Draft = Schemas['VendorPoDraft']
type VendorPo = Schemas['VendorPoView']

/** Orders for the back office (EP-19, ST-20.1, ST-20.2), newest change first. */
export function OrdersPage() {
  const { status, q, setStatus, setQ } = useListFilters()
  const orders = useQuery({
    queryKey: ['orders', status, q],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders', { params: { query: { ...(status ? { status } : {}), ...(q ? { q } : {}) } } })),
    placeholderData: keepPreviousData,
  })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Orders</h1>
        <p className="page-sub">Client POs against accepted quotations. Sales confirms them; Operations accepts them and issues the vendor POs.</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox className="min-w-64 flex-1" label="Search" value={q} onSearch={setQ} placeholder="Order No., PO number, Lead No., title or client" />
        <label className="text-[13px] font-semibold text-label">
          Status
          <select className={`${inputClass} w-64`} value={status} onChange={(event) => setStatus(event.target.value)}>
            {ORDER_STATUSES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="table-wrap">
        {orders.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {orders.isError && (
          <div className="p-5">
            <FormError message={errorMessage(orders.error)} />
          </div>
        )}
        {orders.data && orders.data.length === 0 && <p className="p-5 text-sm text-muted">{q ? `Nothing matches “${q}”.` : 'No orders here yet.'}</p>}
        {orders.data && orders.data.length > 0 && (
          <table className="data-table min-w-[980px]">
            <thead>
              <tr>
                <th scope="col">Order No.</th>
                <th scope="col">Enquiry</th>
                <th scope="col">Client</th>
                <th scope="col">Client PO</th>
                <th scope="col">Status</th>
                <th scope="col">Total (incl. GST)</th>
                <th scope="col">Updated</th>
              </tr>
            </thead>
            <tbody>
              {orders.data.map((row) => (
                <tr key={row.id}>
                  <td className="font-mono text-xs">
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={row.id}>
                      {row.orderNumber ?? 'Not confirmed'}
                    </Link>
                  </td>
                  <td>
                    <div className="font-semibold">{row.rfqTitle || 'Untitled'}</div>
                    <div className="font-mono text-xs text-muted">{row.leadNumber ?? '—'}</div>
                  </td>
                  <td>{row.companyName}</td>
                  <td>
                    {row.poNumber}
                    {row.poFlagged && <span className="block text-xs text-[#8E1F1F]">Value differs from quotation</span>}
                  </td>
                  <td>
                    <StatusChip label={row.statusName} tone={orderStatusTone(row.status)} />
                  </td>
                  <td className="whitespace-nowrap">{formatInr(row.total)}</td>
                  <td className="whitespace-nowrap text-xs">{formatDateTime(row.updatedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/** One order: the PO check, the locked lines with vendor cost, Operations' handover and the vendor POs. */
export function OrderPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['order', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{id}', { params: { path: { id } } })),
  })
  const update = (data: Detail, message: string) => {
    queryClient.setQueryData(['order', id], data)
    void queryClient.invalidateQueries({ queryKey: ['orders'] })
    setNotice(message)
  }
  const path = { params: { path: { id } } }
  const confirm = useMutation({
    mutationFn: async (note: string) => unwrap(await api.POST('/api/v1/orders/{id}/confirm', { ...path, body: { note: note || undefined } })),
    onSuccess: (data) => update(data, `Order ${data.orderNumber ?? ''} confirmed. The client, Operations, Management and Finance have been told.`),
  })
  const giveBack = useMutation({
    mutationFn: async (reason: string) => unwrap(await api.POST('/api/v1/orders/{id}/return', { ...path, body: { reason } })),
    onSuccess: (data) => update(data, 'PO returned to the client.'),
  })
  const accept = useMutation({
    mutationFn: async (note: string) => unwrap(await api.POST('/api/v1/orders/{id}/accept', { ...path, body: { note: note || undefined } })),
    onSuccess: (data) => update(data, 'Order accepted. Issue the vendor POs below.'),
  })
  const cancel = useMutation({
    mutationFn: async (reason: string) => unwrap(await api.POST('/api/v1/orders/{id}/cancel', { ...path, body: { reason } })),
    onSuccess: (data) => update(data, 'Order cancelled. The client has been told.'),
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const order = detail.data
  const can = (action: string) => order.actions.includes(action)
  const actionError = confirm.error ?? giveBack.error ?? accept.error ?? cancel.error

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-col gap-1">
        <Link to=".." relative="path" className="text-sm text-muted hover:underline">
          ← Orders
        </Link>
        <div className="flex flex-wrap items-start gap-x-8 gap-y-4">
          <div className="flex flex-col items-start gap-2">
            <h1 className="page-title">{order.orderNumber ?? `PO ${order.poNumber}`}</h1>
            <StatusChip label={order.statusName} tone={orderStatusTone(order.status)} />
          </div>
          <StaffOrderJourney order={order} />
        </div>
        <p className="page-sub mt-1">
          {order.companyName} ·{' '}
          <Link className="underline-offset-2 hover:underline" to={`/backoffice/leads/${order.rfqId}`}>
            {order.leadNumber ?? 'RFQ'} “{order.rfqTitle}”
          </Link>{' '}
          · quotation {order.quotationNumber} · received {formatDate(order.createdAt)}
        </p>
      </div>
      <Notice message={notice} />

      <div id="journey-po" className="grid scroll-mt-4 gap-6 lg:grid-cols-2">
        <div className="card flex flex-col gap-3 text-sm">
          <h2 className="section-title">Client PO</h2>
          <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
            <dt className="text-muted">PO number</dt>
            <dd>
              {order.poNumber} <span className="text-xs text-muted">({order.poSource === 'SALES' ? 'recorded by Sales' : 'placed on the portal'})</span>
            </dd>
            <dt className="text-muted">PO date</dt>
            <dd>{formatDate(order.poDate)}</dd>
            <dt className="text-muted">PO value</dt>
            <dd>
              {formatInr(order.poValue)}{' '}
              <span className={order.poFlagged ? 'text-[#8E1F1F]' : 'text-muted'}>
                ({order.poDifferencePercent}% from the order total{order.poFlagged ? `, more than ${order.tolerancePercent}%` : ''})
              </span>
            </dd>
            <dt className="text-muted">PO document</dt>
            <dd>
              {order.poFileId ? (
                <button type="button" className="link-button" onClick={() => void downloadFile(order.poFileId as string)}>
                  Download
                </button>
              ) : (
                '—'
              )}
            </dd>
            {order.poNote && (
              <>
                <dt className="text-muted">Client&apos;s note</dt>
                <dd>{order.poNote}</dd>
              </>
            )}
            {order.returnedNote && (
              <>
                <dt className="text-muted">Returned</dt>
                <dd>{order.returnedNote}</dd>
              </>
            )}
            {order.confirmedAt && (
              <>
                <dt className="text-muted">Confirmed</dt>
                <dd>
                  {formatDateTime(order.confirmedAt)} {order.confirmedByName ? `by ${order.confirmedByName}` : ''}
                  {order.confirmNote && <span className="block text-xs text-muted">{order.confirmNote}</span>}
                </dd>
              </>
            )}
            {order.acceptedAt && (
              <>
                <dt className="text-muted">Accepted by Operations</dt>
                <dd>
                  {formatDateTime(order.acceptedAt)} {order.acceptedByName ? `by ${order.acceptedByName}` : ''}
                  {order.handoverNotes && <span className="block whitespace-pre-line text-xs text-muted">{order.handoverNotes}</span>}
                </dd>
              </>
            )}
            {order.cancelledReason && (
              <>
                <dt className="text-muted">Cancelled</dt>
                <dd>{order.cancelledReason}</dd>
              </>
            )}
          </dl>
        </div>
        <div className="card flex flex-col gap-2 text-sm">
          <h2 className="section-title">Totals (locked)</h2>
          <dl className="grid grid-cols-[auto_auto] justify-start gap-x-8 gap-y-1">
            <dt className="text-muted">Parts</dt>
            <dd className="text-right">{formatInr(order.partsTotal)}</dd>
            <dt className="text-muted">Packing &amp; logistics</dt>
            <dd className="text-right">{formatInr(order.logisticsCharge)}</dd>
            <dt className="text-muted">GST</dt>
            <dd className="text-right">{formatInr(order.gstAmount)}</dd>
            <dt className="font-semibold">Total</dt>
            <dd className="text-right font-semibold">{formatInr(order.total)}</dd>
            <dt className="text-muted">Vendor cost (excl. GST)</dt>
            <dd className="text-right text-muted">{formatInr(order.vendorCostTotal)}</dd>
          </dl>
          <p className="text-xs text-muted">Payment: {order.paymentTerms ?? '—'}</p>
          <p className="text-xs text-muted">Delivery: {order.deliveryTerms ?? '—'}</p>
        </div>
      </div>

      {(can('confirm') || can('return-po') || can('accept') || can('cancel')) && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Next step</h2>
          {order.poFlagged && can('confirm') && (
            <p className="text-sm text-[#8E1F1F]">The PO value differs from the quotation by {order.poDifferencePercent}%. Say why when you confirm, or return the PO.</p>
          )}
          <FormError message={actionError ? errorMessage(actionError) : null} />
          <div className="flex flex-wrap gap-2">
            {can('confirm') && (
              <ReasonAction
                label="Confirm order"
                prompt={order.poFlagged ? 'Why is the order confirmed with this PO value?' : 'Note (optional)'}
                confirmLabel="Confirm order"
                variant="primary"
                required={order.poFlagged}
                pending={confirm.isPending}
                onConfirm={(note) => confirm.mutate(note)}
              />
            )}
            {can('return-po') && (
              <ReasonAction
                label="Return PO to the client"
                prompt="What must the client correct? They will see this."
                confirmLabel="Return PO"
                pending={giveBack.isPending}
                onConfirm={(reason) => giveBack.mutate(reason)}
              />
            )}
            {can('accept') && (
              <ReasonAction
                label="Accept order"
                prompt="Handover notes from Sales (optional)"
                confirmLabel="Accept order"
                variant="primary"
                required={false}
                pending={accept.isPending}
                onConfirm={(note) => accept.mutate(note)}
              />
            )}
            {can('cancel') && (
              <ReasonAction
                label="Cancel order"
                prompt="Why is the order cancelled? The client will see this."
                confirmLabel="Cancel order"
                pending={cancel.isPending}
                onConfirm={(reason) => cancel.mutate(reason)}
              />
            )}
          </div>
        </div>
      )}

      <div className="card flex flex-col gap-3">
        <h2 className="section-title">Lines</h2>
        <div className="overflow-x-auto">
          <table className="data-table min-w-[1000px]">
            <thead>
              <tr>
                <th>Part</th>
                <th>Qty</th>
                <th>Price / unit</th>
                <th>Amount</th>
                <th>GST</th>
                <th>Lead time</th>
                <th>Vendor</th>
                <th>Vendor cost / unit</th>
                <th>Vendor PO</th>
              </tr>
            </thead>
            <tbody>
              {order.lines.map((line) => (
                <tr key={line.id}>
                  <td>
                    <span className="font-semibold">{line.partLabel}</span> <span className="text-xs text-muted">rev {line.partRevision}</span>
                    <span className="block text-xs">{line.description}</span>
                  </td>
                  <td>{line.quantity}</td>
                  <td className="whitespace-nowrap">{formatInr(line.unitPrice)}</td>
                  <td className="whitespace-nowrap">{formatInr(line.amount)}</td>
                  <td>{line.gstPercent}%</td>
                  <td>{line.leadTimeDays} days</td>
                  <td>
                    {line.vendorName}
                    <span className="block text-xs text-muted">{line.vendorNumber ?? ''}</span>
                  </td>
                  <td className="whitespace-nowrap">
                    {formatInr(line.vendorUnitCost)}
                    <span className="block text-xs text-muted">{line.vendorLeadTimeDays} days</span>
                  </td>
                  <td className="whitespace-nowrap font-mono text-xs">{line.vendorPoNumber ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {['VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED'].includes(order.status) && (
        <div id="journey-production" className="scroll-mt-4">
          <ProductionSection orderId={order.id} />
        </div>
      )}

      {FULFILMENT_STATUSES.includes(order.status) && (
        <div id="journey-quality" className="scroll-mt-4">
          <QualitySection orderId={order.id} />
        </div>
      )}

      {FULFILMENT_STATUSES.includes(order.status) && (
        <div id="journey-payments" className="scroll-mt-4">
          <PaymentsSection orderId={order.id} />
        </div>
      )}

      {['VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED', 'DELIVERED'].includes(order.status) && (
        <div id="journey-dispatch" className="scroll-mt-4">
          <DispatchSection orderId={order.id} onChange={() => void queryClient.invalidateQueries({ queryKey: ['order', order.id] })} />
        </div>
      )}

      {(order.drafts.length > 0 || order.vendorPos.length > 0) && (
        <div id="journey-vendor-pos" className="card flex scroll-mt-4 flex-col gap-4">
          <div>
            <h2 className="section-title">Vendor POs</h2>
            <p className="mt-1 text-xs text-muted">
              One PO per chosen vendor, at its quoted price, with its own payment terms and only the anonymised drawings of the ordered revisions.
              Vendors see the PO Number and Ref No., never the client.
            </p>
          </div>
          {order.drafts.map((draft) => (
            <IssueForm key={draft.vendorId} orderId={order.id} draft={draft} onDone={(data, message) => update(data, message)} />
          ))}
          {order.vendorPos.map((po) => (
            <VendorPoCard key={po.id} orderId={order.id} po={po} onDone={(data, message) => update(data, message)} />
          ))}
        </div>
      )}
    </section>
  )
}

function IssueForm({ orderId, draft, onDone }: { orderId: string; draft: Draft; onDone: (data: Detail, message: string) => void }) {
  const [dueDate, setDueDate] = useState(draft.suggestedDueDate)
  const [instructions, setInstructions] = useState('')
  const issue = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/orders/{id}/vendor-pos', {
          params: { path: { id: orderId } },
          body: { vendorId: draft.vendorId, dueDate, instructions: instructions.trim() || undefined },
        }),
      ),
    onSuccess: (data) => onDone(data, `PO issued to ${draft.vendorName}.`),
  })
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4">
      <p className="text-sm">
        <span className="font-semibold">{draft.vendorName}</span> {draft.vendorNumber ? `(${draft.vendorNumber})` : ''} ·{' '}
        {draft.partLabels.join(', ')} · {formatInr(draft.total)} excl. GST · payment{' '}
        {draft.paymentTermsDays != null ? `${draft.paymentTermsDays} days` : 'terms not recorded'}
        {draft.paymentTermsNote ? ` (${draft.paymentTermsNote})` : ''}
      </p>
      {draft.blockers.length > 0 && <MissingList title="Before this PO can be issued" items={draft.blockers} />}
      <div className="grid gap-3 md:grid-cols-[200px_1fr]">
        <label className="block text-[13px] font-semibold text-label">
          Due date
          <input type="date" className={inputClass} value={dueDate} onChange={(event) => setDueDate(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Instructions to the vendor (optional; no client details)
          <input className={inputClass} value={instructions} onChange={(event) => setInstructions(event.target.value)} />
        </label>
      </div>
      <FormError message={issue.error ? errorMessage(issue.error) : null} />
      <div>
        <Button variant="dark" className="h-9 min-h-9" disabled={issue.isPending || draft.blockers.length > 0} onClick={() => issue.mutate()}>
          Issue PO
        </Button>
      </div>
    </div>
  )
}

function VendorPoCard({ orderId, po, onDone }: { orderId: string; po: VendorPo; onDone: (data: Detail, message: string) => void }) {
  const answer = useMutation({
    mutationFn: async (text: string) =>
      unwrap(await api.POST('/api/v1/orders/{id}/vendor-pos/{vendorPoId}/answer', { params: { path: { id: orderId, vendorPoId: po.id } }, body: { text } })),
    onSuccess: (data) => onDone(data, `Answer sent to ${po.vendorName}.`),
  })
  return (
    <div className="flex flex-col gap-2 rounded-lg border border-line p-4 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p>
          <span className="font-mono font-semibold">{po.poNumber}</span> · {po.vendorName} {po.vendorNumber ? `(${po.vendorNumber})` : ''} · Ref No.{' '}
          {po.refNo} (release {po.releaseNo})
        </p>
        <StatusChip label={po.statusName} tone={vendorPoTone(po.status)} />
      </div>
      <p className="text-xs text-muted">
        Issued {formatDateTime(po.issuedAt)} {po.issuedByName ? `by ${po.issuedByName}` : ''} · due {formatDate(po.dueDate)} · {formatInr(po.total)} excl. GST · payment{' '}
        {po.paymentTermsDays != null ? `${po.paymentTermsDays} days` : '—'} · {po.files.length} drawing{po.files.length === 1 ? '' : 's'}
        {po.acknowledgedAt ? ` · acknowledged ${formatDateTime(po.acknowledgedAt)}` : ''}
      </p>
      <p className="text-xs">{po.lines.map((line) => `${line.partLabel} × ${line.quantity} at ${formatInr(line.unitPrice)}`).join(' · ')}</p>
      {po.instructions && <p className="text-xs">Instructions: {po.instructions}</p>}
      {po.queryText && (
        <p className="text-xs">
          <span className="font-semibold">Vendor&apos;s query:</span> {po.queryText}
          {po.answerText && (
            <>
              {' '}
              <span className="font-semibold">Answer:</span> {po.answerText}
            </>
          )}
        </p>
      )}
      {po.mayAnswer && (
        <ReasonAction
          label="Answer the query"
          prompt="Your answer to the vendor (no client details)"
          confirmLabel="Send answer"
          pending={answer.isPending}
          error={answer.error ? errorMessage(answer.error) : null}
          onConfirm={(text) => answer.mutate(text)}
        />
      )}
    </div>
  )
}

/**
 * On a lead whose quotation is out: the order placed against it, or Sales recording a client PO that came by email
 * once the client accepted the quotation (ST-19.1). Hidden from staff without order:view.
 */
export function LeadOrderCard({ rfqId }: { rfqId: string }) {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [open, setOpen] = useState(false)
  const orders = useQuery({
    queryKey: ['orders', 'rfq', rfqId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders', { params: { query: { rfqId } } })),
    retry: false,
  })
  const panel = useQuery({
    queryKey: ['rfq-quotations', rfqId],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/quotations', { params: { path: { id: rfqId } } })),
  })
  const record = useMutation({
    mutationFn: async (input: Schemas['PoInput']) => unwrap(await api.POST('/api/v1/rfqs/{rfqId}/orders', { params: { path: { rfqId } }, body: input })),
    onSuccess: (data) => {
      void queryClient.invalidateQueries({ queryKey: ['orders'] })
      void navigate(`/backoffice/orders/${data.id}`)
    },
  })
  if (!orders.data || !panel.data) return null
  const accepted = panel.data.quotations.find((quotation) => quotation.status === 'ACCEPTED')
  const live = orders.data.filter((order) => order.status !== 'CANCELLED')
  if (live.length === 0 && !accepted) return null

  return (
    <div className="card flex flex-col gap-3">
      <h2 className="section-title">Order</h2>
      {live.map((order) => (
        <p key={order.id} className="text-sm">
          <Link className="font-semibold underline-offset-2 hover:underline" to={`/backoffice/orders/${order.id}`}>
            {order.orderNumber ?? `PO ${order.poNumber}`}
          </Link>{' '}
          · client PO {order.poNumber} · {formatInr(order.total)} · <StatusChip label={order.statusName} tone={orderStatusTone(order.status)} />
        </p>
      ))}
      {live.length === 0 && accepted && (
        <>
          <p className="text-sm text-muted">
            The client accepted {accepted.number}. They can place the order on the portal, or record the PO they sent by email here.
          </p>
          {!open && (
            <div>
              <Button className="h-9 min-h-9" onClick={() => setOpen(true)}>
                Record client PO
              </Button>
            </div>
          )}
          {open && (
            <PoForm
              withFile={false}
              quotationTotal={accepted.total}
              submitLabel="Record PO"
              hint="Enter the PO exactly as the client sent it. Keep the PO email on file."
              onCancel={() => setOpen(false)}
              onSubmit={(input) => record.mutateAsync(input)}
            />
          )}
        </>
      )}
    </div>
  )
}

type PoProduction = Schemas['PoProduction']

/** Each vendor PO's stages, planned against actual (ST-21.1, ST-21.3), with Operations' plan and corrections. */
function ProductionSection({ orderId }: { orderId: string }) {
  const queryClient = useQueryClient()
  const production = useQuery({
    queryKey: ['order-production', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/production', { params: { path: { orderId } } })),
  })
  if (production.isPending) return null
  if (production.isError) return <FormError message={errorMessage(production.error)} />
  const done = (data: PoProduction[]) => {
    queryClient.setQueryData(['order-production', orderId], data)
    void queryClient.invalidateQueries({ queryKey: ['order', orderId] })
  }
  return (
    <div className="card flex flex-col gap-4">
      <div>
        <h2 className="section-title">Production</h2>
        <p className="mt-1 text-xs text-muted">
          Vendors report each stage in order. Planned dates are split evenly up to the PO due date; Operations can move them. The client sees
          stage names and dates only.
        </p>
      </div>
      {production.data.map((po) => (
        <PoProductionCard key={po.vendorPoId} orderId={orderId} po={po} onDone={done} />
      ))}
    </div>
  )
}

function PoProductionCard({ orderId, po, onDone }: { orderId: string; po: PoProduction; onDone: (data: PoProduction[]) => void }) {
  const [editing, setEditing] = useState(false)
  const [dates, setDates] = useState<Record<string, string>>({})
  const [stage, setStage] = useState('')
  const path = { params: { path: { orderId, vendorPoId: po.vendorPoId } } }
  const replan = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/orders/{orderId}/production/{vendorPoId}/plan', {
          ...path,
          body: { dates: po.stages.map((row) => ({ stage: row.code, plannedDate: dates[row.code] ?? row.plannedDate })) },
        }),
      ),
    onSuccess: (data) => {
      setEditing(false)
      onDone(data)
    },
  })
  const correct = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/orders/{orderId}/production/{vendorPoId}/correct', { ...path, body: { stage, reason } })),
    onSuccess: (data) => {
      setStage('')
      onDone(data)
    },
  })
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line p-4">
      <p className="text-sm">
        <span className="font-mono font-semibold">{po.poNumber}</span> · {po.vendorName} {po.vendorNumber ? `(${po.vendorNumber})` : ''} · due{' '}
        {formatDate(po.dueDate)} · now <span className="font-semibold">{po.currentStageName ?? 'not started'}</span>
        {!po.acknowledged && <span className="text-muted"> · waiting for the vendor to acknowledge</span>}
      </p>
      {!editing && <StageList stages={po.stages} />}
      {editing && (
        <div className="flex flex-col gap-2">
          {po.stages.map((row) => (
            <label key={row.code} className="grid grid-cols-[1fr_180px] items-center gap-3 text-sm">
              <span>{row.name}</span>
              <input
                type="date"
                className={inputClass}
                value={dates[row.code] ?? row.plannedDate}
                onChange={(event) => setDates((current) => ({ ...current, [row.code]: event.target.value }))}
              />
            </label>
          ))}
          <FormError message={replan.error ? errorMessage(replan.error) : null} />
          <div className="flex gap-2">
            <Button variant="dark" className="h-9 min-h-9" disabled={replan.isPending} onClick={() => replan.mutate()}>
              Save plan
            </Button>
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </div>
      )}
      {po.mayEdit && !editing && (
        <div className="flex flex-wrap items-end gap-2">
          <Button
            className="h-9 min-h-9"
            onClick={() => {
              setDates({})
              setEditing(true)
            }}
          >
            Change planned dates
          </Button>
          <label className="text-[13px] font-semibold text-label">
            Correct the stage to
            <select className={`${inputClass} w-56`} value={stage} onChange={(event) => setStage(event.target.value)}>
              <option value="">Choose a stage…</option>
              {po.stages.map((row) => (
                <option key={row.code} value={row.code} disabled={row.current}>
                  {row.name}
                </option>
              ))}
            </select>
          </label>
          {stage && (
            <ReasonAction
              label="Correct stage"
              prompt="Why? The vendor sees that factoryHub corrected the stage."
              confirmLabel="Correct stage"
              pending={correct.isPending}
              error={correct.error ? errorMessage(correct.error) : null}
              onConfirm={(reason) => correct.mutate(reason)}
            />
          )}
        </div>
      )}
      <details className="text-sm">
        <summary className="cursor-pointer text-muted">Updates ({po.updates.length})</summary>
        <div className="mt-3">
          <UpdateLog updates={po.updates} onOpenPhoto={(fileId) => void downloadFile(fileId)} />
        </div>
      </details>
    </div>
  )
}
