import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { todayInIndia } from '../../lib/orders'
import {
  DISPOSITIONS,
  documentKindLabel,
  HOLD_POINTS,
  LOCATIONS,
  locationLabel,
  QC_DOCUMENT_KINDS,
  type HoldPointCode,
  type LocationCode,
  type QcDocumentKind,
} from '../../lib/quality'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { downloadFile, uploadFile } from '../../lib/upload'
import { MissingList } from '../shared/MissingList'
import { MeasurementTable, QapSummary, QualityChip } from '../shared/QualityParts'
import { ReasonAction } from './ReviewParts'

type StaffQuality = Schemas['StaffQuality']
type Qap = Schemas['QapView']
type Inspection = Schemas['InspectionView']
type Ncr = Schemas['NcrView']
type QcDocument = Schemas['QcDocumentView']

/** The Quality queue (ST-22.3): inspections to schedule and to record, oldest first. */
export function InspectionsPage() {
  const [all, setAll] = useState(false)
  const queue = useQuery({
    queryKey: ['inspections', all],
    queryFn: async () => unwrap(await api.GET('/api/v1/inspections', { params: { query: { all } } })),
  })
  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="page-title">Inspections</h1>
          <p className="page-sub">
            Hold-point inspections opened when a vendor reaches a hold point. At the eFactory Hub unless a reason is recorded. A failed
            inspection stays here until its NCR is decided on the order (rework or reject opens a re-inspection).
          </p>
        </div>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={all} onChange={(event) => setAll(event.target.checked)} />
          Show finished inspections too
        </label>
      </div>
      <div className="table-wrap">
        {queue.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {queue.isError && (
          <div className="p-5">
            <FormError message={errorMessage(queue.error)} />
          </div>
        )}
        {queue.data && queue.data.length === 0 && <p className="p-5 text-sm text-muted">No inspections waiting.</p>}
        {queue.data && queue.data.length > 0 && (
          <table className="data-table min-w-[900px]">
            <thead>
              <tr>
                <th scope="col">Order</th>
                <th scope="col">Vendor PO</th>
                <th scope="col">Hold point</th>
                <th scope="col">Status</th>
                <th scope="col">Where</th>
                <th scope="col">When</th>
                <th scope="col">Inspector</th>
              </tr>
            </thead>
            <tbody>
              {queue.data.map((row) => (
                <tr key={row.id}>
                  <td className="font-mono text-xs">
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={`/backoffice/orders/${row.orderId}`}>
                      {row.orderNumber ?? 'Order'}
                    </Link>
                  </td>
                  <td>
                    <span className="font-mono text-xs">{row.poNumber}</span>
                    <span className="block text-xs text-muted">{row.vendorName}</span>
                  </td>
                  <td>
                    {row.holdPointLabel}
                    {row.attempt > 1 && <span className="block text-xs text-muted">Re-inspection {row.attempt}</span>}
                  </td>
                  <td>
                    <QualityChip status={row.status} />
                    {row.ncrNumber && (
                      <Link
                        className="mt-1 block text-xs font-semibold text-[#8E1F1F] underline-offset-2 hover:underline"
                        to={`/backoffice/orders/${row.orderId}`}
                      >
                        {row.ncrNumber}:{' '}
                        {row.ncrStatus === 'AWAITING_CLIENT' ? 'waiting for the client’s concession' : 'choose a disposition on the order'}
                      </Link>
                    )}
                  </td>
                  <td>{locationLabel(row.location)}</td>
                  <td className="whitespace-nowrap">{row.scheduledOn ? formatDate(row.scheduledOn) : '—'}</td>
                  <td>{row.inspectorName ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/** QAP, inspections, NCRs and QC documents of an order (EP-22), on the back-office order page. */
export function QualitySection({ orderId }: { orderId: string }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const quality = useQuery({
    queryKey: ['order-quality', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/quality', { params: { path: { orderId } } })),
  })
  if (quality.isPending) return null
  if (quality.isError) return <FormError message={errorMessage(quality.error)} />
  const data = quality.data
  const done = (next: StaffQuality, message: string) => {
    queryClient.setQueryData(['order-quality', orderId], next)
    void queryClient.invalidateQueries({ queryKey: ['inspections'] })
    void queryClient.invalidateQueries({ queryKey: ['order-production', orderId] })
    setNotice(message)
  }
  return (
    <div className="card flex flex-col gap-5">
      <div>
        <h2 className="section-title">Quality</h2>
        <p className="mt-1 text-xs text-muted">
          The client approves the QAP before the first hold point. Each hold point is inspected per vendor PO; the next production stage waits
          until it is cleared. The client sees results and QC documents, never the vendor.
        </p>
      </div>
      <Notice message={notice} />
      <QapCard orderId={orderId} data={data} onDone={done} />
      {data.qap?.status === 'APPROVED' || data.inspections.length > 0 ? <InspectionList data={data} onDone={done} /> : null}
      {data.ncrs.length > 0 && <NcrList data={data} onDone={done} />}
      {data.qap?.status === 'APPROVED' && <DocumentsCard orderId={orderId} data={data} onDone={done} />}
    </div>
  )
}

// ---- QAP --------------------------------------------------------------------------------------------------

function QapCard({ orderId, data, onDone }: { orderId: string; data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  const [editing, setEditing] = useState(false)
  const qap = data.qap
  const send = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/orders/{orderId}/quality/qap/send', { params: { path: { orderId } } })),
    onSuccess: (next) => onDone(next, 'QAP sent to the client for approval.'),
  })
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-semibold">
          QAP {qap ? `revision ${qap.revision}` : ''} {qap && <QualityChip status={qap.status} />}
        </p>
        {data.mayManage && !editing && qap?.status !== 'SENT' && (
          <div className="flex gap-2">
            <Button className="h-9 min-h-9" onClick={() => setEditing(true)}>
              {qap ? 'Change QAP' : 'Write QAP'}
            </Button>
            {qap && (qap.status === 'DRAFT' || qap.status === 'RETURNED') && (
              <Button variant="primary" className="h-9 min-h-9" disabled={send.isPending} onClick={() => send.mutate()}>
                Send to the client
              </Button>
            )}
          </div>
        )}
      </div>
      <FormError message={send.error ? errorMessage(send.error) : null} />
      {qap?.status === 'RETURNED' && qap.clientComment && (
        <p className="rounded-lg border border-[#F1DFA6] bg-[#FFF4D6] px-3 py-2 text-sm">Client’s comment: {qap.clientComment}</p>
      )}
      {qap?.status === 'APPROVED' && <p className="text-xs text-muted">Approved by the client {qap.decidedAt ? formatDateTime(qap.decidedAt) : ''}. A change starts a new revision.</p>}
      {!qap && !editing && <p className="text-sm text-muted">No QAP yet. Vendors cannot report hold-point stages until the client approves one.</p>}
      {editing ? (
        <QapEditor
          orderId={orderId}
          qap={qap ?? undefined}
          onCancel={() => setEditing(false)}
          onSaved={(next) => {
            setEditing(false)
            onDone(next, 'QAP saved. Send it to the client when it is ready.')
          }}
        />
      ) : (
        qap && <QapSummary qap={qap} showReasons />
      )}
    </div>
  )
}

interface PointDraft {
  kind: HoldPointCode
  criteria: string
  location: LocationCode
  locationReason: string
  tpiaName: string
}

interface CtqDraft {
  key: number
  holdPoint: HoldPointCode
  name: string
  specification: string
  lowerLimit: string
  upperLimit: string
  unit: string
  method: string
}

let ctqKey = 0

function emptyCtq(holdPoint: HoldPointCode): CtqDraft {
  ctqKey += 1
  return { key: ctqKey, holdPoint, name: '', specification: '', lowerLimit: '', upperLimit: '', unit: '', method: '' }
}

function QapEditor({ orderId, qap, onCancel, onSaved }: { orderId: string; qap?: Qap; onCancel: () => void; onSaved: (next: StaffQuality) => void }) {
  const [notes, setNotes] = useState(qap?.notes ?? '')
  const [points, setPoints] = useState<PointDraft[]>(
    qap
      ? qap.holdPoints.map((point) => ({
          kind: point.kind,
          criteria: point.criteria,
          location: point.location,
          locationReason: point.locationReason ?? '',
          tpiaName: point.tpiaName ?? '',
        }))
      : [{ kind: 'FINAL', criteria: '', location: 'HUB', locationReason: '', tpiaName: '' }],
  )
  const [ctqs, setCtqs] = useState<CtqDraft[]>(
    qap
      ? qap.ctqs.map((ctq) => ({
          ...emptyCtq(ctq.holdPoint),
          name: ctq.name,
          specification: ctq.specification ?? '',
          lowerLimit: ctq.lowerLimit?.toString() ?? '',
          upperLimit: ctq.upperLimit?.toString() ?? '',
          unit: ctq.unit ?? '',
          method: ctq.method ?? '',
        }))
      : [emptyCtq('FINAL')],
  )
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/orders/{orderId}/quality/qap', {
          params: { path: { orderId } },
          body: {
            notes: notes.trim() || undefined,
            holdPoints: points.map((point) => ({
              kind: point.kind,
              criteria: point.criteria,
              location: point.location,
              locationReason: point.locationReason.trim() || undefined,
              tpiaName: point.tpiaName.trim() || undefined,
            })),
            ctqs: ctqs.map((ctq) => ({
              holdPoint: ctq.holdPoint,
              name: ctq.name,
              specification: ctq.specification.trim() || undefined,
              lowerLimit: ctq.lowerLimit === '' ? undefined : Number(ctq.lowerLimit),
              upperLimit: ctq.upperLimit === '' ? undefined : Number(ctq.upperLimit),
              unit: ctq.unit.trim() || undefined,
              method: ctq.method.trim() || undefined,
            })),
          },
        }),
      ),
    onSuccess: onSaved,
  })
  const setPoint = (index: number, change: Partial<PointDraft>) =>
    setPoints((current) => current.map((point, i) => (i === index ? { ...point, ...change } : point)))
  const setCtq = (key: number, change: Partial<CtqDraft>) => setCtqs((current) => current.map((ctq) => (ctq.key === key ? { ...ctq, ...change } : ctq)))
  const unused = HOLD_POINTS.filter((option) => !points.some((point) => point.kind === option.value))

  return (
    <form
      className="flex flex-col gap-4"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <label className="block text-[13px] font-semibold text-label">
        Notes (optional)
        <textarea className={`${inputClass} h-16 py-2`} maxLength={4000} value={notes} onChange={(event) => setNotes(event.target.value)} />
      </label>
      {points.map((point, index) => (
        <fieldset key={point.kind} className="flex flex-col gap-3 rounded-lg border border-line bg-page p-3">
          <legend className="px-1 text-sm font-semibold">{HOLD_POINTS.find((option) => option.value === point.kind)?.label} hold point</legend>
          <label className="block text-[13px] font-semibold text-label">
            Inspection criteria
            <textarea
              className={`${inputClass} h-14 py-2`}
              required
              value={point.criteria}
              onChange={(event) => setPoint(index, { criteria: event.target.value })}
            />
          </label>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="block text-[13px] font-semibold text-label">
              Where
              <select className={inputClass} value={point.location} onChange={(event) => setPoint(index, { location: event.target.value as LocationCode })}>
                {LOCATIONS.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </label>
            {point.location === 'TPIA' && (
              <label className="block text-[13px] font-semibold text-label">
                Agency
                <input className={inputClass} required value={point.tpiaName} onChange={(event) => setPoint(index, { tpiaName: event.target.value })} />
              </label>
            )}
            {point.location === 'PRODUCTION_SITE' && (
              <label className="block text-[13px] font-semibold text-label">
                Why not at the Hub (FR-CF-04)
                <input
                  className={inputClass}
                  required
                  value={point.locationReason}
                  onChange={(event) => setPoint(index, { locationReason: event.target.value })}
                />
              </label>
            )}
          </div>
          <p className="text-[13px] font-semibold text-label">CTQ parameters</p>
          {ctqs
            .filter((ctq) => ctq.holdPoint === point.kind)
            .map((ctq) => (
              <div key={ctq.key} className="grid gap-2 sm:grid-cols-[2fr_2fr_1fr_1fr_80px_1.5fr_auto]">
                <input className={inputClass} required placeholder="Parameter" aria-label="Parameter" value={ctq.name} onChange={(event) => setCtq(ctq.key, { name: event.target.value })} />
                <input
                  className={inputClass}
                  placeholder="Specification"
                  aria-label="Specification"
                  value={ctq.specification}
                  onChange={(event) => setCtq(ctq.key, { specification: event.target.value })}
                />
                <input
                  className={inputClass}
                  type="number"
                  step="any"
                  placeholder="Min"
                  aria-label="Lower limit"
                  value={ctq.lowerLimit}
                  onChange={(event) => setCtq(ctq.key, { lowerLimit: event.target.value })}
                />
                <input
                  className={inputClass}
                  type="number"
                  step="any"
                  placeholder="Max"
                  aria-label="Upper limit"
                  value={ctq.upperLimit}
                  onChange={(event) => setCtq(ctq.key, { upperLimit: event.target.value })}
                />
                <input className={inputClass} placeholder="Unit" aria-label="Unit" value={ctq.unit} onChange={(event) => setCtq(ctq.key, { unit: event.target.value })} />
                <input className={inputClass} placeholder="Method" aria-label="Method" value={ctq.method} onChange={(event) => setCtq(ctq.key, { method: event.target.value })} />
                <Button
                  variant="secondary"
                  className="mt-1.5 h-[42px] min-h-[42px]"
                  aria-label="Remove parameter"
                  onClick={() => setCtqs((current) => current.filter((row) => row.key !== ctq.key))}
                >
                  ✕
                </Button>
              </div>
            ))}
          <p className="text-xs text-muted">Leave min and max empty for a parameter the inspector judges (visual, fit).</p>
          <div className="flex gap-2">
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => setCtqs((current) => [...current, emptyCtq(point.kind)])}>
              Add parameter
            </Button>
            {points.length > 1 && (
              <Button
                variant="secondary"
                className="h-9 min-h-9"
                onClick={() => {
                  setPoints((current) => current.filter((_, i) => i !== index))
                  setCtqs((current) => current.filter((ctq) => ctq.holdPoint !== point.kind))
                }}
              >
                Remove hold point
              </Button>
            )}
          </div>
        </fieldset>
      ))}
      {unused.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {unused.map((option) => (
            <Button
              key={option.value}
              variant="secondary"
              className="h-9 min-h-9"
              onClick={() => {
                setPoints((current) =>
                  [...current, { kind: option.value, criteria: '', location: 'HUB' as LocationCode, locationReason: '', tpiaName: '' }].sort(
                    (a, b) => HOLD_POINTS.findIndex((x) => x.value === a.kind) - HOLD_POINTS.findIndex((x) => x.value === b.kind),
                  ),
                )
                setCtqs((current) => [...current, emptyCtq(option.value)])
              }}
            >
              Add {option.label.toLowerCase()} hold point
            </Button>
          ))}
        </div>
      )}
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={save.isPending}>
          Save QAP
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

// ---- Inspections --------------------------------------------------------------------------------------------

function InspectionList({ data, onDone }: { data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  return (
    <div className="flex flex-col gap-3">
      <h3 className="text-sm font-semibold">Inspections</h3>
      {data.inspections.length === 0 && <p className="text-sm text-muted">None yet. One opens when a vendor reaches a hold point of the QAP.</p>}
      {data.inspections.map((inspection) => (
        <InspectionCard key={inspection.id} inspection={inspection} data={data} onDone={onDone} />
      ))}
      {data.mayManage && data.qap?.status === 'APPROVED' && <OpenInspectionForm data={data} onDone={onDone} />}
    </div>
  )
}

function InspectionCard({ inspection, data, onDone }: { inspection: Inspection; data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line p-4">
      <p className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-semibold">{inspection.holdPointLabel}</span>
        {inspection.attempt > 1 && <span className="text-muted">re-inspection {inspection.attempt}</span>}·
        <span className="font-mono">{inspection.poNumber}</span> · {inspection.vendorName}
        <QualityChip status={inspection.status} />
      </p>
      <p className="text-xs text-muted">
        {locationLabel(inspection.location, inspection.tpiaName)}
        {inspection.locationReason ? ` (${inspection.locationReason})` : ''}
        {inspection.scheduledOn ? ` · ${formatDate(inspection.scheduledOn)}` : ''}
        {inspection.inspectorName ? ` · ${inspection.inspectorName}` : ''}
        {inspection.inspectedAt ? ` · recorded ${formatDateTime(inspection.inspectedAt)} by ${inspection.inspectedByName ?? '—'}` : ''}
      </p>
      {inspection.resultNote && <p className="text-sm">{inspection.resultNote}</p>}
      <MeasurementTable rows={inspection.measurements} />
      {inspection.evidence.length > 0 && (
        <p className="flex flex-wrap gap-3 text-sm">
          {inspection.evidence.map((file) => (
            <button key={file.fileId} type="button" className="text-ink underline" onClick={() => void downloadFile(file.fileId)}>
              {file.fileName}
            </button>
          ))}
        </p>
      )}
      {data.mayManage && (inspection.status === 'REQUESTED' || inspection.status === 'SCHEDULED') && <ScheduleForm inspection={inspection} onDone={onDone} />}
      {data.mayManage && inspection.status === 'SCHEDULED' && data.qap && <ResultsForm inspection={inspection} qap={data.qap} onDone={onDone} />}
    </div>
  )
}

function ScheduleForm({ inspection, onDone }: { inspection: Inspection; onDone: (next: StaffQuality, message: string) => void }) {
  const [open, setOpen] = useState(inspection.status === 'REQUESTED')
  const [location, setLocation] = useState<LocationCode>(inspection.location)
  const [reason, setReason] = useState(inspection.locationReason ?? '')
  const [tpia, setTpia] = useState(inspection.tpiaName ?? '')
  const [date, setDate] = useState(inspection.scheduledOn ?? todayInIndia())
  const [inspectorId, setInspectorId] = useState(inspection.inspectorId ?? '')
  const inspectors = useQuery({
    queryKey: ['inspectors'],
    queryFn: async () => unwrap(await api.GET('/api/v1/inspections/inspectors')),
    enabled: open,
  })
  const schedule = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/inspections/{id}/schedule', {
          params: { path: { id: inspection.id } },
          body: { location, locationReason: reason.trim() || undefined, tpiaName: tpia.trim() || undefined, scheduledOn: date, inspectorId },
        }),
      ),
    onSuccess: (next) => {
      setOpen(false)
      onDone(next, 'Inspection scheduled. The vendor has been told.')
    },
  })
  if (!open) {
    return (
      <div>
        <Button variant="secondary" className="h-9 min-h-9" onClick={() => setOpen(true)}>
          Reschedule
        </Button>
      </div>
    )
  }
  return (
    <form
      className="grid gap-3 rounded-lg border border-line bg-page p-3 sm:grid-cols-2"
      onSubmit={(event) => {
        event.preventDefault()
        schedule.mutate()
      }}
    >
      <label className="block text-[13px] font-semibold text-label">
        Where
        <select className={inputClass} value={location} onChange={(event) => setLocation(event.target.value as LocationCode)}>
          {LOCATIONS.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
      </label>
      {location === 'PRODUCTION_SITE' && (
        <label className="block text-[13px] font-semibold text-label">
          Why not at the Hub
          <input className={inputClass} required value={reason} onChange={(event) => setReason(event.target.value)} />
        </label>
      )}
      {location === 'TPIA' && (
        <label className="block text-[13px] font-semibold text-label">
          Agency
          <input className={inputClass} required value={tpia} onChange={(event) => setTpia(event.target.value)} />
        </label>
      )}
      <label className="block text-[13px] font-semibold text-label">
        Date
        <input type="date" className={inputClass} required min={todayInIndia()} value={date} onChange={(event) => setDate(event.target.value)} />
      </label>
      <label className="block text-[13px] font-semibold text-label">
        Inspector
        <select className={inputClass} required value={inspectorId} onChange={(event) => setInspectorId(event.target.value)}>
          <option value="">Choose…</option>
          {inspectors.data?.map((person) => (
            <option key={person.userId} value={person.userId}>
              {person.name}
            </option>
          ))}
        </select>
      </label>
      <div className="sm:col-span-2">
        <FormError message={schedule.error ? errorMessage(schedule.error) : null} />
      </div>
      <div className="flex gap-2 sm:col-span-2">
        <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={schedule.isPending}>
          Schedule
        </Button>
        {inspection.status === 'SCHEDULED' && (
          <Button variant="secondary" className="h-9 min-h-9" onClick={() => setOpen(false)}>
            Cancel
          </Button>
        )}
      </div>
    </form>
  )
}

