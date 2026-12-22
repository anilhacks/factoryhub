import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { choiceClass, FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import {
  ACTION_LABELS,
  auditKindLabel,
  auditState,
  CALIBRATION,
  calibrationLabel,
  CERTIFICATE_KINDS,
  certificateLabel,
  SCORE_HINTS,
  type AuditDetail,
  type AuditSummary,
} from '../../lib/audits'
import { formatDate, formatDateTime, vendorStatusTone } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { ReasonAction } from './ReviewParts'

const PHOTO_TYPES = 'image/jpeg,image/png,.jpg,.jpeg,.png'

function isoDate(date: Date): string {
  return date.toISOString().slice(0, 10)
}

function addDays(days: number): Date {
  const date = new Date()
  date.setDate(date.getDate() + days)
  return date
}

/** The audit calendar (ST-10.1): booked and recent site visits and technical audits. */
export function AuditsPage() {
  const [mine, setMine] = useState(false)
  const [openOnly, setOpenOnly] = useState(true)
  const [from, setFrom] = useState(isoDate(addDays(-7)))
  const [to, setTo] = useState(isoDate(addDays(60)))
  const audits = useQuery({
    queryKey: ['audits', mine, from, to],
    queryFn: async () => unwrap(await api.GET('/api/v1/audits', { params: { query: { mine, from, to } } })),
  })
  const shown = (audits.data ?? []).filter((audit) => !openOnly || audit.status === 'SCHEDULED')
  const byDay = new Map<string, AuditSummary[]>()
  for (const audit of shown) {
    const day = new Date(audit.scheduledFor).toLocaleDateString('en-IN', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    })
    byDay.set(day, [...(byDay.get(day) ?? []), audit])
  }

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Audits</h1>
        <p className="page-sub">Site visits and technical audits by date. Open one to record it on site.</p>
      </div>
      <div className="card flex flex-wrap items-end gap-4">
        <label className="block text-[13px] font-semibold text-label">
          From
          <input type="date" className={`${inputClass} w-44`} value={from} onChange={(event) => setFrom(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          To
          <input type="date" className={`${inputClass} w-44`} value={to} onChange={(event) => setTo(event.target.value)} />
        </label>
        <label className={choiceClass}>
          <input type="checkbox" checked={mine} onChange={(event) => setMine(event.target.checked)} /> My audits only
        </label>
        <label className={choiceClass}>
          <input type="checkbox" checked={openOnly} onChange={(event) => setOpenOnly(event.target.checked)} /> Booked only
          (hide decided)
        </label>
      </div>
      {audits.isPending && <p className="text-sm text-muted">Loading audits…</p>}
      {audits.isError && <FormError message={errorMessage(audits.error)} />}
      {audits.data && shown.length === 0 && (
        <p className="card text-sm text-muted">
          {openOnly ? 'No booked audits in this period.' : 'No audits in this period.'} Book them from the vendor's page.
        </p>
      )}
      {[...byDay.entries()].map(([day, list]) => (
        <div key={day} className="flex flex-col gap-2">
          <h2 className="section-title">{day}</h2>
          <ul className="flex flex-col gap-2">
            {list.map((audit) => {
              const state = auditState(audit)
              return (
                <li key={audit.id}>
                  <Link
                    to={audit.id}
                    className="card flex flex-wrap items-center justify-between gap-3 hover:border-ink"
                    aria-label={`${auditKindLabel(audit.kind)} at ${audit.vendorName}`}
                  >
                    <div className="min-w-0">
                      <div className="text-sm font-semibold text-ink">
                        {new Date(audit.scheduledFor).toLocaleTimeString('en-IN', { hour: 'numeric', minute: '2-digit' })} ·{' '}
                        {auditKindLabel(audit.kind)}
                      </div>
                      <div className="truncate text-sm">
                        {audit.vendorName}
                        {audit.vendorLabel !== audit.vendorName && <span className="text-muted"> · {audit.vendorLabel}</span>}
                      </div>
                      <div className="text-xs text-muted">
                        {audit.vendorCity ?? 'City not given'} · auditor {audit.auditor.name}
                      </div>
                    </div>
                    <StatusChip label={state.label} tone={state.tone} />
                  </Link>
                </li>
              )
            })}
          </ul>
        </div>
      ))}
    </section>
  )
}

/**
 * One audit, recorded on site from a phone (ST-10.2 to ST-10.4, ST-11.1 to ST-11.4): location checks,
 * GPS, photos, checklist scores, machines, certificates, sample job, and the decision.
 */
export function AuditPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const audit = useQuery({
    queryKey: ['audit', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/audits/{id}', { params: { path: { id } } })),
  })
  const saved = (data: AuditDetail, message?: string) => {
    queryClient.setQueryData(['audit', id], data)
    void queryClient.invalidateQueries({ queryKey: ['audits'] })
    void queryClient.invalidateQueries({ queryKey: ['vendor-audits', data.vendor.id] })
    if (message) setNotice(message)
  }

  if (audit.isPending) return <p className="text-sm text-muted">Loading audit…</p>
  if (audit.isError) return <FormError message={errorMessage(audit.error)} />
  const data = audit.data
  const state = auditState(data)
  const site = data.kind === 'SITE'

  return (
    <section className="mx-auto flex w-full max-w-3xl flex-col gap-5">
      <div>
        <Link to=".." relative="path" className="text-sm text-muted hover:underline">
          ← Audits
        </Link>
        <div className="mt-1 flex flex-wrap items-start justify-between gap-2">
          <h1 className="page-title">{auditKindLabel(data.kind)}</h1>
          <StatusChip label={state.label} tone={state.tone} />
        </div>
        <p className="page-sub">
          {formatDateTime(data.scheduledFor)} · auditor {data.auditor.name}
        </p>
      </div>
      <Notice message={notice} />
      {!data.editable && (
        <p className="rounded-lg border border-line-strong bg-head-bg px-4 py-3 text-sm text-label">
          {data.status === 'CANCELLED' ? 'This audit was cancelled' : 'This audit has been decided'}
          {data.completedAt ? ` on ${formatDateTime(data.completedAt)}` : ''}, so what was recorded on site is locked
          {site && data.scoresEditable ? ' (the infrastructure scores can still be corrected until pre-qualification)' : ''}.
          {data.status !== 'CANCELLED' && ' To record a new visit, book one from the vendor’s page.'}
        </p>
      )}

      <div className="card flex flex-col gap-2 text-sm">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="section-title">{data.vendor.companyName}</h2>
          <StatusChip label={data.vendor.statusName} tone={vendorStatusTone(data.vendor.status)} />
        </div>
        {data.vendor.label !== data.vendor.companyName && <p className="text-muted">{data.vendor.label}</p>}
        <p>
          <span className="text-muted">Declared factory: </span>
          {[data.vendor.factoryAddress, data.vendor.factoryCity, data.vendor.factoryState, data.vendor.factoryPincode]
            .filter(Boolean)
            .join(', ') || data.vendor.factoryLocation || '—'}
        </p>
        {data.agenda && (
          <p className="whitespace-pre-line">
            <span className="text-muted">Agenda: </span>
            {data.agenda}
          </p>
        )}
        <Link className="link-button self-start" to={`/backoffice/vendors/${data.vendor.id}`}>
          Open vendor
        </Link>
      </div>

      {site && <LocationCard audit={data} onSaved={saved} />}
      {site && <GpsCard audit={data} onSaved={saved} />}
      <PhotosCard audit={data} onSaved={saved} />
      <ChecklistCard key={data.checklist.map((line) => `${line.itemId}:${line.score ?? ''}`).join('|')} audit={data} onSaved={saved} />
      {!site && <MachinesCard audit={data} onSaved={saved} />}
      {!site && <CertificatesCard audit={data} onSaved={saved} />}
      {!site && <SampleJobCard key={data.sampleJob ? JSON.stringify(data.sampleJob) : 'none'} audit={data} onSaved={saved} />}
      <DecisionCard audit={data} onSaved={saved} />
    </section>
  )
}

type CardProps = { audit: AuditDetail; onSaved: (data: AuditDetail, message?: string) => void }

function useAuditPath(audit: AuditDetail) {
  return { params: { path: { id: audit.id } } }
}

function tri(value?: boolean | null): string {
  return value == null ? '' : value ? 'yes' : 'no'
}

function fromTri(value: string): boolean | undefined {
  return value === '' ? undefined : value === 'yes'
}

function LocationCard({ audit, onSaved }: CardProps) {
  const [registration, setRegistration] = useState(tri(audit.location.matchesRegistration))
  const [bill, setBill] = useState(tri(audit.location.matchesElectricityBill))
  const [licence, setLicence] = useState(tri(audit.location.matchesFactoryLicence))
  const [note, setNote] = useState(audit.location.note ?? '')
  const path = useAuditPath(audit)
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/audits/{id}/location', {
          ...path,
          body: {
            matchesRegistration: fromTri(registration),
            matchesElectricityBill: fromTri(bill),
            matchesFactoryLicence: fromTri(licence),
            note: note.trim() || undefined,
          },
        }),
      ),
    onSuccess: (data) => onSaved(data, 'Location checks saved.'),
  })
  const select = (label: string, value: string, onChange: (value: string) => void) => (
    <label className="block text-[13px] font-semibold text-label">
      {label}
      <select className={inputClass} disabled={!audit.editable} value={value} onChange={(event) => onChange(event.target.value)}>
        <option value="">Not checked</option>
        <option value="yes">Matches</option>
        <option value="no">Does not match</option>
      </select>
    </label>
  )
  return (
    <div className="card flex flex-col gap-3">
      <h2 className="section-title">Location checks</h2>
      <p className="text-xs text-muted">Does the factory you are standing in match the address on each record?</p>
      <div className="grid gap-3 sm:grid-cols-3">
        {select('Registration', registration, setRegistration)}
        {select('Electricity bill', bill, setBill)}
        {select('Factory licence', licence, setLicence)}
      </div>
      <label className="block text-[13px] font-semibold text-label">
        Note
        <textarea className={`${inputClass} h-20 py-2`} disabled={!audit.editable} value={note} onChange={(event) => setNote(event.target.value)} />
      </label>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      {audit.editable && (
        <Button variant="dark" className="self-start" disabled={save.isPending} onClick={() => save.mutate()}>
          Save checks
        </Button>
      )}
    </div>
  )
}

