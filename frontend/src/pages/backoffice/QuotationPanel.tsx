import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { ACTIVITY_KINDS, formatInr, QUOTATION_STATES } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { downloadFile } from '../../lib/upload'
import { MissingList } from '../shared/MissingList'
import { ReasonAction } from './ReviewParts'

type Panel = Schemas['QuotationPanel']
type Quotation = Schemas['QuotationView']
type Line = Schemas['QuotationLineView']

/**
 * Number boxes in the costing table. Not inputClass: its w-full let the table squeeze a box to its padding, so
 * the value was hidden and clicks hit the spin arrows. A fixed width keeps every box readable.
 */
const cellClass =
  'block h-9 w-24 min-w-24 rounded-lg border border-line-strong bg-white px-2 text-sm font-normal text-body focus:border-ink focus:outline-2 focus:outline-ink/20'

const SHOWN = ['SENT_TO_VENDORS', 'QUOTED', 'FOLLOW_UP', 'WON', 'LOST']

/**
 * The client's quotation (EP-18), staff only: the costing sheet from the chosen vendors' quotes with a margin
 * per line (ST-18.1), approval when a margin is below the threshold (D-53), sending the numbered PDF (ST-18.2),
 * revisions, follow-ups (ST-18.4) and closing the enquiry as lost (ST-18.5). Cost and vendors stay here; the
 * client sees prices only.
 */
export function QuotationPanel({ rfqId, rfqStatus, onStatusChange }: { rfqId: string; rfqStatus: string; onStatusChange: () => void }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const panel = useQuery({
    queryKey: ['rfq-quotations', rfqId],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/quotations', { params: { path: { id: rfqId } } })),
    enabled: SHOWN.includes(rfqStatus),
  })
  const update = (data: Panel, message?: string) => {
    queryClient.setQueryData(['rfq-quotations', rfqId], data)
    onStatusChange()
    setNotice(message ?? null)
  }
  const start = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/rfqs/{id}/quotations', { params: { path: { id: rfqId } } })),
    onSuccess: (data) => update(data, 'Draft started from the chosen vendors’ quotes.'),
  })
  const markLost = useMutation({
    mutationFn: async ({ reasonCode, note }: { reasonCode: string; note: string }) =>
      unwrap(
        await api.POST('/api/v1/rfqs/{id}/mark-lost', {
          params: { path: { id: rfqId } },
          body: { reasonCode, note: note || undefined },
        }),
      ),
    onSuccess: (data) => update(data, 'The enquiry is closed as lost. Invited vendors have been told.'),
  })

  if (!SHOWN.includes(rfqStatus) || panel.isPending) return null
  if (panel.isError) return <FormError message={errorMessage(panel.error)} />
  const view = panel.data
  const draft = view.quotations.find((quotation) => quotation.status === 'DRAFT' || quotation.status === 'AWAITING_APPROVAL')
  const history = view.quotations.filter((quotation) => quotation !== draft)

  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Quotation to the client</h2>
          <p className="mt-1 text-xs text-muted">
            Price = cost ÷ (1 − margin). Default margin {view.defaultMarginPercent}%; below {view.approvalBelowMarginPercent}% another
            person approves before it is sent. The client sees prices, lead times and terms only.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {view.mayPrepare && !draft && (
            <Button className="h-9 min-h-9" disabled={!view.mayStart || start.isPending} onClick={() => start.mutate()}>
              {view.quotations.some((quotation) => quotation.number) ? 'Start a revision' : 'Prepare quotation'}
            </Button>
          )}
          {view.mayMarkLost && <MarkLost panel={view} pending={markLost.isPending} error={markLost.error} onConfirm={(input) => markLost.mutate(input)} />}
        </div>
      </div>
      <Notice message={notice} />
      <FormError message={start.error ? errorMessage(start.error) : null} />
      {view.mayPrepare && !draft && !view.mayStart && view.startMissing.length > 0 && !view.lost && (
        <MissingList title="Before a quotation can be started" items={view.startMissing} />
      )}
      {view.lost && (
        <div className="rounded-lg border border-line bg-page p-3 text-sm">
          <span className="font-semibold">Lost: {view.lost.reasonName}</span>
          {view.lost.note && <span> · {view.lost.note}</span>}
          <span className="block text-xs text-muted">
            {formatDateTime(view.lost.recordedAt)}
            {view.lost.recordedByName ? ` by ${view.lost.recordedByName}` : ''}
          </span>
        </div>
      )}
      {draft && (
        <CostingSheet
          key={`${draft.id}-${draft.status}`}
          rfqId={rfqId}
          quotation={draft}
          unquoted={view.unquotedParts}
          onChange={update}
        />
      )}
      {history.length > 0 && <Versions quotations={history} />}
      {(view.mayLog || view.activities.length > 0) && <FollowUps panel={view} onChange={update} />}
    </div>
  )
}

