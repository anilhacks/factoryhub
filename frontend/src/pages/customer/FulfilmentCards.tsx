import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { paymentTone, shipmentTone } from '../../lib/fulfilment'
import { formatInr } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { saveBlob } from '../../lib/upload'

/** What is due and received on the client's order (ST-23.1, ST-23.2). */
export function CustomerPaymentCard({ orderId }: { orderId: string }) {
  const payments = useQuery({
    queryKey: ['my-order-payments', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/payments', { params: { path: { orderId } } })),
  })
  if (payments.isPending) return null
  if (payments.isError) return <FormError message={errorMessage(payments.error)} />
  const data = payments.data
  const position = data.position
  return (
    <div className="card flex flex-col gap-3">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Payment</h2>
          <p className="mt-1 text-xs text-muted">Payment terms: {data.paymentTerms ?? 'as agreed'}. The order is dispatched once the required payment is received.</p>
        </div>
        <StatusChip label={position.statusName} tone={paymentTone(position.status)} />
      </div>
      <dl className="grid gap-3 text-sm sm:grid-cols-3">
        <div>
          <dt className="text-xs text-muted">Order total (incl. GST)</dt>
          <dd className="font-semibold">{formatInr(position.total)}</dd>
        </div>
        <div>
          <dt className="text-xs text-muted">Received</dt>
          <dd className="font-semibold">{formatInr(position.received)}</dd>
        </div>
        <div>
          <dt className="text-xs text-muted">Outstanding</dt>
          <dd className="font-semibold">{formatInr(position.outstanding)}</dd>
        </div>
      </dl>
      {data.receipts.length > 0 && (
        <ul className="flex flex-col gap-1 text-sm">
          {data.receipts.map((receipt) => (
            <li key={receipt.id}>
              {formatDate(receipt.receivedOn)} · {formatInr(receipt.amount)} · {receipt.methodName} · {receipt.reference}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/** Dispatch of the client's order: what still holds it, the client's clearance, the shipment and proof of delivery. */
export function CustomerDispatchCard({ orderId }: { orderId: string }) {
  const queryClient = useQueryClient()
  const [note, setNote] = useState('')
  const [notice, setNotice] = useState<string | null>(null)
  const [fileError, setFileError] = useState<string | null>(null)
  const dispatch = useQuery({
    queryKey: ['my-order-dispatch', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/dispatch', { params: { path: { orderId } } })),
  })
  const clear = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/my-orders/{orderId}/dispatch/clearance', { params: { path: { orderId } }, body: { note: note.trim() || undefined } })),
    onSuccess: (data) => {
      queryClient.setQueryData(['my-order-dispatch', orderId], data)
      void queryClient.invalidateQueries({ queryKey: ['my-order-payments', orderId] })
      setNotice('Dispatch cleared. We will dispatch as soon as everything else is ready.')
    },
  })
  if (dispatch.isPending) return null
  if (dispatch.isError) return <FormError message={errorMessage(dispatch.error)} />
  const data = dispatch.data
  const shipment = data.shipment
  const download = async (podFileId: string, fileName: string) => {
    setFileError(null)
    try {
      const blob = unwrap(
        await api.GET('/api/v1/my-orders/{orderId}/dispatch/pod/{podFileId}', { params: { path: { orderId, podFileId } }, parseAs: 'blob' }),
      ) as Blob
      saveBlob(blob, fileName)
    } catch (failure) {
      setFileError(errorMessage(failure))
    }
  }
  return (
    <div className="card flex flex-col gap-3">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Dispatch and delivery</h2>
          <p className="mt-1 text-xs text-muted">Your order is dispatched once it has passed inspection, the QC documents and payment are in place, and you have cleared it.</p>
        </div>
        {shipment && <StatusChip label={shipment.statusName} tone={shipmentTone(shipment.status)} />}
      </div>
      <Notice message={notice} />
      {!shipment && (
        <ul className="flex flex-col gap-1 text-sm">
          {data.gate.map((item) => (
            <li key={item.code} className={item.passed ? 'text-[#1F6B3A]' : 'text-body'}>
              {item.passed ? '✓' : '○'} {item.label}
              {item.details.length > 0 && <span className="text-xs text-muted"> · {item.details.join('; ')}</span>}
            </li>
          ))}
        </ul>
      )}
      {data.clearance && (
        <p className="text-sm text-body">
          You cleared dispatch on {formatDateTime(data.clearance.clearedAt)}
          {data.clearance.clearedByName ? ` (${data.clearance.clearedByName})` : ''}
          {data.clearance.note ? `: ${data.clearance.note}` : ''}
        </p>
      )}
      {data.mayClear && (
        <div className="flex flex-wrap items-end gap-3">
          <label className="text-[13px] font-semibold text-label">
            Note for dispatch (optional)
            <input className={`${inputClass} w-80`} value={note} onChange={(event) => setNote(event.target.value)} />
          </label>
          <Button variant="dark" className="h-9 min-h-9" disabled={clear.isPending} onClick={() => clear.mutate()}>
            Clear for dispatch
          </Button>
        </div>
      )}
      <FormError message={clear.error ? errorMessage(clear.error) : null} />
      {shipment && (
        <div className="flex flex-col gap-2 text-sm">
          <p>
            {shipment.scopeName}: {shipment.deliveryAddress}
          </p>
          <p className="font-semibold">
            {shipment.deliveredAt ? `Delivered ${formatDateTime(shipment.deliveredAt)}` : `Expected ${formatDate(shipment.eta)}`}
          </p>
          <ol className="flex flex-col gap-1 border-l-2 border-line pl-4">
            {shipment.events.map((event, index) => (
              <li key={index}>
                {event.statusName}
                <span className="text-xs text-muted"> · {formatDateTime(event.occurredAt)}</span>
              </li>
            ))}
          </ol>
          {shipment.deliveredAt && (
            <div>
              <p>
                Received by {shipment.recipientName}
                {shipment.grnNumber ? ` · GRN ${shipment.grnNumber}` : ''}
              </p>
              <ul className="mt-1 flex flex-col gap-1">
                {shipment.podFiles.map((pod) => (
                  <li key={pod.id}>
                    <button type="button" className="link-button" onClick={() => void download(pod.id, pod.file.fileName)}>
                      {pod.kindName}: {pod.file.fileName}
                    </button>
                  </li>
                ))}
              </ul>
              <FormError message={fileError} />
            </div>
          )}
        </div>
      )}
    </div>
  )
}