function ResultsForm({ inspection, qap, onDone }: { inspection: Inspection; qap: Qap; onDone: (next: StaffQuality, message: string) => void }) {
  const ctqs = qap.ctqs.filter((ctq) => ctq.holdPoint === inspection.holdPoint)
  const [values, setValues] = useState<Record<string, string>>({})
  const [judged, setJudged] = useState<Record<string, '' | 'yes' | 'no'>>({})
  const [notes, setNotes] = useState<Record<string, string>>({})
  const [note, setNote] = useState('')
  const [files, setFiles] = useState<File[]>([])
  const record = useMutation({
    mutationFn: async () => {
      const fileIds: string[] = []
      for (const file of files) fileIds.push((await uploadFile(file, 'INSPECTION_EVIDENCE', () => {})).id)
      return unwrap(
        await api.POST('/api/v1/inspections/{id}/results', {
          params: { path: { id: inspection.id } },
          body: {
            note: note.trim() || undefined,
            fileIds,
            measurements: ctqs.map((ctq) => ({
              ctqParameterId: ctq.id,
              value: values[ctq.id] ? Number(values[ctq.id]) : undefined,
              conforming: judged[ctq.id] ? judged[ctq.id] === 'yes' : undefined,
              note: notes[ctq.id]?.trim() || undefined,
            })),
          },
        }),
      )
    },
    onSuccess: (next) => {
      const recorded = next.inspections.find((row) => row.id === inspection.id)
      onDone(next, recorded?.status === 'PASSED' ? 'Inspection passed. The vendor can go on.' : 'Inspection failed: an NCR is open below.')
    },
  })
  return (
    <form
      className="flex flex-col gap-3 rounded-lg border border-line bg-page p-3"
      onSubmit={(event) => {
        event.preventDefault()
        record.mutate()
      }}
    >
      <p className="text-sm font-semibold">Record results</p>
      {ctqs.map((ctq) => {
        const measured = ctq.lowerLimit != null || ctq.upperLimit != null
        return (
          <div key={ctq.id} className="grid items-end gap-2 sm:grid-cols-[2fr_1fr_2fr]">
            <div className="text-sm">
              <span className="font-semibold">{ctq.name}</span>
              <span className="block text-xs text-muted">
                {[ctq.specification, measured ? `${ctq.lowerLimit ?? '…'} to ${ctq.upperLimit ?? '…'} ${ctq.unit ?? ''}` : null].filter(Boolean).join(' · ')}
              </span>
            </div>
            {measured ? (
              <input
                className={inputClass}
                type="number"
                step="any"
                required
                aria-label={`${ctq.name} measured`}
                placeholder={ctq.unit ?? 'Value'}
                value={values[ctq.id] ?? ''}
                onChange={(event) => setValues((current) => ({ ...current, [ctq.id]: event.target.value }))}
              />
            ) : (
              <select
                className={inputClass}
                required
                aria-label={`${ctq.name} conforms`}
                value={judged[ctq.id] ?? ''}
                onChange={(event) => setJudged((current) => ({ ...current, [ctq.id]: event.target.value as '' | 'yes' | 'no' }))}
              >
                <option value="">Conforms?</option>
                <option value="yes">Conforms</option>
                <option value="no">Does not conform</option>
              </select>
            )}
            <input
              className={inputClass}
              placeholder="Note (optional)"
              aria-label={`${ctq.name} note`}
              value={notes[ctq.id] ?? ''}
              onChange={(event) => setNotes((current) => ({ ...current, [ctq.id]: event.target.value }))}
            />
          </div>
        )
      })}
      <label className="block text-[13px] font-semibold text-label">
        Overall note (optional)
        <textarea className={`${inputClass} h-14 py-2`} value={note} onChange={(event) => setNote(event.target.value)} />
      </label>
      <label className="block text-[13px] font-semibold text-label">
        Photos and measurement report (staff only)
        <input
          type="file"
          multiple
          accept="image/jpeg,image/png,application/pdf"
          className="mt-1.5 block text-sm"
          onChange={(event) => setFiles(Array.from(event.target.files ?? []))}
        />
      </label>
      <FormError message={record.error ? errorMessage(record.error) : null} />
      <div>
        <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={record.isPending}>
          {record.isPending ? 'Saving…' : 'Save results'}
        </Button>
      </div>
    </form>
  )
}

