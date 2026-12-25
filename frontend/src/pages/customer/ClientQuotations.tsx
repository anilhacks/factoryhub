import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { FormError, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { formatInr, QUOTATION_STATES } from '../../lib/rfqs'
import { formatDate } from '../../lib/statuses'
import { downloadFile } from '../../lib/upload'
import { ReasonAction } from '../backoffice/ReviewParts'
import { PlaceOrderSection } from './OrderPages'

type Quote = Schemas['ClientQuote']

/** factoryHub's quotations for the customer's RFQ, with accept, reject or ask for a revision (ST-18.3). */
export function ClientQuotationsSection({ rfqId, onStatusChange }: { rfqId: string; onStatusChange: () => void }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const quotes = useQuery({
    queryKey: ['client-quotations', rfqId],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/client-quotations', { params: { path: { id: rfqId } } })),
  })
  const decide = useMutation({
    mutationFn: async ({ quotationId, decision, note }: { quotationId: string; decision: 'accept' | 'reject' | 'request-revision'; note: string }) => {
      const options = { params: { path: { id: rfqId, quotationId } }, body: { note: note || undefined } }
      if (decision === 'accept') return unwrap(await api.POST('/api/v1/rfqs/{id}/client-quotations/{quotationId}/accept', options))
      if (decision === 'reject') return unwrap(await api.POST('/api/v1/rfqs/{id}/client-quotations/{quotationId}/reject', options))
      return unwrap(await api.POST('/api/v1/rfqs/{id}/client-quotations/{quotationId}/request-revision', options))
    },
    onSuccess: (data, { decision }) => {
      queryClient.setQueryData(['client-quotations', rfqId], data)
      onStatusChange()
      setNotice(
        decision === 'accept'
          ? 'Thank you. Place your order with your purchase order below.'
          : decision === 'reject'
            ? 'Thank you for telling us. We will be in touch.'
            : 'We will send a revised quotation.',
      )
    },
  })

  if (quotes.isPending || quotes.isError || quotes.data.quotes.length === 0) return null
  const [latest, ...older] = quotes.data.quotes

  return (
    <div className="card flex flex-col gap-4">
      <h2 className="section-title">Quotation</h2>
      <Notice message={notice} />
      <QuoteCard quote={latest} />
      {latest.status === 'ACCEPTED' && <PlaceOrderSection rfqId={rfqId} quotationTotal={latest.total} />}
      <FormError message={decide.error ? errorMessage(decide.error) : null} />
      {latest.mayDecide && (
        <div className="flex flex-wrap gap-2">
          {!latest.expired && (
            <ReasonAction
              label="Accept quotation"
              prompt="Anything we should know? (optional)"
              confirmLabel="Accept"
              variant="primary"
              required={false}
              pending={decide.isPending}
              onConfirm={(note) => decide.mutate({ quotationId: latest.id, decision: 'accept', note })}
            />
          )}
          <ReasonAction
            label="Ask for a revision"
            prompt="What should change? For example price, quantity or lead time."
            confirmLabel="Ask for a revision"
            pending={decide.isPending}
            onConfirm={(note) => decide.mutate({ quotationId: latest.id, decision: 'request-revision', note })}
          />
          <ReasonAction
            label="Reject"
            prompt="Why are you not going ahead? It helps us do better."
            confirmLabel="Reject"
            pending={decide.isPending}
            onConfirm={(note) => decide.mutate({ quotationId: latest.id, decision: 'reject', note })}
          />
        </div>
      )}
      {latest.expired && latest.mayDecide && <p className="text-sm text-muted">This quotation has expired. Ask for a revision to get current prices.</p>}
      {older.length > 0 && (
        <details className="text-sm">
          <summary className="cursor-pointer text-muted">Earlier versions ({older.length})</summary>
          <div className="mt-3 flex flex-col gap-3">
            {older.map((quote) => (
              <QuoteCard key={quote.id} quote={quote} />
            ))}
          </div>
        </details>
      )}
    </div>
  )
}

function QuoteCard({ quote }: { quote: Quote }) {
  const [error, setError] = useState<string | null>(null)
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm">
          <span className="font-mono font-semibold">{quote.number}</span>
          <span className="text-muted">
            {' '}
            · sent {formatDate(quote.sentAt)} · valid until {formatDate(quote.validUntil)}
          </span>
        </p>
        <div className="flex items-center gap-3">
          {quote.pdfFileId && (
            <button type="button" className="link-button" onClick={() => downloadFile(quote.pdfFileId as string).catch((cause: unknown) => setError(errorMessage(cause)))}>
              Download PDF
            </button>
          )}
          <StatusChip label={quote.statusName} tone={quote.expired ? 'danger' : QUOTATION_STATES[quote.status] ?? 'neutral'} />
        </div>
      </div>
      <FormError message={error} />
      <div className="overflow-x-auto">
        <table className="data-table">
          <thead>
            <tr>
              <th>Part</th>
              <th>Qty</th>
              <th>Price / unit (excl. GST)</th>
              <th>Amount</th>
              <th>GST</th>
              <th>Lead time</th>
            </tr>
          </thead>
          <tbody>
            {quote.lines.map((line) => (
              <tr key={line.partLabel}>
                <td>
                  <span className="font-semibold">{line.partLabel}</span>
                  <span className="block text-xs text-muted">{line.description}</span>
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
      <dl className="grid grid-cols-[auto_auto] justify-end gap-x-6 gap-y-1 text-sm">
        <dt className="text-muted">Parts</dt>
        <dd className="text-right">{formatInr(quote.partsTotal)}</dd>
        <dt className="text-muted">Packing &amp; logistics</dt>
        <dd className="text-right">{formatInr(quote.logisticsCharge)}</dd>
        <dt className="text-muted">GST</dt>
        <dd className="text-right">{formatInr(quote.gstAmount)}</dd>
        <dt className="font-semibold">Total</dt>
        <dd className="text-right font-semibold">{formatInr(quote.total)}</dd>
      </dl>
      <dl className="grid gap-x-6 gap-y-1 text-sm md:grid-cols-[auto_1fr]">
        <dt className="text-muted">Payment terms</dt>
        <dd>{quote.paymentTerms ?? '—'}</dd>
        <dt className="text-muted">Delivery terms</dt>
        <dd>{quote.deliveryTerms ?? '—'}</dd>
        {quote.notes && (
          <>
            <dt className="text-muted">Notes</dt>
            <dd className="whitespace-pre-line">{quote.notes}</dd>
          </>
        )}
        {quote.decisionNote && (
          <>
            <dt className="text-muted">Your note</dt>
            <dd>{quote.decisionNote}</dd>
          </>
        )}
      </dl>
    </div>
  )
}
