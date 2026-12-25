import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { COST_KINDS, DELIVERY_SCOPES, paymentTone, POD_KINDS, RECEIPT_METHODS, SHIPMENT_STEP_LABELS, shipmentTone } from '../../lib/fulfilment'
import { todayInIndia } from '../../lib/orders'
import { formatInr } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { ReasonAction } from './ReviewParts'

type StaffPayments = Schemas['StaffPayments']
type StaffDispatch = Schemas['StaffDispatch']

// ---- Payments (EP-23, D-68) -------------------------------------------------------------------------------

/** Receipts, the payment check before dispatch and (with finance:view) the margin of an order. */
export function PaymentsSection({ orderId }: { orderId: string }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const payments = useQuery({
    queryKey: ['order-payments', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/payments', { params: { path: { orderId } } })),
  })
  const done = (next: StaffPayments, message: string) => {
    queryClient.setQueryData(['order-payments', orderId], next)
    void queryClient.invalidateQueries({ queryKey: ['order-dispatch', orderId] })
    setNotice(message)
  }
  const release = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/orders/{orderId}/payment-release', { params: { path: { orderId } }, body: { reason } })),
    onSuccess: (data) => done(data, 'Released for dispatch.'),
  })
  const request = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/orders/{orderId}/payment-request', { params: { path: { orderId } } })),
    onSuccess: (data) => done(data, 'Payment request emailed to the client.'),
  })
  if (payments.isPending) return null
  if (payments.isError) return <FormError message={errorMessage(payments.error)} />
  const data = payments.data
  const position = data.position
  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Payments</h2>
          <p className="mt-1 text-xs text-muted">
            The required payment must be received, or released by Finance, before the goods are lifted from the vendor. Terms:{' '}
            {data.paymentTerms ?? 'as agreed'}.
          </p>
        </div>
        <StatusChip label={position.statusName} tone={paymentTone(position.status)} />
      </div>
      <Notice message={notice} />
      <dl className="grid gap-3 text-sm sm:grid-cols-3">
        <Fact label="Order total (incl. GST)" value={formatInr(position.total)} />
        <Fact label="Received" value={formatInr(position.received)} />
        <Fact label="Outstanding" value={formatInr(position.outstanding)} />
      </dl>
      {data.released && (
        <p className="text-sm text-body">
          Released for dispatch by {data.releasedByName ?? 'Finance'} on {formatDateTime(data.releasedAt)}: {data.releaseReason}
        </p>
      )}
      {data.lastRequestedAt && <p className="text-xs text-muted">Payment last requested from the client {formatDateTime(data.lastRequestedAt)}.</p>}
      {data.receipts.length > 0 && (
        <table className="data-table">
          <thead>
            <tr>
              <th scope="col">Received on</th>
              <th scope="col">Amount</th>
              <th scope="col">Method</th>
              <th scope="col">Reference</th>
              <th scope="col">Entered by</th>
              <th scope="col" />
            </tr>
          </thead>
          <tbody>
            {data.receipts.map((receipt) => (
              <tr key={receipt.id} className={receipt.voided ? 'text-muted line-through' : ''}>
                <td>{formatDate(receipt.receivedOn)}</td>
                <td className="whitespace-nowrap">{formatInr(receipt.amount)}</td>
                <td>{receipt.methodName}</td>
                <td>
                  {receipt.reference}
                  {receipt.note && <span className="block text-xs text-muted no-underline">{receipt.note}</span>}
                  {receipt.voided && <span className="block text-xs no-underline">Voided: {receipt.voidReason}</span>}
                </td>
                <td className="text-xs">{receipt.createdByName ?? '—'}</td>
                <td>{data.mayManage && !receipt.voided && <VoidReceipt orderId={orderId} receiptId={receipt.id} onDone={done} />}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {data.mayManage && (
        <div className="flex flex-col gap-3">
          {position.outstanding > 0 && <ReceiptForm orderId={orderId} outstanding={position.outstanding} onDone={done} />}
          {position.outstanding > 0 && (
            <div className="flex flex-wrap gap-2">
              <Button variant="secondary" className="h-9 min-h-9" disabled={request.isPending} onClick={() => request.mutate()}>
                Email payment request
              </Button>
              {!data.released && (
                <ReasonAction
                  label="Release for dispatch"
                  prompt="Why may this order leave before it is paid in full? (for example, credit agreed by Management)"
                  confirmLabel="Release"
                  pending={release.isPending}
                  error={release.error ? errorMessage(release.error) : null}
                  onConfirm={(reason) => release.mutate(reason)}
                />
              )}
            </div>
          )}
          <FormError message={request.error ? errorMessage(request.error) : null} />
        </div>
      )}
      {data.margin && <MarginCard orderId={orderId} margin={data.margin} mayManage={data.mayManage} onDone={done} />}
    </div>
  )
}

function Fact({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-xs text-muted">{label}</dt>
      <dd className="font-semibold">{value}</dd>
    </div>
  )
}

function VoidReceipt({ orderId, receiptId, onDone }: { orderId: string; receiptId: string; onDone: (next: StaffPayments, message: string) => void }) {
  const voidIt = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/orders/{orderId}/receipts/{receiptId}/void', { params: { path: { orderId, receiptId } }, body: { reason } })),
    onSuccess: (data) => onDone(data, 'Receipt voided.'),
  })
  return (
    <ReasonAction
      label="Void"
      prompt="Why is this receipt wrong?"
      confirmLabel="Void receipt"
      pending={voidIt.isPending}
      error={voidIt.error ? errorMessage(voidIt.error) : null}
      onConfirm={(reason) => voidIt.mutate(reason)}
    />
  )
}

function ReceiptForm({ orderId, outstanding, onDone }: { orderId: string; outstanding: number; onDone: (next: StaffPayments, message: string) => void }) {
  const [amount, setAmount] = useState(String(outstanding))
  const [receivedOn, setReceivedOn] = useState(todayInIndia())
  const [method, setMethod] = useState('BANK_TRANSFER')
  const [reference, setReference] = useState('')
  const [note, setNote] = useState('')
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/orders/{orderId}/receipts', {
          params: { path: { orderId } },
          body: { amount: Number(amount), receivedOn, method, reference: reference.trim(), note: note.trim() || undefined },
        }),
      ),
    onSuccess: (data) => {
      setReference('')
      setNote('')
      onDone(data, 'Receipt recorded; the client was emailed.')
    },
  })
  const valid = Number(amount) > 0 && reference.trim().length > 0
  return (
    <div className="rounded-lg border border-line p-4">
      <h3 className="text-sm font-semibold">Record a receipt</h3>
      <div className="mt-2 grid gap-3 md:grid-cols-5">
        <label className="text-[13px] font-semibold text-label">
          Amount (INR)
          <input className={inputClass} inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Received on
          <input type="date" className={inputClass} value={receivedOn} max={todayInIndia()} onChange={(event) => setReceivedOn(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Method
          <select className={inputClass} value={method} onChange={(event) => setMethod(event.target.value)}>
            {RECEIPT_METHODS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <label className="text-[13px] font-semibold text-label">
          Reference (UTR, cheque no.)
          <input className={inputClass} value={reference} onChange={(event) => setReference(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Note
          <input className={inputClass} value={note} onChange={(event) => setNote(event.target.value)} />
        </label>
      </div>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <Button variant="dark" className="mt-3 h-9 min-h-9" disabled={!valid || save.isPending} onClick={() => save.mutate()}>
        Record receipt
      </Button>
    </div>
  )
}

function MarginCard({
  orderId,
  margin,
  mayManage,
  onDone,
}: {
  orderId: string
  margin: Schemas['MarginView']
  mayManage: boolean
  onDone: (next: StaffPayments, message: string) => void
}) {
  const [kind, setKind] = useState('LOGISTICS')
  const [description, setDescription] = useState('')
  const [amount, setAmount] = useState('')
  const add = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/orders/{orderId}/costs', { params: { path: { orderId } }, body: { kind, description: description.trim(), amount: Number(amount) } })),
    onSuccess: (data) => {
      setDescription('')
      setAmount('')
      onDone(data, 'Cost added.')
    },
  })
  const remove = useMutation({
    mutationFn: async (costId: string) => unwrap(await api.DELETE('/api/v1/orders/{orderId}/costs/{costId}', { params: { path: { orderId, costId } } })),
    onSuccess: (data) => onDone(data, 'Cost removed.'),
  })
  return (
    <div className="rounded-lg border border-line p-4">
      <h3 className="text-sm font-semibold">Margin (Finance and Management only)</h3>
      <dl className="mt-2 grid gap-3 text-sm sm:grid-cols-4">
        <Fact label="Revenue (excl. GST)" value={formatInr(margin.revenue)} />
        <Fact label="Vendor POs" value={formatInr(margin.vendorCost)} />
        <Fact label="Other costs" value={formatInr(margin.otherCost)} />
        <Fact label="Margin" value={`${formatInr(margin.margin)}${margin.marginPercent != null ? ` (${margin.marginPercent}%)` : ''}`} />
      </dl>
      <ul className="mt-3 flex flex-col gap-1 text-sm">
        {margin.vendorPos.map((po) => (
          <li key={po.poNumber}>
            <span className="font-mono text-xs">{po.poNumber}</span> · {po.vendorName} · {formatInr(po.total)}
          </li>
        ))}
        {margin.costs.map((cost) => (
          <li key={cost.id} className="flex flex-wrap items-center gap-2">
            {cost.kindName}: {cost.description} · {formatInr(cost.amount)}
            {mayManage && (
              <button type="button" className="link-button text-xs" disabled={remove.isPending} onClick={() => remove.mutate(cost.id)}>
                Remove
              </button>
            )}
          </li>
        ))}
      </ul>
      {mayManage && (
        <div className="mt-3 flex flex-wrap items-end gap-3">
          <label className="text-[13px] font-semibold text-label">
            Cost
            <select className={`${inputClass} w-40`} value={kind} onChange={(event) => setKind(event.target.value)}>
              {COST_KINDS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <label className="text-[13px] font-semibold text-label">
            Description
            <input className={`${inputClass} w-64`} value={description} onChange={(event) => setDescription(event.target.value)} />
          </label>
          <label className="text-[13px] font-semibold text-label">
            Amount (INR)
            <input className={`${inputClass} w-36`} inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} />
          </label>
          <Button
            variant="secondary"
            className="h-9 min-h-9"
            disabled={add.isPending || !description.trim() || !(Number(amount) > 0)}
            onClick={() => add.mutate()}
          >
            Add cost
          </Button>
        </div>
      )}
      <FormError message={add.error ? errorMessage(add.error) : remove.error ? errorMessage(remove.error) : null} />
    </div>
  )
}

// ---- Dispatch (EP-24, D-70) -------------------------------------------------------------------------------

/** The dispatch gate, the client's clearance, the shipment, tracking and proof of delivery of an order. */
export function DispatchSection({ orderId, onChange }: { orderId: string; onChange?: () => void }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const dispatch = useQuery({
    queryKey: ['order-dispatch', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/dispatch', { params: { path: { orderId } } })),
  })
  if (dispatch.isPending) return null
  if (dispatch.isError) return <FormError message={errorMessage(dispatch.error)} />
  const data = dispatch.data
  const done = (next: StaffDispatch, message: string) => {
    queryClient.setQueryData(['order-dispatch', orderId], next)
    void queryClient.invalidateQueries({ queryKey: ['dispatches'] })
    setNotice(message)
    onChange?.()
  }
  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Dispatch</h2>
          <p className="mt-1 text-xs text-muted">
            Nothing leaves until inspection has passed, the client has approved the QC documents, the required payment is in and the client has
            cleared dispatch. The client sees the ETA and status only: never the partner, docket, vendor or notes.
          </p>
        </div>
        {data.shipment && <StatusChip label={data.shipment.statusName} tone={shipmentTone(data.shipment.status)} />}
      </div>
      <Notice message={notice} />
      <ul className="flex flex-col gap-2">
        {data.gate.map((item) => (
          <li key={item.code} className="flex flex-col text-sm">
            <span className={item.passed ? 'text-[#1F6B3A]' : 'text-[#8E1F1F]'}>
              {item.passed ? '✓' : '✗'} {item.label}
            </span>
            {item.details.map((detail) => (
              <span key={detail} className="pl-5 text-xs text-muted">
                {detail}
              </span>
            ))}
          </li>
        ))}
      </ul>
      {data.clearance && (
        <p className="text-sm text-body">
          Cleared by {data.clearance.clearedByName ?? 'the client'} on {formatDateTime(data.clearance.clearedAt)}
          {data.clearance.note ? `: ${data.clearance.note}` : ''}
        </p>
      )}
      {data.mayBook && <BookingForm orderId={orderId} data={data} onDone={done} />}
      {!data.shipment && data.mayManage && !data.mayBook && (
        <p className="text-sm text-muted">The shipment can be booked once every gate above passes.</p>
      )}
      {data.shipment && <ShipmentCard orderId={orderId} shipment={data.shipment} mayManage={data.mayManage} onDone={done} />}
    </div>
  )
}

function BookingForm({ orderId, data, onDone }: { orderId: string; data: StaffDispatch; onDone: (next: StaffDispatch, message: string) => void }) {
  const [scope, setScope] = useState('FACTORY_HUB')
  const [partnerName, setPartnerName] = useState('')
  const [docketNumber, setDocketNumber] = useState('')
  const [ewayBillNumber, setEwayBillNumber] = useState('')
  const [deliveryAddress, setDeliveryAddress] = useState('')
  const [pickupOn, setPickupOn] = useState(todayInIndia())
  const [transitDays, setTransitDays] = useState('2')
  const book = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/orders/{orderId}/dispatch/shipment', {
          params: { path: { orderId } },
          body: {
            scope,
            partnerName: partnerName.trim(),
            docketNumber: docketNumber.trim() || undefined,
            ewayBillNumber: ewayBillNumber.trim() || undefined,
            deliveryAddress: scope === 'FACTORY_HUB' ? deliveryAddress.trim() : undefined,
            pickupOn,
            transitDays: Number(transitDays),
          },
        }),
      ),
    onSuccess: (next) => onDone(next, 'Shipment booked; the order is dispatched and the client has the ETA.'),
  })
  const days = Number(transitDays)
  const eta = pickupOn && Number.isInteger(days) && days >= 0 ? addDays(pickupOn, days + data.bufferDays) : null
  const valid = partnerName.trim().length > 0 && eta !== null && (scope === 'CLIENT' || deliveryAddress.trim().length > 0)
  return (
    <div className="rounded-lg border border-ink/30 bg-page p-4">
      <h3 className="text-sm font-semibold">Book the shipment</h3>
      <div className="mt-2 grid gap-3 md:grid-cols-3">
        <label className="text-[13px] font-semibold text-label md:col-span-3">
          Delivery scope
          <select className={inputClass} value={scope} onChange={(event) => setScope(event.target.value)}>
            {DELIVERY_SCOPES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        {scope === 'FACTORY_HUB' ? (
          <label className="text-[13px] font-semibold text-label md:col-span-3">
            Client's delivery address
            <textarea className={`${inputClass} h-16 py-2`} value={deliveryAddress} onChange={(event) => setDeliveryAddress(event.target.value)} />
          </label>
        ) : (
          <p className="text-sm text-body md:col-span-3">Delivered to: {data.hubPickupPoint}. The client is told when it is ready to collect.</p>
        )}
        <label className="text-[13px] font-semibold text-label">
          Logistics partner
          <input className={inputClass} value={partnerName} onChange={(event) => setPartnerName(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Docket / LR number
          <input className={inputClass} value={docketNumber} onChange={(event) => setDocketNumber(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          E-way bill number
          <input className={inputClass} value={ewayBillNumber} onChange={(event) => setEwayBillNumber(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Pick-up from the vendor on
          <input type="date" className={inputClass} value={pickupOn} onChange={(event) => setPickupOn(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Transit days
          <input className={inputClass} inputMode="numeric" value={transitDays} onChange={(event) => setTransitDays(event.target.value)} />
        </label>
        <div className="text-sm">
          <span className="block text-[13px] font-semibold text-label">ETA shown to the client</span>
          {eta ? formatDate(eta) : '—'}
          <span className="block text-xs text-muted">includes {data.bufferDays} days for quality inspection</span>
        </div>
      </div>
      <FormError message={book.error ? errorMessage(book.error) : null} />
      <Button variant="dark" className="mt-3 h-9 min-h-9" disabled={!valid || book.isPending} onClick={() => book.mutate()}>
        Book and dispatch
      </Button>
    </div>
  )
}

function addDays(date: string, days: number): string {
  const value = new Date(`${date}T00:00:00Z`)
  value.setUTCDate(value.getUTCDate() + days)
  return value.toISOString().slice(0, 10)
}

function ShipmentCard({
  orderId,
  shipment,
  mayManage,
  onDone,
}: {
  orderId: string
  shipment: Schemas['StaffShipment']
  mayManage: boolean
  onDone: (next: StaffDispatch, message: string) => void
}) {
  const delivered = shipment.status === 'DELIVERED'
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line p-4 text-sm">
      <dl className="grid gap-3 sm:grid-cols-3">
        <Fact label="Scope" value={shipment.scopeName} />
        <Fact label="Partner" value={`${shipment.partnerName}${shipment.docketNumber ? ` · ${shipment.docketNumber}` : ''}`} />
        <Fact label="E-way bill" value={shipment.ewayBillNumber ?? '—'} />
        <Fact label="Deliver to" value={shipment.deliveryAddress} />
        <Fact label="Picked up from the vendor" value={formatDate(shipment.pickupOn)} />
        <Fact label="ETA" value={delivered ? `Delivered ${formatDateTime(shipment.deliveredAt)}` : formatDate(shipment.eta)} />
      </dl>
      <ol className="flex flex-col gap-1 border-l-2 border-line pl-4">
        {shipment.events.map((event, index) => (
          <li key={index}>
            <span className="font-semibold">{event.statusName}</span>
            <span className="text-xs text-muted">
              {' '}
              · {formatDateTime(event.occurredAt)} · ETA {formatDate(event.eta)}
              {event.byName ? ` · ${event.byName}` : ''}
            </span>
            {event.note && <span className="block text-xs text-body">{event.note}</span>}
          </li>
        ))}
      </ol>
      {delivered && (
        <div>
          <p>
            Received by <span className="font-semibold">{shipment.recipientName}</span>
            {shipment.grnNumber ? ` · GRN ${shipment.grnNumber}` : ''}
            {shipment.podNote ? ` · ${shipment.podNote}` : ''}
          </p>
          <ul className="mt-1 flex flex-col gap-1">
            {shipment.podFiles.map((pod) => (
              <li key={pod.id} className="flex items-center gap-2">
                <span className="w-20 text-xs font-semibold text-label">{pod.kindName}</span>
                <FileLink fileId={pod.file.id} fileName={pod.file.fileName} />
              </li>
            ))}
          </ul>
        </div>
      )}
      {mayManage && !delivered && <TrackingForm orderId={orderId} shipment={shipment} onDone={onDone} />}
      {mayManage && !delivered && <DeliveryForm orderId={orderId} onDone={onDone} />}
    </div>
  )
}

function TrackingForm({
  orderId,
  shipment,
  onDone,
}: {
  orderId: string
  shipment: Schemas['StaffShipment']
  onDone: (next: StaffDispatch, message: string) => void
}) {
  const [status, setStatus] = useState(shipment.nextStatuses[0] ?? shipment.status)
  const [eta, setEta] = useState(shipment.eta)
  const [note, setNote] = useState('')
  const track = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/orders/{orderId}/dispatch/shipment/tracking', {
          params: { path: { orderId } },
          body: { status, eta, note: note.trim() || undefined },
        }),
      ),
    onSuccess: (next) => {
      setNote('')
      onDone(next, 'Shipment updated.')
    },
  })
  const options = [shipment.status, ...shipment.nextStatuses]
  return (
    <div className="flex flex-wrap items-end gap-3 border-t border-line pt-3">
      <label className="text-[13px] font-semibold text-label">
        Status
        <select className={`${inputClass} w-56`} value={status} onChange={(event) => setStatus(event.target.value)}>
          {options.map((option) => (
            <option key={option} value={option}>
              {option === shipment.status ? `${SHIPMENT_STEP_LABELS[option] ?? option} (no change)` : SHIPMENT_STEP_LABELS[option] ?? option}
            </option>
          ))}
        </select>
      </label>
      <label className="text-[13px] font-semibold text-label">
        ETA
        <input type="date" className={`${inputClass} w-40`} value={eta} onChange={(event) => setEta(event.target.value)} />
      </label>
      <label className="text-[13px] font-semibold text-label">
        Note (staff only)
        <input className={`${inputClass} w-64`} value={note} onChange={(event) => setNote(event.target.value)} />
      </label>
      <Button variant="secondary" className="h-9 min-h-9" disabled={track.isPending} onClick={() => track.mutate()}>
        Record
      </Button>
      <FormError message={track.error ? errorMessage(track.error) : null} />
    </div>
  )
}

function DeliveryForm({ orderId, onDone }: { orderId: string; onDone: (next: StaffDispatch, message: string) => void }) {
  const [open, setOpen] = useState(false)
  const [recipientName, setRecipientName] = useState('')
  const [deliveredAt, setDeliveredAt] = useState(() => localDateTime(new Date()))
  const [grnNumber, setGrnNumber] = useState('')
  const [note, setNote] = useState('')
  const [kind, setKind] = useState('SIGNATURE')
  const [files, setFiles] = useState<{ kind: string; fileId: string; fileName: string }[]>([])
  const deliver = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/orders/{orderId}/dispatch/shipment/delivery', {
          params: { path: { orderId } },
          body: {
            recipientName: recipientName.trim(),
            deliveredAt: new Date(deliveredAt).toISOString(),
            grnNumber: grnNumber.trim() || undefined,
            note: note.trim() || undefined,
            files: files.map((file) => ({ kind: file.kind, fileId: file.fileId })),
          },
        }),
      ),
    onSuccess: (next) => onDone(next, 'Delivered; the client has been told.'),
  })
  if (!open) {
    return (
      <Button variant="dark" className="h-9 min-h-9 self-start" onClick={() => setOpen(true)}>
        Record proof of delivery
      </Button>
    )
  }
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-ink/30 bg-page p-4">
      <h3 className="text-sm font-semibold">Proof of delivery</h3>
      <div className="grid gap-3 md:grid-cols-3">
        <label className="text-[13px] font-semibold text-label">
          Received by
          <input className={inputClass} value={recipientName} onChange={(event) => setRecipientName(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Delivered at
          <input type="datetime-local" className={inputClass} value={deliveredAt} onChange={(event) => setDeliveredAt(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          GRN number
          <input className={inputClass} value={grnNumber} onChange={(event) => setGrnNumber(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label md:col-span-3">
          Note
          <input className={inputClass} value={note} onChange={(event) => setNote(event.target.value)} />
        </label>
      </div>
      <ul className="flex flex-col gap-1 text-sm">
        {files.map((file) => (
          <li key={file.fileId}>
            {POD_KINDS.find((option) => option.value === file.kind)?.label}: {file.fileName}
          </li>
        ))}
        {files.length === 0 && <li className="text-muted">Add the signed delivery note, a photo or the GRN.</li>}
      </ul>
      <div className="flex flex-wrap items-end gap-3">
        <label className="text-[13px] font-semibold text-label">
          Kind
          <select className={`${inputClass} w-36`} value={kind} onChange={(event) => setKind(event.target.value)}>
            {POD_KINDS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <FileUpload
          purpose="PROOF_OF_DELIVERY"
          label="Add file"
          onUploaded={(file) => setFiles((current) => [...current, { kind, fileId: file.id, fileName: file.fileName }])}
        />
      </div>
      <FormError message={deliver.error ? errorMessage(deliver.error) : null} />
      <div className="flex gap-2">
        <Button
          variant="dark"
          className="h-9 min-h-9"
          disabled={deliver.isPending || !recipientName.trim() || files.length === 0}
          onClick={() => deliver.mutate()}
        >
          Mark delivered
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={() => setOpen(false)}>
          Cancel
        </Button>
      </div>
    </div>
  )
}

function localDateTime(date: Date): string {
  const offset = date.getTimezoneOffset() * 60000
  return new Date(date.getTime() - offset).toISOString().slice(0, 16)
}