function OpenInspectionForm({ data, onDone }: { data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  const [vendorPoId, setVendorPoId] = useState('')
  const [holdPoint, setHoldPoint] = useState<HoldPointCode | ''>('')
  const open = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/orders/{orderId}/quality/inspections', {
          params: { path: { orderId: data.orderId } },
          body: { vendorPoId, holdPoint: holdPoint as HoldPointCode },
        }),
      ),
    onSuccess: (next) => {
      setVendorPoId('')
      setHoldPoint('')
      onDone(next, 'Inspection opened.')
    },
  })
  return (
    <details className="text-sm">
      <summary className="cursor-pointer text-muted">Open an inspection by hand (a hold point added later, or a stage corrected past)</summary>
      <div className="mt-3 flex flex-wrap items-end gap-2">
        <label className="text-[13px] font-semibold text-label">
          Vendor PO
          <select className={`${inputClass} w-56`} value={vendorPoId} onChange={(event) => setVendorPoId(event.target.value)}>
            <option value="">Choose…</option>
            {data.purchaseOrders.map((po) => (
              <option key={po.vendorPoId} value={po.vendorPoId}>
                {po.poNumber} · {po.vendorName}
              </option>
            ))}
          </select>
        </label>
        <label className="text-[13px] font-semibold text-label">
          Hold point
          <select className={`${inputClass} w-48`} value={holdPoint} onChange={(event) => setHoldPoint(event.target.value as HoldPointCode)}>
            <option value="">Choose…</option>
            {data.qap?.holdPoints.map((point) => (
              <option key={point.kind} value={point.kind}>
                {point.label}
              </option>
            ))}
          </select>
        </label>
        <Button className="h-[42px] min-h-[42px]" disabled={!vendorPoId || !holdPoint || open.isPending} onClick={() => open.mutate()}>
          Open inspection
        </Button>
      </div>
      <div className="mt-2">
        <FormError message={open.error ? errorMessage(open.error) : null} />
      </div>
    </details>
  )
}