function currentPosition(): Promise<GeolocationPosition> {
  return new Promise((resolve, reject) => {
    if (!('geolocation' in navigator)) {
      reject(new Error('This browser cannot read the location.'))
      return
    }
    navigator.geolocation.getCurrentPosition(resolve, (failure) => reject(new Error(failure.message || 'Location not available')), {
      enableHighAccuracy: true,
      timeout: 20000,
      maximumAge: 0,
    })
  })
}

function round(value: number, places: number): number {
  const factor = 10 ** places
  return Math.round(value * factor) / factor
}

function GpsCard({ audit, onSaved }: CardProps) {
  const path = useAuditPath(audit)
  const capture = useMutation({
    mutationFn: async () => {
      const position = await currentPosition()
      return unwrap(
        await api.PUT('/api/v1/audits/{id}/gps', {
          ...path,
          body: {
            latitude: round(position.coords.latitude, 6),
            longitude: round(position.coords.longitude, 6),
            accuracyM: round(position.coords.accuracy, 1),
            capturedAt: new Date(position.timestamp).toISOString(),
          },
        }),
      )
    },
    onSuccess: (data) => onSaved(data, 'GPS position captured.'),
  })
  const { latitude, longitude, accuracyM, capturedAt } = audit.location
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">GPS position</h2>
      {latitude != null && longitude != null ? (
        <p>
          <span className="font-mono">
            {latitude}, {longitude}
          </span>
          {accuracyM != null && <span className="text-muted"> · within {accuracyM} m</span>}
          <span className="text-muted"> · {formatDateTime(capturedAt)}</span>{' '}
          <a className="link-button" href={`https://www.google.com/maps?q=${latitude},${longitude}`} target="_blank" rel="noreferrer">
            Open map
          </a>
        </p>
      ) : (
        <p className="text-muted">Not captured yet. Capture it inside the factory premises.</p>
      )}
      <FormError message={capture.error ? errorMessage(capture.error) : null} />
      {audit.editable && (
        <Button variant="dark" className="self-start" disabled={capture.isPending} onClick={() => capture.mutate()}>
          {capture.isPending ? 'Reading location…' : latitude != null ? 'Capture again' : 'Capture GPS'}
        </Button>
      )}
    </div>
  )
}

