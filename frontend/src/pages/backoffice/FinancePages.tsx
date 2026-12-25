import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { payableTone, paymentTone, shipmentTone } from '../../lib/fulfilment'
import { orderStatusTone, todayInIndia } from '../../lib/orders'
import { formatInr } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { ReasonAction } from './ReviewParts'

type PayableRow = Schemas['PayableRow']

/** Finance (EP-23): receivables per order and vendor payables per PO. */
export function FinancePage() {
  const [tab, setTab] = useState<'receivables' | 'payables'>('receivables')
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Finance</h1>
        <p className="page-sub">
          Client receipts against orders, and what factoryHub owes vendors. Vendors are paid on their own terms once their PO's inspection has
          passed, never back-to-back with the client's payment.
        </p>
      </div>
      <div className="flex gap-2">
        {(['receivables', 'payables'] as const).map((key) => (
          <button
            key={key}
            type="button"
            className={`rounded-lg border px-4 py-2 text-sm font-semibold ${tab === key ? 'border-ink bg-ink text-white' : 'border-line bg-white'}`}
            onClick={() => setTab(key)}
          >
            {key === 'receivables' ? 'Receivables' : 'Vendor payables'}
          </button>
        ))}
      </div>
      {tab === 'receivables' ? <Receivables /> : <Payables />}
    </section>
  )
}