// ---- NCRs ---------------------------------------------------------------------------------------------------

function NcrList({ data, onDone }: { data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  return (
    <div className="flex flex-col gap-3">
      <h3 className="text-sm font-semibold">Non-conformance reports</h3>
      {data.ncrs.map((ncr) => (
        <NcrCard key={ncr.id} ncr={ncr} mayManage={data.mayManage} onDone={onDone} />
      ))}
    </div>
  )
}

function NcrCard({ ncr, mayManage, onDone }: { ncr: Ncr; mayManage: boolean; onDone: (next: StaffQuality, message: string) => void }) {
  const [disposition, setDisposition] = useState<Schemas['DispositionInput']['disposition'] | ''>('')
  const dispose = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(
        await api.POST('/api/v1/ncrs/{id}/disposition', {
          params: { path: { id: ncr.id } },
          body: { disposition: disposition as Schemas['DispositionInput']['disposition'], reason },
        }),
      ),
    onSuccess: (next) => {
      setDisposition('')
      onDone(next, disposition === 'USE_AS_IS' ? 'Concession asked of the client.' : 'Disposition recorded; a re-inspection is open.')
    },
  })
  return (
    <div className="flex flex-col gap-2 rounded-lg border border-line p-4 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-mono font-semibold">{ncr.ncrNumber}</span> · {ncr.holdPointLabel} · <span className="font-mono">{ncr.poNumber}</span> ·{' '}
        {ncr.vendorName}
        <QualityChip status={ncr.status} />
      </p>
      <p>{ncr.description}</p>
      {ncr.disposition && (
        <p className="text-muted">
          {DISPOSITIONS.find((option) => option.value === ncr.disposition)?.label}: {ncr.dispositionReason}
        </p>
      )}
      {ncr.clientDecision && (
        <p className="text-muted">
          Client {ncr.clientDecision === 'ACCEPTED' ? 'accepted' : 'refused'} the concession{ncr.clientComment ? `: ${ncr.clientComment}` : ''}
        </p>
      )}
      {ncr.outcome && <p className="text-muted">Outcome: {ncr.outcome}</p>}
      {mayManage && ncr.status === 'OPEN' && (
        <div className="flex flex-wrap items-end gap-2">
          <label className="text-[13px] font-semibold text-label">
            Disposition
            <select
              className={`${inputClass} w-72`}
              value={disposition}
              onChange={(event) => setDisposition(event.target.value as Schemas['DispositionInput']['disposition'])}
            >
              <option value="">Choose…</option>
              {DISPOSITIONS.map((option) => (
                <option key={option.value} value={option.value} disabled={option.value === 'USE_AS_IS' && ncr.clientDecision === 'REFUSED'}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          {disposition && (
            <ReasonAction
              label="Decide"
              prompt={disposition === 'USE_AS_IS' ? 'Why the parts can be used as they are (the client reads this)' : 'Instructions for the vendor'}
              confirmLabel="Record disposition"
              pending={dispose.isPending}
              error={dispose.error ? errorMessage(dispose.error) : null}
              onConfirm={(reason) => dispose.mutate(reason)}
            />
          )}
        </div>
      )}
    </div>
  )
}

// ---- QC documents -------------------------------------------------------------------------------------------

function DocumentsCard({ orderId, data, onDone }: { orderId: string; data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  const send = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/orders/{orderId}/quality/pack/send', { params: { path: { orderId } } })),
    onSuccess: (next) => onDone(next, 'QC documents sent to the client for approval.'),
  })
  const locked = data.pack != null && data.pack.status !== 'RETURNED'
  return (
    <div className="flex flex-col gap-3">
      <h3 className="flex items-center gap-2 text-sm font-semibold">
        QC documents {data.pack && <QualityChip status={data.pack.status} />}
      </h3>
      {data.pack?.status === 'RETURNED' && data.pack.clientComment && (
        <p className="rounded-lg border border-[#F1DFA6] bg-[#FFF4D6] px-3 py-2 text-sm">Client’s comment: {data.pack.clientComment}</p>
      )}
      {data.pack?.status === 'APPROVED' && <p className="text-sm text-[#22602D]">QC docs approved by the client {data.pack.decidedAt ? formatDateTime(data.pack.decidedAt) : ''}.</p>}
      {data.documents.length === 0 && <p className="text-sm text-muted">No QC documents yet. Vendors add theirs on the PO; add factoryHub’s own below.</p>}
      {data.documents.map((document) => (
        <DocumentRow key={document.id} document={document} mayManage={data.mayManage && !locked} onDone={onDone} />
      ))}
      {data.mayManage && !locked && <AddDocumentForm orderId={orderId} data={data} onDone={onDone} />}
      {data.mayManage && !locked && (
        <div className="flex flex-col gap-2">
          <MissingList items={data.missing} title="Before the QC documents can go to the client" />
          <FormError message={send.error ? errorMessage(send.error) : null} />
          <div>
            <Button variant="primary" className="h-9 min-h-9" disabled={data.missing.length > 0 || send.isPending} onClick={() => send.mutate()}>
              Send QC documents to the client
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}

function DocumentRow({ document, mayManage, onDone }: { document: QcDocument; mayManage: boolean; onDone: (next: StaffQuality, message: string) => void }) {
  const [verifying, setVerifying] = useState(false)
  const [confirmed, setConfirmed] = useState(false)
  const [copy, setCopy] = useState<File | null>(null)
  const verify = useMutation({
    mutationFn: async () => {
      const clientFileId = copy ? (await uploadFile(copy, 'QC_REPORT', () => {})).id : undefined
      return unwrap(
        await api.POST('/api/v1/qc-documents/{id}/verify', { params: { path: { id: document.id } }, body: { clientFileId, noVendorIdentity: confirmed } }),
      )
    },
    onSuccess: (next) => {
      setVerifying(false)
      onDone(next, 'Document verified.')
    },
  })
  const reject = useMutation({
    mutationFn: async (reason: string) => unwrap(await api.POST('/api/v1/qc-documents/{id}/reject', { params: { path: { id: document.id } }, body: { reason } })),
    onSuccess: (next) => onDone(next, 'Document rejected. The vendor has been told.'),
  })
  return (
    <div className="flex flex-col gap-2 rounded-lg border border-line p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-semibold">{document.title}</span> · {documentKindLabel(document.kind)} ·{' '}
        {document.source === 'VENDOR' ? `${document.poNumber ?? ''} · ${document.vendorName ?? ''}` : 'factoryHub'}
        <QualityChip status={document.status} />
      </p>
      <p className="flex flex-wrap gap-3">
        <button type="button" className="text-ink underline" onClick={() => void downloadFile(document.fileId)}>
          {document.fileName}
        </button>
        {document.clientFileId && (
          <button type="button" className="text-ink underline" onClick={() => void downloadFile(document.clientFileId as string)}>
            Client’s copy: {document.clientFileName}
          </button>
        )}
      </p>
      {document.reviewNote && <p className="text-muted">Rejected: {document.reviewNote}</p>}
      {mayManage && document.status !== 'VERIFIED' && !verifying && (
        <div className="flex flex-wrap gap-2">
          <Button variant="dark" className="h-9 min-h-9" onClick={() => setVerifying(true)}>
            Verify
          </Button>
          {document.status === 'SUBMITTED' && (
            <ReasonAction
              label="Reject"
              prompt="What is wrong? The vendor reads this."
              confirmLabel="Reject document"
              pending={reject.isPending}
              error={reject.error ? errorMessage(reject.error) : null}
              onConfirm={(reason) => reject.mutate(reason)}
            />
          )}
        </div>
      )}
      {verifying && (
        <div className="flex flex-col gap-2 rounded-lg border border-line bg-page p-3">
          <label className="block text-[13px] font-semibold text-label">
            Cleaned copy for the client (optional: when the original shows the vendor’s name, logo or address)
            <input type="file" accept="application/pdf,image/jpeg,image/png" className="mt-1.5 block text-sm" onChange={(event) => setCopy(event.target.files?.[0] ?? null)} />
          </label>
          <label className="flex items-start gap-2">
            <input type="checkbox" className="mt-1" checked={confirmed} onChange={(event) => setConfirmed(event.target.checked)} />
            <span>The copy the client gets shows nothing of the vendor: no name, logo, address, code or contact.</span>
          </label>
          <FormError message={verify.error ? errorMessage(verify.error) : null} />
          <div className="flex gap-2">
            <Button variant="dark" className="h-9 min-h-9" disabled={!confirmed || verify.isPending} onClick={() => verify.mutate()}>
              Confirm verified
            </Button>
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => setVerifying(false)}>
              Cancel
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}

function AddDocumentForm({ orderId, data, onDone }: { orderId: string; data: StaffQuality; onDone: (next: StaffQuality, message: string) => void }) {
  const [kind, setKind] = useState<QcDocumentKind>('INSPECTION_REPORT')
  const [title, setTitle] = useState('')
  const [vendorPoId, setVendorPoId] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [inputKey, setInputKey] = useState(0)
  const add = useMutation({
    mutationFn: async () => {
      const fileId = (await uploadFile(file as File, 'QC_REPORT', () => {})).id
      return unwrap(
        await api.POST('/api/v1/orders/{orderId}/quality/documents', {
          params: { path: { orderId } },
          body: { kind, title, fileId, vendorPoId: vendorPoId || undefined },
        }),
      )
    },
    onSuccess: (next) => {
      setTitle('')
      setFile(null)
      setInputKey((key) => key + 1)
      onDone(next, 'Document added.')
    },
  })
  return (
    <details className="text-sm">
      <summary className="cursor-pointer text-muted">Add factoryHub’s own QC document</summary>
      <form
        className="mt-3 grid gap-3 sm:grid-cols-2"
        onSubmit={(event) => {
          event.preventDefault()
          add.mutate()
        }}
      >
        <label className="block text-[13px] font-semibold text-label">
          Kind
          <select className={inputClass} value={kind} onChange={(event) => setKind(event.target.value as QcDocumentKind)}>
            {QC_DOCUMENT_KINDS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Title
          <input className={inputClass} required maxLength={200} value={title} onChange={(event) => setTitle(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          For vendor PO (optional)
          <select className={inputClass} value={vendorPoId} onChange={(event) => setVendorPoId(event.target.value)}>
            <option value="">Whole order</option>
            {data.purchaseOrders.map((po) => (
              <option key={po.vendorPoId} value={po.vendorPoId}>
                {po.poNumber}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-[13px] font-semibold text-label">
          File (PDF or image, nothing that names the vendor)
          <input
            key={inputKey}
            type="file"
            required
            accept="application/pdf,image/jpeg,image/png"
            className="mt-1.5 block text-sm"
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
          />
        </label>
        <div className="sm:col-span-2">
          <FormError message={add.error ? errorMessage(add.error) : null} />
        </div>
        <div>
          <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={!file || add.isPending}>
            Add document
          </Button>
        </div>
      </form>
    </details>
  )
}