function PhotosCard({ audit, onSaved }: CardProps) {
  const [caption, setCaption] = useState('')
  const path = useAuditPath(audit)
  const add = useMutation({
    mutationFn: async (fileId: string) => {
      const position = await currentPosition().catch(() => null)
      return unwrap(
        await api.POST('/api/v1/audits/{id}/photos', {
          ...path,
          body: {
            fileId,
            caption: caption.trim() || undefined,
            latitude: position ? round(position.coords.latitude, 6) : undefined,
            longitude: position ? round(position.coords.longitude, 6) : undefined,
            takenAt: new Date().toISOString(),
          },
        }),
      )
    },
    onSuccess: (data) => {
      setCaption('')
      onSaved(data, 'Photo added.')
    },
  })
  const remove = useMutation({
    mutationFn: async (photoId: string) =>
      unwrap(await api.DELETE('/api/v1/audits/{id}/photos/{photoId}', { params: { path: { id: audit.id, photoId } } })),
    onSuccess: (data) => onSaved(data, 'Photo removed.'),
  })
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">Photos</h2>
      {audit.photos.length === 0 && <p className="text-muted">No photos yet.</p>}
      <ul className="flex flex-col gap-2">
        {audit.photos.map((photo) => (
          <li key={photo.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-line px-3 py-2">
            <div className="min-w-0">
              <FileLink fileId={photo.file.id} fileName={photo.caption || photo.file.fileName} />
              <div className="text-xs text-muted">
                {formatDateTime(photo.takenAt)}
                {photo.latitude != null && ` · ${photo.latitude}, ${photo.longitude}`}
              </div>
            </div>
            {audit.editable && (
              <button type="button" className="link-button" disabled={remove.isPending} onClick={() => remove.mutate(photo.id)}>
                Remove
              </button>
            )}
          </li>
        ))}
      </ul>
      {audit.editable && (
        <div className="flex flex-col gap-2">
          <label className="block text-[13px] font-semibold text-label">
            Caption for the next photo
            <input className={inputClass} value={caption} placeholder="e.g. Machining bay" onChange={(event) => setCaption(event.target.value)} />
          </label>
          <FileUpload
            purpose="AUDIT_EVIDENCE"
            label="Take or choose photo"
            accept={PHOTO_TYPES}
            capture="environment"
            disabled={add.isPending}
            onUploaded={(file) => add.mutateAsync(file.id)}
          />
        </div>
      )}
      <FormError message={add.error ? errorMessage(add.error) : remove.error ? errorMessage(remove.error) : null} />
    </div>
  )
}