function Receivables() {
  const rows = useQuery({
    queryKey: ['receivables'],
    queryFn: async () => unwrap(await api.GET('/api/v1/finance/receivables')),
  })
  if (rows.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (rows.isError) return <FormError message={errorMessage(rows.error)} />
  const outstanding = rows.data.reduce((sum, row) => sum + row.position.outstanding, 0)
  return (
    <div className="table-wrap">
      <p className="px-5 py-4 text-sm text-muted">
        {rows.data.length} confirmed orders · {formatInr(outstanding)} outstanding. Open an order to record a receipt.
      </p>
      {rows.data.length > 0 && (
        <table className="data-table min-w-[900px]">
          <thead>
            <tr>
              <th scope="col">Order</th>
              <th scope="col">Client</th>
              <th scope="col">Order status</th>
              <th scope="col">Total</th>
              <th scope="col">Received</th>
              <th scope="col">Outstanding</th>
              <th scope="col">Payment</th>
            </tr>
          </thead>
          <tbody>
            {rows.data.map((row) => (
              <tr key={row.orderId}>
                <td>
                  <Link className="font-mono text-xs font-semibold text-ink underline" to={`/backoffice/orders/${row.orderId}`}>
                    {row.orderNumber}
                  </Link>
                  <span className="block text-xs text-muted">{formatDate(row.confirmedAt)}</span>
                </td>
                <td>{row.customerName}</td>
                <td>
                  <StatusChip label={row.clientStatusName ?? row.status} tone={orderStatusTone(row.status)} />
                </td>
                <td className="whitespace-nowrap">{formatInr(row.position.total)}</td>
                <td className="whitespace-nowrap">{formatInr(row.position.received)}</td>
                <td className="whitespace-nowrap font-semibold">{formatInr(row.position.outstanding)}</td>
                <td>
                  <StatusChip label={row.position.statusName} tone={paymentTone(row.position.status)} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}

function Payables() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const rows = useQuery({
    queryKey: ['payables'],
    queryFn: async () => unwrap(await api.GET('/api/v1/finance/payables')),
  })
  if (rows.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (rows.isError) return <FormError message={errorMessage(rows.error)} />
  const done = (message: string) => {
    void queryClient.invalidateQueries({ queryKey: ['payables'] })
    setNotice(message)
  }
  return (
    <div className="flex flex-col gap-3">
      <Notice message={notice} />
      {rows.data.length === 0 && <p className="text-sm text-muted">No vendor POs yet.</p>}
      {rows.data.map((row) => (
        <PayableCard key={row.vendorPoId} row={row} onDone={done} />
      ))}
    </div>
  )
}

function PayableCard({ row, onDone }: { row: PayableRow; onDone: (message: string) => void }) {
  const [recording, setRecording] = useState(false)
  const invoice = row.invoice
  const reject = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/finance/invoices/{invoiceId}/reject', { params: { path: { invoiceId: invoice!.id } }, body: { reason } })),
    onSuccess: () => onDone('Invoice returned to the vendor.'),
  })
  return (
    <div className="card flex flex-col gap-3">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-mono text-sm font-semibold">{row.poNumber}</span>
            <span className="text-sm">{row.vendorName ?? 'Vendor'}</span>
            {row.vendorNumber && <span className="text-xs text-muted">{row.vendorNumber}</span>}
          </div>
          <p className="text-xs text-muted">
            Order{' '}
            <Link className="underline" to={`/backoffice/orders/${row.orderId}`}>
              {row.orderNumber ?? '—'}
            </Link>{' '}
            · Ref {row.refNo ?? '—'} · PO value {formatInr(row.poTotal)} excl. GST · Terms{' '}
            {row.termsDays != null ? `${row.termsDays} days` : '—'}
            {row.termsNote ? ` (${row.termsNote})` : ''}
          </p>
        </div>
        <StatusChip label={row.stateName} tone={payableTone(row.state)} />
      </div>
      <p className="text-sm text-body">
        Inspection: {row.inspectionPassed ? `passed ${formatDateTime(row.inspectionPassed)}` : 'not passed yet'}
        {row.dueOn ? ` · due ${formatDate(row.dueOn)}` : ''}
      </p>
      {invoice && (
        <div className="text-sm">
          Invoice <span className="font-semibold">{invoice.invoiceNumber}</span> of {formatDate(invoice.invoiceDate)}:{' '}
          {formatInr(invoice.taxableAmount)} + GST {formatInr(invoice.gstAmount)} = {formatInr(invoice.total)}
          {invoice.file && (
            <span className="ml-2 inline-block max-w-[260px] align-bottom">
              <FileLink fileId={invoice.file.id} fileName={invoice.file.fileName} />
            </span>
          )}
          {invoice.status === 'PAID' && (
            <span className="block text-xs text-muted">
              Paid {formatDate(invoice.paidOn)} · {invoice.paymentReference}
            </span>
          )}
        </div>
      )}
      {row.rejected.map((old) => (
        <p key={old.id} className="text-xs text-muted">
          Returned: {old.invoiceNumber} ({formatInr(old.total)}) · {old.rejectedReason}
        </p>
      ))}
      <div className="flex flex-wrap gap-2">
        {!invoice && !recording && (
          <Button variant="secondary" className="h-9 min-h-9" onClick={() => setRecording(true)}>
            Record vendor invoice
          </Button>
        )}
        {invoice && invoice.status === 'SUBMITTED' && row.inspectionPassed && <PayForm invoiceId={invoice.id} onDone={onDone} />}
        {invoice && invoice.status === 'SUBMITTED' && (
          <ReasonAction
            label="Return invoice"
            prompt="What is wrong with the invoice? The vendor is told."
            confirmLabel="Return"
            pending={reject.isPending}
            error={reject.error ? errorMessage(reject.error) : null}
            onConfirm={(reason) => reject.mutate(reason)}
          />
        )}
      </div>
      {recording && <InvoiceForm vendorPoId={row.vendorPoId} onCancel={() => setRecording(false)} onDone={onDone} />}
    </div>
  )
}

function PayForm({ invoiceId, onDone }: { invoiceId: string; onDone: (message: string) => void }) {
  const [paidOn, setPaidOn] = useState(todayInIndia())
  const [reference, setReference] = useState('')
  const pay = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/finance/invoices/{invoiceId}/paid', { params: { path: { invoiceId } }, body: { paidOn, reference: reference.trim() } })),
    onSuccess: () => onDone('Payment recorded; the vendor was emailed.'),
  })
  return (
    <div className="flex flex-wrap items-end gap-2">
      <label className="text-[13px] font-semibold text-label">
        Paid on
        <input type="date" className={`${inputClass} w-40`} value={paidOn} max={todayInIndia()} onChange={(event) => setPaidOn(event.target.value)} />
      </label>
      <label className="text-[13px] font-semibold text-label">
        Payment reference
        <input className={`${inputClass} w-48`} value={reference} onChange={(event) => setReference(event.target.value)} />
      </label>
      <Button variant="dark" className="h-9 min-h-9" disabled={pay.isPending || !reference.trim()} onClick={() => pay.mutate()}>
        Mark paid
      </Button>
      <FormError message={pay.error ? errorMessage(pay.error) : null} />
    </div>
  )
}

/** A vendor invoice: entered by Finance here, or submitted by the vendor on its PO (D-69). */
export function InvoiceForm({
  vendorPoId,
  poNumber,
  onCancel,
  onDone,
}: {
  vendorPoId?: string
  /** Given when the vendor submits it on its own PO: the invoice file is then required. */
  poNumber?: string
  onCancel?: () => void
  onDone: (message: string) => void
}) {
  const [invoiceNumber, setInvoiceNumber] = useState('')
  const [invoiceDate, setInvoiceDate] = useState(todayInIndia())
  const [taxableAmount, setTaxableAmount] = useState('')
  const [gstAmount, setGstAmount] = useState('')
  const [file, setFile] = useState<{ id: string; name: string } | null>(null)
  const save = useMutation({
    mutationFn: async () => {
      const body = {
        invoiceNumber: invoiceNumber.trim(),
        invoiceDate,
        taxableAmount: Number(taxableAmount),
        gstAmount: Number(gstAmount || 0),
        fileId: file?.id,
      }
      if (poNumber) return unwrap(await api.POST('/api/v1/vendor-pos/{poNumber}/invoice', { params: { path: { poNumber } }, body }))
      return unwrap(await api.POST('/api/v1/finance/payables/{vendorPoId}/invoice', { params: { path: { vendorPoId: vendorPoId! } }, body }))
    },
    onSuccess: () => onDone('Invoice recorded.'),
  })
  const valid = invoiceNumber.trim() && Number(taxableAmount) > 0 && Number(gstAmount || 0) >= 0 && (!poNumber || file)
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-ink/30 bg-page p-4">
      <div className="grid gap-3 md:grid-cols-4">
        <label className="text-[13px] font-semibold text-label">
          Invoice number
          <input className={inputClass} value={invoiceNumber} onChange={(event) => setInvoiceNumber(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Invoice date
          <input type="date" className={inputClass} value={invoiceDate} max={todayInIndia()} onChange={(event) => setInvoiceDate(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          Taxable amount (INR)
          <input className={inputClass} inputMode="decimal" value={taxableAmount} onChange={(event) => setTaxableAmount(event.target.value)} />
        </label>
        <label className="text-[13px] font-semibold text-label">
          GST (INR)
          <input className={inputClass} inputMode="decimal" value={gstAmount} onChange={(event) => setGstAmount(event.target.value)} />
        </label>
      </div>
      {poNumber && <FileUpload purpose="VENDOR_INVOICE" label="Attach invoice" onUploaded={(uploaded) => setFile({ id: uploaded.id, name: uploaded.fileName })} />}
      {file && <p className="text-sm">Attached: {file.name}</p>}
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" className="h-9 min-h-9" disabled={!valid || save.isPending} onClick={() => save.mutate()}>
          {poNumber ? 'Submit invoice' : 'Record invoice'}
        </Button>
        {onCancel && (
          <Button variant="secondary" className="h-9 min-h-9" onClick={onCancel}>
            Cancel
          </Button>
        )}
      </div>
    </div>
  )
}

/** Dispatch & logistics (EP-24): orders in production and on their way, with what holds each. */
export function DispatchPage() {
  const rows = useQuery({
    queryKey: ['dispatches'],
    queryFn: async () => unwrap(await api.GET('/api/v1/dispatches')),
  })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Dispatch & logistics</h1>
        <p className="page-sub">
          An order leaves only when inspection has passed, the client has approved the QC documents, the required payment is in and the client has
          cleared dispatch. Open an order to book the shipment, record tracking and proof of delivery.
        </p>
      </div>
      <div className="table-wrap">
        {rows.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {rows.isError && (
          <div className="p-5">
            <FormError message={errorMessage(rows.error)} />
          </div>
        )}
        {rows.data && rows.data.length === 0 && <p className="p-5 text-sm text-muted">No orders in production yet.</p>}
        {rows.data && rows.data.length > 0 && (
          <table className="data-table min-w-[900px]">
            <thead>
              <tr>
                <th scope="col">Order</th>
                <th scope="col">Client</th>
                <th scope="col">Order status</th>
                <th scope="col">Dispatch</th>
                <th scope="col">ETA</th>
              </tr>
            </thead>
            <tbody>
              {rows.data.map((row) => (
                <tr key={row.orderId}>
                  <td>
                    <Link className="font-mono text-xs font-semibold text-ink underline" to={`/backoffice/orders/${row.orderId}`}>
                      {row.orderNumber}
                    </Link>
                  </td>
                  <td>{row.customerName}</td>
                  <td>
                    <StatusChip label={row.clientStatusName} tone={orderStatusTone(row.orderStatus)} />
                  </td>
                  <td>
                    {row.shipmentStatus ? (
                      <StatusChip label={row.shipmentStatusName ?? row.shipmentStatus} tone={shipmentTone(row.shipmentStatus)} />
                    ) : row.ready ? (
                      <StatusChip label="Ready to book" tone="success" />
                    ) : (
                      <span className="text-xs text-muted">Waiting for: {row.waitingFor.join('; ')}</span>
                    )}
                  </td>
                  <td className="whitespace-nowrap">{row.deliveredAt ? `Delivered ${formatDate(row.deliveredAt)}` : formatDate(row.eta)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}
