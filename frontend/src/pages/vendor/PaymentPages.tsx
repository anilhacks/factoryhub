import { useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { FileLink } from '../../components/files/FileUpload'
import { FormError, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { payableTone } from '../../lib/fulfilment'
import { formatInr } from '../../lib/rfqs'
import { formatDate } from '../../lib/statuses'
import { InvoiceForm } from '../backoffice/FinancePages'

type VendorPayment = Schemas['VendorPayment']

/** Invoice and payment of one of the vendor's POs (ST-23.3, D-69): paid on the vendor's own terms after inspection. */
export function VendorPaymentCard({ poNumber }: { poNumber: string }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const payment = useQuery({
    queryKey: ['vendor-po-payment', poNumber],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-pos/{poNumber}/payment', { params: { path: { poNumber } } })),
  })
  if (payment.isPending) return null
  if (payment.isError) return <FormError message={errorMessage(payment.error)} />
  return (
    <div className="card flex flex-col gap-3">
      <div>
        <h2 className="section-title">Invoice and payment</h2>
        <p className="mt-1 text-xs text-muted">
          Submit your invoice for this PO. It is paid on your payment terms, counted from the later of the invoice date and the PO's inspection pass.
        </p>
      </div>
      <Notice message={notice} />
      <PaymentSummary data={payment.data} />
      {payment.data.mayInvoice && (
        <InvoiceForm
          poNumber={poNumber}
          onDone={(message) => {
            void queryClient.invalidateQueries({ queryKey: ['vendor-po-payment', poNumber] })
            void queryClient.invalidateQueries({ queryKey: ['vendor-payments'] })
            setNotice(message)
          }}
        />
      )}
    </div>
  )
}

function PaymentSummary({ data }: { data: VendorPayment }) {
  const invoice = data.invoice
  return (
    <div className="flex flex-col gap-1 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <StatusChip label={data.stateName} tone={payableTone(data.state)} />
        <span>
          PO value {formatInr(data.poTotal)} excl. GST · Terms {data.termsDays != null ? `${data.termsDays} days` : '—'}
          {data.termsNote ? ` (${data.termsNote})` : ''}
        </span>
      </div>
      <p className="text-body">
        Inspection {data.inspectionPassed ? 'passed' : 'not passed yet'}
        {data.dueOn ? ` · payment due ${formatDate(data.dueOn)}` : ''}
      </p>
      {invoice && (
        <p>
          Invoice {invoice.invoiceNumber} of {formatDate(invoice.invoiceDate)}: {formatInr(invoice.total)}
          {invoice.file && (
            <span className="ml-2 inline-block max-w-[240px] align-bottom">
              <FileLink fileId={invoice.file.id} fileName={invoice.file.fileName} />
            </span>
          )}
          {invoice.status === 'PAID' && ` · paid ${formatDate(invoice.paidOn)}, reference ${invoice.paymentReference}`}
        </p>
      )}
      {data.rejected.map((old) => (
        <p key={old.id} className="text-xs text-muted">
          Returned: {old.invoiceNumber} · {old.rejectedReason}
        </p>
      ))}
    </div>
  )
}

/** The vendor's payments across its POs. */
export function VendorPaymentsPage() {
  const payments = useQuery({
    queryKey: ['vendor-payments'],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-payments')),
  })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Payments</h1>
        <p className="page-sub">Your invoices per purchase order and when they are due. Payment follows your agreed terms after the inspection pass.</p>
      </div>
      {payments.isPending && <p className="text-sm text-muted">Loading…</p>}
      {payments.isError && <FormError message={errorMessage(payments.error)} />}
      {payments.data && payments.data.length === 0 && <p className="text-sm text-muted">No purchase orders yet.</p>}
      {payments.data?.map((payment) => (
        <div key={payment.poNumber} className="card flex flex-col gap-2">
          <Link className="font-mono text-sm font-semibold text-ink underline" to={`/vendor/purchase-orders/${payment.poNumber}`}>
            {payment.poNumber}
          </Link>
          <PaymentSummary data={payment} />
        </div>
      ))}
    </section>
  )
}