function ChecklistCard({ audit, onSaved }: CardProps) {
  const [scores, setScores] = useState<Record<string, { score?: number; note: string }>>(() =>
    Object.fromEntries(audit.checklist.map((line) => [line.itemId, { score: line.score ?? undefined, note: line.note ?? '' }])),
  )
  const path = useAuditPath(audit)
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/audits/{id}/scores', {
          ...path,
          body: {
            scores: Object.entries(scores)
              .filter(([, value]) => value.score != null)
              .map(([itemId, value]) => ({ itemId, score: value.score!, note: value.note.trim() || undefined })),
          },
        }),
      ),
    onSuccess: (data) => onSaved(data, 'Scores saved.'),
  })
  const score = audit.score
  const title = audit.kind === 'SITE' ? 'Infrastructure checklist' : 'QMS checklist'
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="section-title">{title}</h2>
        <StatusChip
          label={`${score.total}/${score.max} · ${score.percent}% (pass ${score.passMarkPercent}%)`}
          tone={score.passed ? 'success' : score.scored < score.items ? 'neutral' : 'warning'}
        />
      </div>
      <p className="text-xs text-muted">Score each item 0 (absent) to 5 (excellent).</p>
      <ul className="flex flex-col gap-3">
        {audit.checklist.map((line) => {
          const value = scores[line.itemId] ?? { note: '' }
          return (
            <li key={line.itemId} className="rounded-lg border border-line p-3">
              <div className="font-semibold text-ink">{line.name}</div>
              {line.description && <div className="text-xs text-muted">{line.description}</div>}
              <div role="radiogroup" aria-label={`${line.name} score`} className="mt-2 grid grid-cols-6 gap-1">
                {SCORE_HINTS.map((hint, n) => (
                  <button
                    key={n}
                    type="button"
                    role="radio"
                    aria-checked={value.score === n}
                    title={hint}
                    disabled={!audit.scoresEditable}
                    className={`min-h-touch rounded-lg border text-sm font-semibold disabled:opacity-60 ${
                      value.score === n ? 'border-ink bg-ink text-white' : 'border-line-strong bg-white text-body'
                    }`}
                    onClick={() => setScores({ ...scores, [line.itemId]: { ...value, score: n } })}
                  >
                    {n}
                  </button>
                ))}
              </div>
              {value.score != null && <div className="mt-1 text-xs text-muted">{SCORE_HINTS[value.score]}</div>}
              <input
                className={`${inputClass} mt-2`}
                aria-label={`${line.name} note`}
                placeholder="Note (optional)"
                disabled={!audit.scoresEditable}
                value={value.note}
                onChange={(event) => setScores({ ...scores, [line.itemId]: { ...value, note: event.target.value } })}
              />
            </li>
          )
        })}
      </ul>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      {audit.scoresEditable && (
        <Button variant="dark" className="self-start" disabled={save.isPending} onClick={() => save.mutate()}>
          Save scores
        </Button>
      )}
    </div>
  )
}

