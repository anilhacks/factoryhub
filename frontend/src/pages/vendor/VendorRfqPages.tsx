import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { formatInr, INVITE_STATES, VENDOR_FEASIBILITY } from '../../lib/rfqs'
import { formatDateTime, formatSize } from '../../lib/statuses'
import { saveBlob } from '../../lib/upload'
import { ReasonAction } from '../backoffice/ReviewParts'

type Detail = Schemas['VendorRfqDetail']
type Part = Schemas['VendorRfqPart']
type LineInput = Schemas['VendorQuoteLineInput']

/** The vendor's RFQs by factoryHub Ref No. (ST-17.3): no client name or data anywhere (FR-CF-01). */
export function VendorRfqsPage() {
  const rfqs = useQuery({
    queryKey: ['vendor-rfqs'],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-rfqs')),
  })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">RFQs to quote</h1>
        <p className="page-sub">RFQs factoryHub has sent you, newest first. Each is known only by its factoryHub Ref No.</p>
      </div>
      <div className="card overflow-x-auto p-0">
        {rfqs.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {rfqs.isError && (
          <div className="p-5">
            <FormError message={errorMessage(rfqs.error)} />
          </div>
        )}
        {rfqs.data && rfqs.data.length === 0 && <p className="p-5 text-sm text-muted">No RFQs yet.</p>}
        {rfqs.data && rfqs.data.length > 0 && (
          <table className="data-table min-w-[720px]">
            <thead>
              <tr>
                <th scope="col">Ref No.</th>
                <th scope="col">Parts</th>
                <th scope="col">Status</th>
                <th scope="col">Quote due</th>
                <th scope="col">Received</th>
              </tr>
            </thead>
            <tbody>
              {rfqs.data.map((rfq) => (
                <tr key={rfq.refNo}>
                  <td>
                    <Link to={rfq.refNo} className="font-semibold underline">
                      {rfq.refNo}
                    </Link>
                  </td>
                  <td>{rfq.partCount}</td>
                  <td>
                    <StatusChip label={INVITE_STATES[rfq.status]?.label ?? rfq.status} tone={INVITE_STATES[rfq.status]?.tone ?? 'neutral'} />
                    {rfq.outdated && <span className="block text-xs text-[#8E1F1F]">Drawings being updated</span>}
                  </td>
                  <td>{formatDateTime(rfq.dueAt)}</td>
                  <td>{formatDateTime(rfq.invitedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/** One RFQ: parts, anonymised drawings (watermarked downloads, ST-15.5) and the quote (ST-17.4). */
export function VendorRfqPage() {
  const { refNo = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['vendor-rfq', refNo],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-rfqs/{refNo}', { params: { path: { refNo } } })),
  })
  const update = (data: Detail, message: string) => {
    queryClient.setQueryData(['vendor-rfq', refNo], data)
    void queryClient.invalidateQueries({ queryKey: ['vendor-rfqs'] })
    setNotice(message)
  }
  const decline = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/vendor-rfqs/{refNo}/decline', { params: { path: { refNo } }, body: { reason } })),
    onSuccess: (data) => update(data, 'You declined this RFQ. factoryHub has been told.'),
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const rfq = detail.data

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <Link to=".." relative="path" className="text-sm text-muted hover:underline">
            ← RFQs to quote
          </Link>
          <h1 className="page-title mt-1">{rfq.refNo}</h1>
          <p className="page-sub">
            Received {formatDateTime(rfq.invitedAt)} · quote due by {formatDateTime(rfq.dueAt)}
          </p>
        </div>
        <StatusChip label={INVITE_STATES[rfq.status]?.label ?? rfq.status} tone={INVITE_STATES[rfq.status]?.tone ?? 'neutral'} />
      </div>
      <Notice message={notice} />
      {rfq.outdated && (
        <div className="rounded-lg border border-[#C9862B] bg-[#FBEFE0] p-4 text-sm">
          {rfq.outdatedNote ?? 'A part has changed'}. factoryHub will send updated drawings; check them before you finalise your quote.
        </div>
      )}
      {rfq.instructions && (
        <div className="card">
          <h2 className="section-title">Instructions from factoryHub</h2>
          <p className="mt-2 whitespace-pre-wrap text-sm">{rfq.instructions}</p>
        </div>
      )}
      <div className="card flex flex-col gap-4">
        <div>
          <h2 className="section-title">Parts and drawings</h2>
          <p className="mt-1 text-xs text-muted">
            Drawings are confidential and issued to your company only. PDF and image downloads carry your Vendor ID and the time; every download
            is logged.
          </p>
        </div>
        {!rfq.drawingsAvailable && rfq.status !== 'CLOSED' && rfq.status !== 'DECLINED' && (
          <p className="text-sm text-muted">factoryHub is preparing updated drawings. They will appear here.</p>
        )}
        {rfq.parts.map((part) => (
          <PartCard key={part.partId} refNo={rfq.refNo} part={part} />
        ))}
      </div>
      <QuoteCard rfq={rfq} onSaved={(data) => update(data, 'Quote saved. You can change it until the due date.')} />
      {rfq.mayDecline && (
        <div>
          <ReasonAction
            label="Decline this RFQ"
            prompt="Why can you not quote? factoryHub will see this."
            confirmLabel="Decline"
            pending={decline.isPending}
            error={decline.error ? errorMessage(decline.error) : null}
            onConfirm={(reason) => decline.mutate(reason)}
          />
        </div>
      )}
      {rfq.declinedReason && <p className="text-sm text-muted">You declined: {rfq.declinedReason}</p>}
    </section>
  )
}

function PartCard({ refNo, part }: { refNo: string; part: Part }) {
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  async function fetchFile(fileId: string, fileName: string, view: boolean) {
    setError(null)
    setBusy(fileId)
    try {
      const blob = unwrap(
        await api.GET('/api/v1/vendor-rfqs/{refNo}/files/{fileId}', {
          params: { path: { refNo, fileId }, query: { inline: view } },
          parseAs: 'blob',
        }),
      ) as Blob
      if (view) {
        const url = URL.createObjectURL(blob)
        window.open(url, '_blank', 'noopener')
        setTimeout(() => URL.revokeObjectURL(url), 60_000)
      } else {
        saveBlob(blob, fileName)
      }
    } catch (failure) {
      setError(errorMessage(failure))
    } finally {
      setBusy(null)
    }
  }
  return (
    <div className="rounded-lg border border-line p-4">
      <p className="text-sm font-semibold">
        {part.label} <span className="font-normal text-muted">revision {part.revision}</span>
      </p>
      {part.description && <p className="mt-1 text-sm">{part.description}</p>}
      <p className="mt-1 text-xs text-muted">
        Quantity {part.quantity ?? '—'} · material {part.material ?? '—'} · tolerance {part.tolerance ?? '—'}
      </p>
      {part.files.length > 0 && (
        <ul className="mt-2 flex flex-col gap-1 text-sm">
          {part.files.map((file) => (
            <li key={file.fileId} className="flex flex-wrap items-center gap-3">
              <span>{file.fileName}</span>
              <span className="text-xs text-muted">
                {formatSize(file.sizeBytes)}
                {file.watermarked ? ' · watermarked' : ''}
              </span>
              {file.watermarked && (
                <button
                  type="button"
                  className="cursor-pointer text-xs font-semibold underline"
                  disabled={busy === file.fileId}
                  onClick={() => void fetchFile(file.fileId, file.fileName, true)}
                >
                  View
                </button>
              )}
              <button
                type="button"
                className="cursor-pointer text-xs font-semibold underline"
                disabled={busy === file.fileId}
                onClick={() => void fetchFile(file.fileId, file.fileName, false)}
              >
                Download
              </button>
            </li>
          ))}
        </ul>
      )}
      <FormError message={error} />
    </div>
  )
}

/** Price per unit in INR excluding GST and lead time in days, per part; editable until the due date (D-49). */
function QuoteCard({ rfq, onSaved }: { rfq: Detail; onSaved: (data: Detail) => void }) {
  const initial = (): LineInput[] =>
    rfq.parts.map((part) => {
      const line = rfq.quote?.lines.find((item) => item.partId === part.partId)
      return {
        partId: part.partId,
        feasibility: line?.feasibility ?? 'CAN_MAKE',
        unitPrice: line?.unitPrice ?? undefined,
        leadTimeDays: line?.leadTimeDays ?? undefined,
        remarks: line?.remarks ?? undefined,
      }
    })
  const [editing, setEditing] = useState(false)
  const [lines, setLines] = useState<LineInput[]>(initial)
  const [remarks, setRemarks] = useState(rfq.quote?.remarks ?? '')
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/vendor-rfqs/{refNo}/quote', {
          params: { path: { refNo: rfq.refNo } },
          body: {
            remarks: remarks.trim() || undefined,
            lines: lines.map((line) =>
              line.feasibility === 'CANNOT_MAKE'
                ? { partId: line.partId, feasibility: line.feasibility, remarks: line.remarks?.trim() || undefined }
                : { ...line, remarks: line.remarks?.trim() || undefined },
            ),
          },
        }),
      ),
    onSuccess: (data) => {
      setEditing(false)
      onSaved(data)
    },
  })
  const setLine = (index: number, change: Partial<LineInput>) =>
    setLines((current) => current.map((line, position) => (position === index ? { ...line, ...change } : line)))
  const label = (partId: string) => rfq.parts.find((part) => part.partId === partId)?.label ?? ''

  if (!editing) {
    return (
      <div className="card flex flex-col gap-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="section-title">Your quote</h2>
            <p className="mt-1 text-xs text-muted">
              {rfq.quote
                ? `Submitted ${formatDateTime(rfq.quote.submittedAt)}${rfq.quote.edition > 1 ? `, changed ${rfq.quote.edition - 1}×` : ''}.`
                : 'Not quoted yet.'}{' '}
              Prices per unit in INR, excluding GST.
            </p>
          </div>
          {rfq.editable && (
            <Button
              onClick={() => {
                setLines(initial())
                setRemarks(rfq.quote?.remarks ?? '')
                setEditing(true)
              }}
            >
              {rfq.quote ? 'Change quote' : 'Quote'}
            </Button>
          )}
        </div>
        {rfq.quote && (
          <div className="overflow-x-auto">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Part</th>
                  <th scope="col">Can you make it?</th>
                  <th scope="col">Price per unit</th>
                  <th scope="col">Lead time</th>
                  <th scope="col">Remarks</th>
                </tr>
              </thead>
              <tbody>
                {rfq.quote.lines.map((line) => (
                  <tr key={line.partId}>
                    <td>
                      {label(line.partId)}
                      {line.outdated && <span className="block text-xs text-[#8E1F1F]">Quoted on revision {line.partRevision}</span>}
                    </td>
                    <td>{VENDOR_FEASIBILITY[line.feasibility]?.label ?? line.feasibility}</td>
                    <td>{formatInr(line.unitPrice)}</td>
                    <td>{line.leadTimeDays != null ? `${line.leadTimeDays} days` : '—'}</td>
                    <td className="text-xs">{line.remarks ?? ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            {rfq.quote.remarks && <p className="mt-2 text-sm">{rfq.quote.remarks}</p>}
          </div>
        )}
      </div>
    )
  }

  return (
    <div className="card flex flex-col gap-4">
      <h2 className="section-title">{rfq.quote ? 'Change your quote' : 'Your quote'}</h2>
      {lines.map((line, index) => (
        <div key={line.partId} className="grid gap-3 rounded-lg border border-line p-3 md:grid-cols-[6rem_14rem_10rem_8rem_1fr]">
          <p className="self-center text-sm font-semibold">{label(line.partId)}</p>
          <label className="block text-[13px] font-semibold text-label">
            Can you make it?
            <select className={inputClass} value={line.feasibility} onChange={(event) => setLine(index, { feasibility: event.target.value })}>
              {Object.entries(VENDOR_FEASIBILITY).map(([value, meta]) => (
                <option key={value} value={value}>
                  {meta.label}
                </option>
              ))}
            </select>
          </label>
          {line.feasibility !== 'CANNOT_MAKE' ? (
            <>
              <label className="block text-[13px] font-semibold text-label">
                Price per unit (₹, excl. GST)
                <input
                  className={inputClass}
                  type="number"
                  min="0.01"
                  step="0.01"
                  value={line.unitPrice ?? ''}
                  onChange={(event) => setLine(index, { unitPrice: event.target.value === '' ? undefined : Number(event.target.value) })}
                />
              </label>
              <label className="block text-[13px] font-semibold text-label">
                Lead time (days)
                <input
                  className={inputClass}
                  type="number"
                  min="1"
                  step="1"
                  value={line.leadTimeDays ?? ''}
                  onChange={(event) => setLine(index, { leadTimeDays: event.target.value === '' ? undefined : Number(event.target.value) })}
                />
              </label>
            </>
          ) : (
            <span className="col-span-2" />
          )}
          <label className="block text-[13px] font-semibold text-label">
            Remarks
            <input className={inputClass} maxLength={1000} value={line.remarks ?? ''} onChange={(event) => setLine(index, { remarks: event.target.value })} />
          </label>
        </div>
      ))}
      <label className="block text-[13px] font-semibold text-label">
        Remarks on the whole quote (optional)
        <textarea className={`${inputClass} h-20 py-2`} maxLength={2000} value={remarks} onChange={(event) => setRemarks(event.target.value)} />
      </label>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" disabled={save.isPending} onClick={() => save.mutate()}>
          Submit quote
        </Button>
        <Button variant="secondary" onClick={() => setEditing(false)}>
          Cancel
        </Button>
      </div>
    </div>
  )
}