interface LineDraft {
  lineId: string
  description: string
  materialPerUnit: string
  inspectionPerUnit: string
  marginPercent: string
  gstPercent: string
  leadTimeDays: string
}

function toDraft(line: Line): LineDraft {
  return {
    lineId: line.id,
    description: line.description,
    materialPerUnit: String(line.materialPerUnit),
    inspectionPerUnit: String(line.inspectionPerUnit),
    marginPercent: String(line.marginPercent),
    gstPercent: String(line.gstPercent),
    leadTimeDays: String(line.leadTimeDays),
  }
}

/** Live preview of a line's price as the server will compute it, rounded half up to paise. */
function previewPrice(line: Line, draft: LineDraft): number | null {
  const cost = line.vendorUnitCost + Number(draft.materialPerUnit || 0) + Number(draft.inspectionPerUnit || 0)
  const margin = Number(draft.marginPercent)
  if (!Number.isFinite(cost) || !Number.isFinite(margin) || margin >= 100) return null
  return Math.round((cost / (1 - margin / 100)) * 100) / 100
}

function CostingSheet({
  rfqId,
  quotation,
  unquoted,
  onChange,
}: {
  rfqId: string
  quotation: Quotation
  unquoted: string[]
  onChange: (data: Panel, message?: string) => void
}) {
  const [lines, setLines] = useState<LineDraft[]>(() => quotation.lines.map(toDraft))
  const [validUntil, setValidUntil] = useState(quotation.validUntil)
  const [logistics, setLogistics] = useState(String(quotation.logisticsCharge))
  const [paymentTerms, setPaymentTerms] = useState(quotation.paymentTerms ?? '')
  const [deliveryTerms, setDeliveryTerms] = useState(quotation.deliveryTerms ?? '')
  const [notes, setNotes] = useState(quotation.notes ?? '')
  const [dirty, setDirty] = useState(false)
  const path = { params: { path: { id: rfqId, quotationId: quotation.id } } }
  const editable = quotation.editable
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/rfqs/{id}/quotations/{quotationId}', {
          ...path,
          body: {
            validUntil,
            logisticsCharge: Number(logistics || 0),
            paymentTerms: paymentTerms.trim() || undefined,
            deliveryTerms: deliveryTerms.trim() || undefined,
            notes: notes.trim() || undefined,
            lines: lines.map((line) => ({
              lineId: line.lineId,
              description: line.description.trim(),
              materialPerUnit: Number(line.materialPerUnit || 0),
              inspectionPerUnit: Number(line.inspectionPerUnit || 0),
              marginPercent: Number(line.marginPercent),
              gstPercent: Number(line.gstPercent),
              leadTimeDays: Number(line.leadTimeDays),
            })),
          },
        }),
      ),
    onSuccess: (data) => {
      setDirty(false)
      onChange(data, 'Saved.')
    },
  })
  const send = useMutation({
    mutationFn: async () => {
      if (dirty) await save.mutateAsync()
      return unwrap(await api.POST('/api/v1/rfqs/{id}/quotations/{quotationId}/send', path))
    },
    onSuccess: (data) => {
      const sent = data.quotations.find((item) => item.id === quotation.id)
      onChange(
        data,
        sent?.status === 'AWAITING_APPROVAL'
          ? 'A margin is below the threshold: sent for approval.'
          : `Quotation ${sent?.number ?? ''} sent to the client with its PDF.`,
      )
    },
  })
  const discard = useMutation({
    mutationFn: async () => unwrap(await api.DELETE('/api/v1/rfqs/{id}/quotations/{quotationId}', path)),
    onSuccess: (data) => onChange(data, 'Draft discarded.'),
  })
  const approve = useMutation({
    mutationFn: async (note: string) =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/quotations/{quotationId}/approve', { ...path, body: { note: note || undefined } })),
    onSuccess: (data) => onChange(data, 'Approved and sent to the client.'),
  })
  const giveBack = useMutation({
    mutationFn: async (note: string) =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/quotations/{quotationId}/return', { ...path, body: { note } })),
    onSuccess: (data) => onChange(data, 'Returned for changes.'),
  })
  const change = (index: number, patch: Partial<LineDraft>) => {
    setLines((current) => current.map((line, at) => (at === index ? { ...line, ...patch } : line)))
    setDirty(true)
  }
  const field = (setter: (value: string) => void) => (event: { target: { value: string } }) => {
    setter(event.target.value)
    setDirty(true)
  }
  const error = save.error ?? send.error ?? discard.error ?? approve.error ?? giveBack.error

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-semibold">
          {quotation.number ?? 'New quotation'} {quotation.revision > 0 && !quotation.number ? `(revision ${quotation.revision})` : ''}
        </p>
        <StatusChip label={quotation.statusName} tone={QUOTATION_STATES[quotation.status] ?? 'neutral'} />
      </div>
      {quotation.returnedNote && quotation.status === 'DRAFT' && (
        <p className="text-sm text-[#8E1F1F]">Returned for changes: {quotation.returnedNote}</p>
      )}
      {quotation.status === 'AWAITING_APPROVAL' && (
        <p className="text-sm">
          Waiting for approval: lowest margin {quotation.lowestMarginPercent}% is below {quotation.approvalThreshold}%. Asked by{' '}
          {quotation.approvalRequestedByName ?? '—'} {quotation.approvalRequestedAt ? formatDateTime(quotation.approvalRequestedAt) : ''}.
        </p>
      )}
      {unquoted.length > 0 && <MissingList title="Left out (no vendor chosen in the Vendors panel)" items={unquoted} />}
      <div className="overflow-x-auto">
        <table className="data-table min-w-[1100px]">
          <thead>
            <tr>
              <th>Part</th>
              <th>Vendor cost / unit</th>
              <th>Material / unit</th>
              <th>Inspection / unit</th>
              <th>Margin %</th>
              <th>Price / unit</th>
              <th>Qty</th>
              <th>Amount</th>
              <th>GST %</th>
              <th>Lead time (days)</th>
            </tr>
          </thead>
          <tbody>
            {quotation.lines.map((line, index) => {
              const draft = lines[index]
              const price = editable ? previewPrice(line, draft) : line.unitPrice
              const low = Number(draft.marginPercent) < quotation.approvalThreshold
              return (
                <tr key={line.id}>
                  <td className="min-w-56">
                    <span className="font-semibold">{line.partLabel}</span> <span className="text-xs text-muted">rev {line.partRevision}</span>
                    {editable ? (
                      <input
                        className={`${inputClass} h-9 min-h-9`}
                        aria-label={`Description of ${line.partLabel}`}
                        value={draft.description}
                        onChange={(event) => change(index, { description: event.target.value })}
                      />
                    ) : (
                      <span className="block text-xs">{line.description}</span>
                    )}
                    <span className="block text-xs text-muted">
                      {line.vendorName} {line.vendorNumber ? `(${line.vendorNumber})` : ''} · quoted {line.vendorLeadTimeDays} days
                    </span>
                  </td>
                  <td className="whitespace-nowrap">{formatInr(line.vendorUnitCost)}</td>
                  {(['materialPerUnit', 'inspectionPerUnit', 'marginPercent'] as const).map((key) => (
                    <td key={key}>
                      {editable ? (
                        <input
                          type="number"
                          step="0.01"
                          min={key === 'marginPercent' ? -50 : 0}
                          className={`${cellClass} ${key === 'marginPercent' && low ? 'border-[#C2410C]' : ''}`}
                          aria-label={`${key} for ${line.partLabel}`}
                          value={draft[key]}
                          onChange={(event) => change(index, { [key]: event.target.value })}
                        />
                      ) : key === 'marginPercent' ? (
                        `${line.actualMarginPercent}%`
                      ) : (
                        formatInr(line[key])
                      )}
                      {key === 'marginPercent' && low && <span className="block text-xs text-[#C2410C]">Needs approval</span>}
                    </td>
                  ))}
                  <td className="whitespace-nowrap font-semibold">{formatInr(price)}</td>
                  <td>{line.quantity}</td>
                  <td className="whitespace-nowrap">{price == null ? '—' : formatInr(Math.round(price * line.quantity * 100) / 100)}</td>
                  {(['gstPercent', 'leadTimeDays'] as const).map((key) => (
                    <td key={key}>
                      {editable ? (
                        <input
                          type="number"
                          step={key === 'gstPercent' ? '0.01' : '1'}
                          min={key === 'gstPercent' ? 0 : 1}
                          className={cellClass}
                          aria-label={`${key} for ${line.partLabel}`}
                          value={draft[key]}
                          onChange={(event) => change(index, { [key]: event.target.value })}
                        />
                      ) : (
                        line[key]
                      )}
                    </td>
                  ))}
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
      <div className="grid gap-3 md:grid-cols-3">
        <label className="block text-[13px] font-semibold text-label">
          Valid until
          <input type="date" className={inputClass} disabled={!editable} value={validUntil} onChange={field(setValidUntil)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Packing &amp; logistics (INR, GST {quotation.logisticsGstPercent}%)
          <input type="number" step="0.01" min={0} className={inputClass} disabled={!editable} value={logistics} onChange={field(setLogistics)} />
        </label>
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 self-end text-sm">
          <dt className="text-muted">Subtotal</dt>
          <dd className="text-right">{formatInr(quotation.subtotal)}</dd>
          <dt className="text-muted">GST</dt>
          <dd className="text-right">{formatInr(quotation.gstAmount)}</dd>
          <dt className="font-semibold">Total</dt>
          <dd className="text-right font-semibold">{formatInr(quotation.total)}</dd>
          <dt className="text-muted">Cost · margin</dt>
          <dd className="text-right text-xs text-muted">
            {formatInr(quotation.costTotal)} · {quotation.marginPercent}%
          </dd>
        </dl>
      </div>
      {dirty && <p className="text-xs text-muted">Totals update when you save.</p>}
      <div className="grid gap-3 md:grid-cols-2">
        <label className="block text-[13px] font-semibold text-label">
          Payment terms
          <textarea className={`${inputClass} h-16 py-2`} disabled={!editable} value={paymentTerms} onChange={field(setPaymentTerms)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Delivery terms
          <textarea className={`${inputClass} h-16 py-2`} disabled={!editable} value={deliveryTerms} onChange={field(setDeliveryTerms)} />
        </label>
      </div>
      <label className="block text-[13px] font-semibold text-label">
        Notes for the client
        <textarea className={`${inputClass} h-16 py-2`} disabled={!editable} value={notes} onChange={field(setNotes)} />
      </label>
      <FormError message={error ? errorMessage(error) : null} />
      <div className="flex flex-wrap gap-2">
        {editable && (
          <>
            <Button variant="secondary" className="h-9 min-h-9" disabled={!dirty || save.isPending} onClick={() => save.mutate()}>
              Save
            </Button>
            <Button className="h-9 min-h-9" disabled={send.isPending || save.isPending} onClick={() => send.mutate()}>
              {quotation.approvalRequired ? 'Send for approval' : 'Send to client'}
            </Button>
          </>
        )}
        {quotation.mayDiscard && (
          <Button
            variant="secondary"
            className="h-9 min-h-9"
            disabled={discard.isPending}
            onClick={() => {
              if (window.confirm('Discard this draft quotation?')) discard.mutate()
            }}
          >
            Discard draft
          </Button>
        )}
        {quotation.mayApprove && (
          <>
            <ReasonAction
              label="Approve and send"
              prompt="Note (optional)"
              confirmLabel="Approve and send"
              variant="primary"
              required={false}
              pending={approve.isPending}
              onConfirm={(note) => approve.mutate(note)}
            />
            <ReasonAction
              label="Return for changes"
              prompt="What must change?"
              confirmLabel="Return"
              pending={giveBack.isPending}
              onConfirm={(note) => giveBack.mutate(note)}
            />
          </>
        )}
      </div>
    </div>
  )
}

function Versions({ quotations }: { quotations: Quotation[] }) {
  const [error, setError] = useState<string | null>(null)
  return (
    <div className="flex flex-col gap-2">
      <p className="text-sm font-semibold">Sent versions</p>
      <div className="overflow-x-auto">
        <table className="data-table">
          <thead>
            <tr>
              <th>Number</th>
              <th>Status</th>
              <th>Sent</th>
              <th>Valid until</th>
              <th>Total (incl. GST)</th>
              <th>Margin</th>
              <th>Client&apos;s note</th>
              <th>PDF</th>
            </tr>
          </thead>
          <tbody>
            {quotations.map((quotation) => (
              <tr key={quotation.id}>
                <td className="font-mono text-xs">{quotation.number ?? '—'}</td>
                <td>
                  <StatusChip label={quotation.expired ? 'Expired' : quotation.statusName} tone={quotation.expired ? 'danger' : QUOTATION_STATES[quotation.status] ?? 'neutral'} />
                  {quotation.approvedByName && <span className="block text-xs text-muted">Approved by {quotation.approvedByName}</span>}
                </td>
                <td className="text-xs">
                  {quotation.sentAt ? formatDateTime(quotation.sentAt) : '—'}
                  {quotation.sentByName && <span className="block text-muted">{quotation.sentByName}</span>}
                </td>
                <td>{formatDate(quotation.validUntil)}</td>
                <td className="whitespace-nowrap">{formatInr(quotation.total)}</td>
                <td>{quotation.marginPercent}%</td>
                <td className="text-xs">{quotation.decisionNote ?? ''}</td>
                <td>
                  {quotation.pdfFileId && (
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => downloadFile(quotation.pdfFileId as string).catch((cause: unknown) => setError(errorMessage(cause)))}
                    >
                      Download
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <FormError message={error} />
    </div>
  )
}

function FollowUps({ panel, onChange }: { panel: Panel; onChange: (data: Panel, message?: string) => void }) {
  const [kind, setKind] = useState('CALL')
  const [note, setNote] = useState('')
  const log = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/quote-activities', { params: { path: { id: panel.rfqId } }, body: { kind, note: note.trim() } })),
    onSuccess: (data) => {
      setNote('')
      onChange(data, 'Follow-up logged. The next one is due in 3 days.')
    },
  })
  return (
    <div className="flex flex-col gap-2">
      <p className="text-sm font-semibold">Follow-ups with the client</p>
      {panel.mayLog && (
        <div className="flex flex-col gap-2 md:flex-row md:items-end">
          <label className="block text-[13px] font-semibold text-label">
            Kind
            <select className={`${inputClass} md:w-36`} value={kind} onChange={(event) => setKind(event.target.value)}>
              {ACTIVITY_KINDS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <label className="block flex-1 text-[13px] font-semibold text-label">
            What happened
            <input className={inputClass} value={note} onChange={(event) => setNote(event.target.value)} placeholder="For example: client comparing with one other quote" />
          </label>
          <Button variant="dark" className="h-11 min-h-11" disabled={log.isPending || !note.trim()} onClick={() => log.mutate()}>
            Log
          </Button>
        </div>
      )}
      <FormError message={log.error ? errorMessage(log.error) : null} />
      {panel.activities.length === 0 ? (
        <p className="text-sm text-muted">None logged yet.</p>
      ) : (
        <ul className="flex flex-col gap-1 text-sm">
          {panel.activities.map((activity) => (
            <li key={activity.id}>
              <span className="font-semibold">{ACTIVITY_KINDS.find((option) => option.value === activity.kind)?.label ?? activity.kind}</span> ·{' '}
              {activity.note}
              <span className="block text-xs text-muted">
                {formatDateTime(activity.occurredAt)}
                {activity.recordedByName ? ` · ${activity.recordedByName}` : ''}
                {activity.quotationNumber ? ` · ${activity.quotationNumber}` : ''}
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function MarkLost({
  panel,
  pending,
  error,
  onConfirm,
}: {
  panel: Panel
  pending: boolean
  error: unknown
  onConfirm: (input: { reasonCode: string; note: string }) => void
}) {
  const [open, setOpen] = useState(false)
  const [reasonCode, setReasonCode] = useState(panel.lostReasons[0]?.code ?? '')
  const [note, setNote] = useState('')
  if (!open) {
    return (
      <Button variant="secondary" className="h-9 min-h-9" onClick={() => setOpen(true)}>
        Mark lost
      </Button>
    )
  }
  return (
    <div className="flex w-full flex-col gap-2 rounded-lg border border-line bg-page p-3 md:w-96">
      <label className="block text-[13px] font-semibold text-label">
        Why was it lost?
        <select className={inputClass} value={reasonCode} onChange={(event) => setReasonCode(event.target.value)}>
          {panel.lostReasons.map((reason) => (
            <option key={reason.code} value={reason.code}>
              {reason.name}
            </option>
          ))}
        </select>
      </label>
      <label className="block text-[13px] font-semibold text-label">
        Note (optional)
        <textarea className={`${inputClass} h-16 py-2`} value={note} onChange={(event) => setNote(event.target.value)} />
      </label>
      <FormError message={error ? errorMessage(error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" className="h-9 min-h-9" disabled={pending || !reasonCode} onClick={() => onConfirm({ reasonCode, note: note.trim() })}>
          Mark lost
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={() => setOpen(false)}>
          Cancel
        </Button>
      </div>
    </div>
  )
}