function MachinesCard({ audit, onSaved }: CardProps) {
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">Machines</h2>
      <p className="text-xs text-muted">Check every machine the vendor declared: is it there, what precision it holds, and its calibration.</p>
      {audit.machines.length === 0 && <p className="text-muted">The vendor declared no machines.</p>}
      <ul className="flex flex-col gap-3">
        {audit.machines.map((machine) => (
          <MachineRow key={`${machine.machineId}-${machine.checked}-${machine.present}-${machine.calibrationDue}`} audit={audit} machine={machine} onSaved={onSaved} />
        ))}
      </ul>
    </div>
  )
}

function MachineRow({ audit, machine, onSaved }: CardProps & { machine: Schemas['MachineCheckView'] }) {
  const [present, setPresent] = useState(machine.present ?? true)
  const [precision, setPrecision] = useState(machine.precisionLimit ?? '')
  const [calibration, setCalibration] = useState(machine.calibrationStatus ?? '')
  const [due, setDue] = useState(machine.calibrationDue ?? '')
  const [note, setNote] = useState(machine.note ?? '')
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/audits/{id}/machines/{machineId}', {
          params: { path: { id: audit.id, machineId: machine.machineId } },
          body: {
            present,
            precisionLimit: precision.trim() || undefined,
            calibrationStatus: calibration || undefined,
            calibrationDue: due || undefined,
            note: note.trim() || undefined,
          },
        }),
      ),
    onSuccess: (data) => onSaved(data, `${machine.machineType} checked.`),
  })
  return (
    <li className="rounded-lg border border-line p-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <div className="font-semibold text-ink">
            {machine.machineType} · {machine.quantity}×
          </div>
          <div className="text-xs text-muted">
            {machine.make} {machine.model} · declared precision {machine.declaredPrecision ?? '—'}
          </div>
        </div>
        <StatusChip
          label={!machine.checked ? 'Not checked' : machine.present ? 'Present' : 'Not found'}
          tone={!machine.checked ? 'neutral' : machine.present ? 'success' : 'danger'}
        />
      </div>
      {audit.editable ? (
        <div className="mt-2 grid gap-2 sm:grid-cols-2">
          <label className={choiceClass}>
            <input type="checkbox" checked={present} onChange={(event) => setPresent(event.target.checked)} /> Machine present
          </label>
          <label className="block text-[13px] font-semibold text-label">
            Precision held
            <input className={inputClass} value={precision} placeholder="e.g. ±0.01 mm" onChange={(event) => setPrecision(event.target.value)} />
          </label>
          <label className="block text-[13px] font-semibold text-label">
            Calibration
            <select className={inputClass} value={calibration} onChange={(event) => setCalibration(event.target.value)}>
              <option value="">Not recorded</option>
              {CALIBRATION.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-[13px] font-semibold text-label">
            Calibration due
            <input type="date" className={inputClass} value={due} onChange={(event) => setDue(event.target.value)} />
          </label>
          <label className="block text-[13px] font-semibold text-label sm:col-span-2">
            Note
            <input className={inputClass} value={note} onChange={(event) => setNote(event.target.value)} />
          </label>
          <div className="sm:col-span-2">
            <Button variant="secondary" className="h-9 min-h-9" disabled={save.isPending} onClick={() => save.mutate()}>
              Save machine
            </Button>
            <FormError message={save.error ? errorMessage(save.error) : null} />
          </div>
        </div>
      ) : (
        machine.checked && (
          <p className="mt-1 text-xs">
            Precision {machine.precisionLimit ?? '—'} · calibration {calibrationLabel(machine.calibrationStatus)}
            {machine.calibrationDue && `, due ${formatDate(machine.calibrationDue)}`}
            {machine.note && ` · ${machine.note}`}
          </p>
        )
      )}
    </li>
  )
}

function CertificatesCard({ audit, onSaved }: CardProps) {
  const [kind, setKind] = useState('ISO_9001')
  const [name, setName] = useState('')
  const [expires, setExpires] = useState('')
  const add = useMutation({
    mutationFn: async (fileId: string) =>
      unwrap(
        await api.POST('/api/v1/audits/{id}/certificates', {
          params: { path: { id: audit.id } },
          body: { kind, name: name.trim() || certificateLabel(kind), fileId, expiresOn: expires || undefined },
        }),
      ),
    onSuccess: (data) => {
      setName('')
      setExpires('')
      onSaved(data, 'Certificate added.')
    },
  })
  const remove = useMutation({
    mutationFn: async (certificateId: string) =>
      unwrap(
        await api.DELETE('/api/v1/audits/{id}/certificates/{certificateId}', {
          params: { path: { id: audit.id, certificateId } },
        }),
      ),
    onSuccess: (data) => onSaved(data, 'Certificate removed.'),
  })
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">Certificates</h2>
      {audit.certificates.length === 0 && <p className="text-muted">None recorded.</p>}
      <ul className="flex flex-col gap-2">
        {audit.certificates.map((certificate) => (
          <li key={certificate.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-line px-3 py-2">
            <div className="min-w-0">
              <div className="font-semibold">{certificate.name}</div>
              <div className="text-xs text-muted">
                {certificateLabel(certificate.kind)} · expires {formatDate(certificate.expiresOn)} ·{' '}
                <FileLink fileId={certificate.file.id} fileName={certificate.file.fileName} />
              </div>
            </div>
            {audit.editable && (
              <button type="button" className="link-button" disabled={remove.isPending} onClick={() => remove.mutate(certificate.id)}>
                Remove
              </button>
            )}
          </li>
        ))}
      </ul>
      {audit.editable && (
        <div className="grid gap-2 sm:grid-cols-3">
          <label className="block text-[13px] font-semibold text-label">
            Kind
            <select className={inputClass} value={kind} onChange={(event) => setKind(event.target.value)}>
              {CERTIFICATE_KINDS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <label className="block text-[13px] font-semibold text-label">
            Name
            <input className={inputClass} value={name} placeholder="e.g. ISO 9001:2015" onChange={(event) => setName(event.target.value)} />
          </label>
          <label className="block text-[13px] font-semibold text-label">
            Expires on
            <input type="date" className={inputClass} value={expires} onChange={(event) => setExpires(event.target.value)} />
          </label>
          <div className="sm:col-span-3">
            <FileUpload purpose="AUDIT_DOCUMENT" label="Upload certificate" disabled={add.isPending} onUploaded={(file) => add.mutateAsync(file.id)} />
          </div>
        </div>
      )}
      <FormError message={add.error ? errorMessage(add.error) : remove.error ? errorMessage(remove.error) : null} />
    </div>
  )
}

interface MeasurementRow {
  characteristic: string
  nominal: string
  lowerTolerance: string
  upperTolerance: string
  measured: string
}

function within(row: MeasurementRow): boolean | null {
  const [nominal, lower, upper, measured] = [row.nominal, row.lowerTolerance, row.upperTolerance, row.measured].map(Number)
  if ([row.nominal, row.lowerTolerance, row.upperTolerance, row.measured].some((v) => v.trim() === '')) return null
  if ([nominal, lower, upper, measured].some(Number.isNaN)) return null
  return measured >= nominal + lower - 1e-9 && measured <= nominal + upper + 1e-9
}

function SampleJobCard({ audit, onSaved }: CardProps) {
  const job = audit.sampleJob
  const [mode, setMode] = useState(job?.mode ?? 'SAMPLE_JOB')
  const [description, setDescription] = useState(job?.description ?? '')
  const [drawing, setDrawing] = useState(job?.drawing ?? null)
  const [fai, setFai] = useState(job?.faiReport ?? null)
  const [rows, setRows] = useState<MeasurementRow[]>(() =>
    job && job.measurements.length > 0
      ? job.measurements.map((m) => ({
          characteristic: m.characteristic,
          nominal: String(m.nominal),
          lowerTolerance: String(m.lowerTolerance),
          upperTolerance: String(m.upperTolerance),
          measured: String(m.measured),
        }))
      : [{ characteristic: '', nominal: '', lowerTolerance: '', upperTolerance: '', measured: '' }],
  )
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/audits/{id}/sample-job', {
          params: { path: { id: audit.id } },
          body: {
            mode,
            description: description.trim(),
            drawingFileId: drawing?.id,
            faiFileId: mode === 'FAI' ? fai?.id : undefined,
            measurements:
              mode === 'FAI'
                ? []
                : rows
                    .filter((row) => row.characteristic.trim())
                    .map((row) => ({
                      characteristic: row.characteristic.trim(),
                      nominal: Number(row.nominal),
                      lowerTolerance: Number(row.lowerTolerance),
                      upperTolerance: Number(row.upperTolerance),
                      measured: Number(row.measured),
                    })),
          },
        }),
      ),
    onSuccess: (data) => onSaved(data, 'Sample job saved.'),
  })
  const set = (index: number, key: keyof MeasurementRow, value: string) =>
    setRows(rows.map((row, i) => (i === index ? { ...row, [key]: value } : row)))

  if (!audit.editable) {
    return (
      <div className="card flex flex-col gap-2 text-sm">
        <h2 className="section-title">Sample job</h2>
        {!job ? (
          <p className="text-muted">Not recorded.</p>
        ) : (
          <>
            <p>
              {job.mode === 'FAI' ? 'FAI report accepted' : 'Sample job measured'}: {job.description}
            </p>
            {job.faiReport && <FileLink fileId={job.faiReport.id} fileName={job.faiReport.fileName} />}
            {job.measurements.map((m) => (
              <p key={m.characteristic} className="text-xs">
                {m.characteristic}: {m.measured} (nominal {m.nominal}, {m.lowerTolerance}/+{m.upperTolerance}) —{' '}
                {m.withinTolerance ? 'within tolerance' : 'out of tolerance'}
              </p>
            ))}
          </>
        )}
      </div>
    )
  }

  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">Sample job or FAI</h2>
      <div className="flex flex-wrap gap-2">
        <label className={choiceClass}>
          <input type="radio" name="sample-mode" checked={mode === 'SAMPLE_JOB'} onChange={() => setMode('SAMPLE_JOB')} /> Sample job measured
        </label>
        <label className={choiceClass}>
          <input type="radio" name="sample-mode" checked={mode === 'FAI'} onChange={() => setMode('FAI')} /> FAI report instead
        </label>
      </div>
      <label className="block text-[13px] font-semibold text-label">
        Part and process
        <input className={inputClass} value={description} placeholder="e.g. Flange, EN8, 4 holes" onChange={(event) => setDescription(event.target.value)} />
      </label>
      <div className="flex flex-wrap items-center gap-3">
        {drawing && <FileLink fileId={drawing.id} fileName={drawing.fileName} />}
        <FileUpload purpose="AUDIT_DOCUMENT" label={drawing ? 'Replace drawing' : 'Upload drawing'} onUploaded={(file) => setDrawing({ id: file.id, fileName: file.fileName })} />
      </div>
      {mode === 'FAI' ? (
        <div className="flex flex-wrap items-center gap-3">
          {fai && <FileLink fileId={fai.id} fileName={fai.fileName} />}
          <FileUpload purpose="AUDIT_DOCUMENT" label={fai ? 'Replace FAI report' : 'Upload FAI report'} onUploaded={(file) => setFai({ id: file.id, fileName: file.fileName })} />
        </div>
      ) : (
        <div className="flex flex-col gap-2">
          {rows.map((row, index) => {
            const ok = within(row)
            return (
              <fieldset key={index} className="grid grid-cols-2 gap-2 rounded-lg border border-line p-2 sm:grid-cols-6">
                <legend className="sr-only">Measurement {index + 1}</legend>
                <input className={`${inputClass} col-span-2`} aria-label="Characteristic" placeholder="Characteristic" value={row.characteristic} onChange={(e) => set(index, 'characteristic', e.target.value)} />
                <input className={inputClass} inputMode="decimal" aria-label="Nominal" placeholder="Nominal" value={row.nominal} onChange={(e) => set(index, 'nominal', e.target.value)} />
                <input className={inputClass} inputMode="decimal" aria-label="Lower tolerance" placeholder="− tol" value={row.lowerTolerance} onChange={(e) => set(index, 'lowerTolerance', e.target.value)} />
                <input className={inputClass} inputMode="decimal" aria-label="Upper tolerance" placeholder="+ tol" value={row.upperTolerance} onChange={(e) => set(index, 'upperTolerance', e.target.value)} />
                <input className={inputClass} inputMode="decimal" aria-label="Measured" placeholder="Measured" value={row.measured} onChange={(e) => set(index, 'measured', e.target.value)} />
                <div className="col-span-2 flex items-center justify-between sm:col-span-6">
                  {ok == null ? (
                    <span className="text-xs text-muted">Enter all values</span>
                  ) : (
                    <StatusChip label={ok ? 'Within tolerance' : 'Out of tolerance'} tone={ok ? 'success' : 'danger'} />
                  )}
                  {rows.length > 1 && (
                    <button type="button" className="link-button" onClick={() => setRows(rows.filter((_, i) => i !== index))}>
                      Remove
                    </button>
                  )}
                </div>
              </fieldset>
            )
          })}
          <button
            type="button"
            className="link-button self-start"
            onClick={() => setRows([...rows, { characteristic: '', nominal: '', lowerTolerance: '', upperTolerance: '', measured: '' }])}
          >
            + Add measurement
          </button>
          <p className="text-xs text-muted">Lower tolerance is zero or negative, upper is zero or positive, e.g. nominal 25, −0, +0.021.</p>
        </div>
      )}
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <Button variant="dark" className="self-start" disabled={save.isPending || !description.trim()} onClick={() => save.mutate()}>
        Save sample job
      </Button>
    </div>
  )
}

function DecisionCard({ audit, onSaved }: CardProps) {
  const [summary, setSummary] = useState(audit.summary ?? '')
  const decide = useMutation({
    mutationFn: async ({ action, reason }: { action: string; reason?: string }) =>
      unwrap(
        await api.POST('/api/v1/audits/{id}/decision', {
          params: { path: { id: audit.id } },
          body: { action, reason, summary: summary.trim() || undefined },
        }),
      ),
    onSuccess: (data, { action }) => onSaved(data, `${ACTION_LABELS[action] ?? action}: done. The vendor has been told by email.`),
  })
  const positive: string[] = audit.actions.filter((action) => action === 'verify-location' || action === 'approve-technical')
  const withReason = audit.actions.filter((action) => !positive.includes(action))
  const prompts: Record<string, string> = {
    'flag-location': 'What does not match? The vendor will be told.',
    'reject-location': 'Why is the vendor rejected? The vendor will be told.',
    'request-capa': 'Findings the vendor must correct within 30 days. The vendor will see these.',
    'reject-vendor': 'Why is the vendor rejected? The vendor will be told.',
  }

  if (!audit.editable) {
    return (
      <div className="card flex flex-col gap-2 text-sm">
        <h2 className="section-title">Outcome</h2>
        <p>
          <strong>{auditState(audit).label}</strong> · {formatDateTime(audit.completedAt)}
        </p>
        {audit.outcomeReason && <p className="whitespace-pre-line">{audit.outcomeReason}</p>}
        {audit.summary && <p className="whitespace-pre-line text-muted">{audit.summary}</p>}
        {audit.capa && (
          <p>
            CAPA due {formatDate(audit.capa.dueOn)} · {audit.capa.status === 'OPEN' ? 'open' : 'closed'}
          </p>
        )}
        {audit.report && (
          <p>
            Report: <FileLink fileId={audit.report.id} fileName={audit.report.fileName} />
          </p>
        )}
        {audit.missing.length > 0 && <MissingList title="Before pre-qualification" items={audit.missing} />}
      </div>
    )
  }

  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">Decision</h2>
      <MissingList title={audit.kind === 'SITE' ? 'Before the location can be verified' : 'Before technical approval'} items={audit.missing} />
      <label className="block text-[13px] font-semibold text-label">
        Auditor's summary (goes into the report)
        <textarea className={`${inputClass} h-24 py-2`} value={summary} onChange={(event) => setSummary(event.target.value)} />
      </label>
      <FormError message={decide.error ? errorMessage(decide.error) : null} />
      {audit.actions.length === 0 && <p className="text-muted">Your role cannot decide this audit; Vendor Management will.</p>}
      <div className="flex flex-wrap gap-2">
        {positive.map((action) => (
          <Button key={action} disabled={decide.isPending || audit.missing.length > 0} onClick={() => decide.mutate({ action })}>
            {ACTION_LABELS[action]}
          </Button>
        ))}
        {withReason.map((action) => (
          <ReasonAction
            key={action}
            label={ACTION_LABELS[action] ?? action}
            prompt={prompts[action] ?? 'Reason'}
            confirmLabel={ACTION_LABELS[action] ?? action}
            pending={decide.isPending}
            onConfirm={(reason) => decide.mutate({ action, reason })}
          />
        ))}
      </div>
    </div>
  )
}
