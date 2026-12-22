import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { FileLink } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorCode, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import {
  auditKindLabel,
  auditState,
  calibrationLabel,
  money,
  vendorAgreementState,
  type Commercials,
  type VendorAgreement,
  type VendorAudits,
} from '../../lib/audits'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { ReasonAction } from './ReviewParts'

const BEFORE_VALIDATION = ['APPLIED', 'DOCUMENTS_INCOMPLETE']
const COMMERCIAL_STAGE = [
  'TECHNICALLY_APPROVED',
  'COMMERCIALS_AGREED',
  'AGREEMENT_ON_HOLD',
  'AGREEMENTS_SIGNED',
  'ACTIVE',
  'PILOT_ORDER',
  'APPROVED_ACTIVE_VENDOR',
  'SUSPENDED',
]

/**
 * Validation of one vendor after desk screening (EP-10 to EP-12): audits and their booking,
 * pre-qualification, CAPA, rate card and benchmark, the four agreements, and activation.
 */
export function VendorValidationPanel({ vendorId, status }: { vendorId: string; status: string }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const audits = useQuery({
    queryKey: ['vendor-audits', vendorId],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendors/{id}/audits', { params: { path: { id: vendorId } } })),
    enabled: !BEFORE_VALIDATION.includes(status),
  })
  const commercialStage = COMMERCIAL_STAGE.includes(status)
  const commercials = useQuery({
    queryKey: ['vendor-commercials', vendorId],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendors/{id}/commercials', { params: { path: { id: vendorId } } })),
    enabled: commercialStage,
  })
  const refresh = (message?: string) => {
    void queryClient.invalidateQueries({ queryKey: ['vendor', vendorId] })
    void queryClient.invalidateQueries({ queryKey: ['vendor-audits', vendorId] })
    void queryClient.invalidateQueries({ queryKey: ['vendor-commercials', vendorId] })
    void queryClient.invalidateQueries({ queryKey: ['vendors'] })
    if (message) setNotice(message)
  }

  if (BEFORE_VALIDATION.includes(status)) return null
  return (
    <section className="flex flex-col gap-6" aria-labelledby="validation">
      <div>
        <h2 id="validation" className="text-lg font-semibold text-ink">
          Validation
        </h2>
        <p className="text-sm text-muted">Site visit, technical audit, commercials and agreements, then activation.</p>
      </div>
      <Notice message={notice} />
      {audits.isPending && <p className="text-sm text-muted">Loading audits…</p>}
      {audits.error && <FormError message={errorMessage(audits.error)} />}
      {audits.data && (
        <>
          <AuditsCard data={audits.data} vendorId={vendorId} onDone={refresh} />
          <PrequalificationCard data={audits.data} vendorId={vendorId} onDone={refresh} />
          {audits.data.openCapa && (
            <div className="card text-sm">
              <h3 className="section-title">Corrective action (CAPA)</h3>
              <p className="mt-2 whitespace-pre-line">{audits.data.openCapa.findings}</p>
              <p className="mt-1 text-muted">Due {formatDate(audits.data.openCapa.dueOn)}. Book the re-audit when the vendor reports it done.</p>
            </div>
          )}
        </>
      )}
      {commercialStage && commercials.isPending && <p className="text-sm text-muted">Loading commercials…</p>}
      {commercials.error && <FormError message={errorMessage(commercials.error)} />}
      {commercialStage && commercials.data && (
        <>
          <RateCardCard key={commercials.data.rateCard?.updatedAt ?? 'new'} data={commercials.data} vendorId={vendorId} onDone={refresh} />
          <AgreementsCard data={commercials.data} vendorId={vendorId} onDone={refresh} />
          <ActivationCard data={commercials.data} vendorId={vendorId} onDone={refresh} />
        </>
      )}
      {audits.data && (audits.data.actions.includes('reject-vendor') || audits.data.actions.includes('reject-location')) && (
        <RejectCard vendorId={vendorId} onDone={refresh} />
      )}
    </section>
  )
}

type Props<T> = { data: T; vendorId: string; onDone: (message?: string) => void }

function defaultWhen(): string {
  const date = new Date()
  date.setDate(date.getDate() + 2)
  date.setHours(10, 0, 0, 0)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T10:00`
}

function AuditsCard({ data, vendorId, onDone }: Props<VendorAudits>) {
  const [auditor, setAuditor] = useState('')
  const [when, setWhen] = useState(defaultWhen)
  const [agenda, setAgenda] = useState('')
  const [doubleBooked, setDoubleBooked] = useState<string | null>(null)
  const canSchedule = data.actions.includes('schedule-site-visit') || data.actions.includes('schedule-technical-audit')
  const schedule = useMutation({
    mutationFn: async (confirmDoubleBooking: boolean) =>
      unwrap(
        await api.POST('/api/v1/vendors/{id}/audits', {
          params: { path: { id: vendorId } },
          body: {
            scheduledFor: new Date(when).toISOString(),
            auditorUserId: auditor,
            agenda: agenda.trim() || undefined,
            confirmDoubleBooking,
          },
        }),
      ),
    onSuccess: (audit) => {
      setDoubleBooked(null)
      setAgenda('')
      onDone(`${auditKindLabel(audit.kind)} booked for ${formatDateTime(audit.scheduledFor)}. The vendor and the auditor have been emailed.`)
    },
    onError: (failure) => {
      if (errorCode(failure) === 'AUDITOR_DOUBLE_BOOKED') setDoubleBooked(errorMessage(failure))
    },
  })

  return (
    <div className="table-wrap">
      <div className="px-5 py-4">
        <h3 className="section-title">Audits</h3>
      </div>
      {data.audits.length === 0 ? (
        <p className="px-5 pb-4 text-sm text-muted">No audits yet.</p>
      ) : (
        <table className="data-table min-w-[720px]">
          <thead>
            <tr>
              <th scope="col">Audit</th>
              <th scope="col">When</th>
              <th scope="col">Auditor</th>
              <th scope="col">Result</th>
            </tr>
          </thead>
          <tbody>
            {data.audits.map((audit) => {
              const state = auditState(audit)
              return (
                <tr key={audit.id}>
                  <td>
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={`/backoffice/audits/${audit.id}`}>
                      {auditKindLabel(audit.kind)}
                    </Link>
                  </td>
                  <td>{formatDateTime(audit.scheduledFor)}</td>
                  <td>{audit.auditor.name}</td>
                  <td>
                    <StatusChip label={state.label} tone={state.tone} />
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      )}
      {canSchedule && data.nextAuditKind && (
        <div className="flex flex-col gap-3 border-t border-line px-5 py-4">
          <h4 className="text-sm font-semibold text-ink">Book the {auditKindLabel(data.nextAuditKind).toLowerCase()}</h4>
          <div className="grid gap-3 md:grid-cols-[1fr_220px]">
            <label className="block text-[13px] font-semibold text-label">
              Auditor
              <select className={inputClass} value={auditor} onChange={(event) => { setAuditor(event.target.value); setDoubleBooked(null) }}>
                <option value="">Choose…</option>
                {data.auditors.map((person) => (
                  <option key={person.userId} value={person.userId}>
                    {person.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="block text-[13px] font-semibold text-label">
              Date and time
              <input type="datetime-local" className={inputClass} value={when} onChange={(event) => { setWhen(event.target.value); setDoubleBooked(null) }} />
            </label>
          </div>
          <label className="block text-[13px] font-semibold text-label">
            Agenda (the vendor sees this)
            <textarea
              className={`${inputClass} h-20 py-2`}
              value={agenda}
              placeholder={data.nextAuditKind === 'SITE' ? 'e.g. Factory walk-through, address documents, machine list' : 'e.g. Machine checks, QMS, sample job'}
              onChange={(event) => setAgenda(event.target.value)}
            />
          </label>
          {doubleBooked ? (
            <div className="flex flex-col gap-2 rounded-lg border border-[#F1DFA6] bg-[#FFF4D6] px-4 py-3 text-sm text-[#5C4300]">
              {doubleBooked}
              <div className="flex gap-2">
                <Button variant="dark" className="h-9 min-h-9" disabled={schedule.isPending} onClick={() => schedule.mutate(true)}>
                  Book anyway
                </Button>
                <Button variant="secondary" className="h-9 min-h-9" onClick={() => setDoubleBooked(null)}>
                  Choose another time
                </Button>
              </div>
            </div>
          ) : (
            <>
              <FormError message={schedule.error ? errorMessage(schedule.error) : null} />
              <Button className="self-start" disabled={schedule.isPending || !auditor || !when} onClick={() => schedule.mutate(false)}>
                Book {auditKindLabel(data.nextAuditKind).toLowerCase()}
              </Button>
            </>
          )}
        </div>
      )}
    </div>
  )
}

function PrequalificationCard({ data, vendorId, onDone }: Props<VendorAudits>) {
  const approve = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/vendors/{id}/prequalification/approve', { params: { path: { id: vendorId } } })),
    onSuccess: () => onDone('Pre-qualified. The report is stored and the vendor has been told.'),
  })
  if (!data.infrastructure && !data.prequalificationReport) return null
  const score = data.infrastructure
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="section-title">Pre-qualification</h3>
        {score && (
          <StatusChip
            label={`Infrastructure ${score.percent}% (pass ${score.passMarkPercent}%)`}
            tone={score.passed ? 'success' : score.scored < score.items ? 'neutral' : 'warning'}
          />
        )}
      </div>
      {data.prequalificationReport ? (
        <p>
          Report: <FileLink fileId={data.prequalificationReport.id} fileName={data.prequalificationReport.fileName} />
        </p>
      ) : data.status === 'LOCATION_VERIFIED' ? (
        <>
          <MissingList title="Before pre-qualification" items={data.prequalificationMissing} />
          <FormError message={approve.error ? errorMessage(approve.error) : null} />
          {data.actions.includes('approve-prequalification') && (
            <Button className="self-start" disabled={approve.isPending || data.prequalificationMissing.length > 0} onClick={() => approve.mutate()}>
              Approve pre-qualification
            </Button>
          )}
        </>
      ) : (
        <p className="text-muted">The infrastructure checklist is scored during the site visit.</p>
      )}
    </div>
  )
}

function RejectCard({ vendorId, onDone }: { vendorId: string; onDone: (message?: string) => void }) {
  const reject = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/vendors/{id}/validation/reject', { params: { path: { id: vendorId } }, body: { reason } })),
    onSuccess: () => onDone('Vendor rejected. They have been told by email.'),
  })
  return (
    <div className="card flex flex-col gap-2 text-sm">
      <h3 className="section-title">Reject vendor</h3>
      <p className="text-muted">Ends the validation; any booked audit is cancelled.</p>
      <div className="flex">
      <ReasonAction
        label="Reject vendor"
        prompt="Why is the vendor rejected? The vendor will be told."
        confirmLabel="Reject vendor"
        pending={reject.isPending}
        error={reject.error ? errorMessage(reject.error) : null}
        onConfirm={(reason) => reject.mutate(reason)}
      />
      </div>
    </div>
  )
}

interface RateRow {
  machineType: string
  hourlyRate: string
}

function RateCardCard({ data, vendorId, onDone }: Props<Commercials>) {
  const card = data.rateCard
  const [rows, setRows] = useState<RateRow[]>(() =>
    card && card.rates.length > 0
      ? card.rates.map((rate) => ({ machineType: rate.machineType, hourlyRate: String(rate.hourlyRate) }))
      : data.verifiedMachines.map((machine) => ({ machineType: machine.machineType, hourlyRate: '' })),
  )
  const [handling, setHandling] = useState(card?.materialHandlingCost != null ? String(card.materialHandlingCost) : '')
  const [capacity, setCapacity] = useState(card?.capacityHoursPerMonth != null ? String(card.capacityHoursPerMonth) : '')
  const [terms, setTerms] = useState(card?.paymentTermsDays != null ? String(card.paymentTermsDays) : '')
  const [notes, setNotes] = useState(card?.notes ?? '')
  const path = { params: { path: { id: vendorId } } }
  const save = useMutation({
    mutationFn: async () => {
      const body: Schemas['RateCardInput'] = {
        rates: rows
          .filter((row) => row.machineType.trim() && row.hourlyRate.trim())
          .map((row) => ({ machineType: row.machineType.trim(), hourlyRate: Number(row.hourlyRate) })),
        materialHandlingCost: handling ? Number(handling) : undefined,
        capacityHoursPerMonth: capacity ? Number(capacity) : undefined,
        paymentTermsDays: terms ? Number(terms) : undefined,
        notes: notes.trim() || undefined,
      }
      return unwrap(await api.PUT('/api/v1/vendors/{id}/rate-card', { ...path, body }))
    },
    onSuccess: () => onDone('Rate card saved.'),
  })
  const agree = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendors/{id}/commercials/agree', path)),
    onSuccess: () => onDone('Commercials agreed. Send the agreements next.'),
  })
  const set = (index: number, key: keyof RateRow, value: string) => setRows(rows.map((row, i) => (i === index ? { ...row, [key]: value } : row)))

  return (
    <div className="card flex flex-col gap-4 text-sm">
      <h3 className="section-title">Rate card</h3>
      {data.verifiedMachines.length > 0 && (
        <p className="text-xs text-muted">
          Verified machines:{' '}
          {data.verifiedMachines
            .map((m) => `${m.machineType} (${m.make}${m.precision ? `, ${m.precision}` : ''}, calibration ${calibrationLabel(m.calibrationStatus).toLowerCase()})`)
            .join('; ')}
        </p>
      )}
      {!data.canSeeRates ? (
        <p className="text-muted">Rates are visible to Vendor Management, Finance and Management only.</p>
      ) : data.ratesEditable && data.canManage ? (
        <>
          <div className="flex flex-col gap-2">
            {rows.map((row, index) => (
              <div key={index} className="grid grid-cols-[1fr_140px_auto] items-end gap-2">
                <label className="block text-[13px] font-semibold text-label">
                  Machine type
                  <input className={inputClass} value={row.machineType} onChange={(e) => set(index, 'machineType', e.target.value)} />
                </label>
                <label className="block text-[13px] font-semibold text-label">
                  ₹ per hour
                  <input className={inputClass} inputMode="decimal" value={row.hourlyRate} onChange={(e) => set(index, 'hourlyRate', e.target.value)} />
                </label>
                <button type="button" className="link-button mb-3" onClick={() => setRows(rows.filter((_, i) => i !== index))}>
                  Remove
                </button>
              </div>
            ))}
            <button type="button" className="link-button self-start" onClick={() => setRows([...rows, { machineType: '', hourlyRate: '' }])}>
              + Add machine type
            </button>
          </div>
          <div className="grid gap-3 md:grid-cols-3">
            <label className="block text-[13px] font-semibold text-label">
              Material handling (₹ per job)
              <input className={inputClass} inputMode="decimal" value={handling} onChange={(e) => setHandling(e.target.value)} />
            </label>
            <label className="block text-[13px] font-semibold text-label">
              Capacity (machine hours / month)
              <input className={inputClass} inputMode="numeric" value={capacity} onChange={(e) => setCapacity(e.target.value)} />
            </label>
            <label className="block text-[13px] font-semibold text-label">
              Payment terms (days)
              <input className={inputClass} inputMode="numeric" value={terms} onChange={(e) => setTerms(e.target.value)} />
            </label>
          </div>
          <label className="block text-[13px] font-semibold text-label">
            Notes
            <textarea className={`${inputClass} h-16 py-2`} value={notes} onChange={(e) => setNotes(e.target.value)} />
          </label>
          <FormError message={save.error ? errorMessage(save.error) : null} />
          <Button variant="dark" className="self-start" disabled={save.isPending} onClick={() => save.mutate()}>
            Save rate card
          </Button>
        </>
      ) : card ? (
        <dl className="grid gap-x-6 gap-y-1 md:grid-cols-[auto_1fr]">
          {card.rates.map((rate) => (
            <div key={rate.machineType} className="contents">
              <dt className="text-muted">{rate.machineType}</dt>
              <dd>{money(rate.hourlyRate)} / hour</dd>
            </div>
          ))}
          <dt className="text-muted">Material handling</dt>
          <dd>{money(card.materialHandlingCost)}</dd>
          <dt className="text-muted">Capacity</dt>
          <dd>{card.capacityHoursPerMonth ?? '—'} hours / month</dd>
          <dt className="text-muted">Payment terms</dt>
          <dd>{card.paymentTermsDays ?? '—'} days</dd>
        </dl>
      ) : (
        <p className="text-muted">No rate card yet.</p>
      )}
      {data.canSeeRates && data.benchmark.length > 0 && (
        <div className="overflow-x-auto">
          <table className="data-table min-w-[560px]">
            <caption className="py-2 text-left text-xs text-muted">Benchmark: other vendors in the same tier</caption>
            <thead>
              <tr>
                <th scope="col">Machine type</th>
                <th scope="col">This vendor</th>
                <th scope="col">Vendors</th>
                <th scope="col">Min</th>
                <th scope="col">Median</th>
                <th scope="col">Max</th>
              </tr>
            </thead>
            <tbody>
              {data.benchmark.map((line) => (
                <tr key={line.machineType}>
                  <td>{line.machineType}</td>
                  <td className="font-semibold">{money(line.ownRate)}</td>
                  <td>{line.vendors}</td>
                  <td>{money(line.min)}</td>
                  <td>{money(line.median)}</td>
                  <td>{money(line.max)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {data.status === 'TECHNICALLY_APPROVED' && data.canManage && (
        <div className="flex flex-col gap-2 border-t border-line pt-3">
          <MissingList title="Before commercials can be agreed" items={data.rateCardMissing} />
          <FormError message={agree.error ? errorMessage(agree.error) : null} />
          <Button className="self-start" disabled={agree.isPending || data.rateCardMissing.length > 0} onClick={() => agree.mutate()}>
            Agree commercials
          </Button>
        </div>
      )}
    </div>
  )
}

function addYears(date: string, years: number): string {
  const [y, m, d] = date.split('-').map(Number)
  return `${y + years}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
}

function AgreementsCard({ data, vendorId, onDone }: Props<Commercials>) {
  const send = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendors/{id}/agreements/send', { params: { path: { id: vendorId } } })),
    onSuccess: () => onDone('NDA, SLA, QAP and confidentiality policy generated and sent to the vendor.'),
  })
  const renew = useMutation({
    mutationFn: async (kind: VendorAgreement['kind']) =>
      unwrap(await api.POST('/api/v1/vendors/{id}/agreements/{kind}/renew', { params: { path: { id: vendorId, kind } } })),
    onSuccess: () => onDone('Renewal sent to the vendor for signature.'),
  })
  const agreements = data.agreements.filter((agreement) => agreement.current || agreement.inForce)
  return (
    <div className="table-wrap">
      <div className="px-5 py-4">
        <h3 className="section-title">Agreements</h3>
        <p className="mt-1 text-xs text-muted">Open each signed copy, check every page is signed, then verify it with its validity dates or reject it.</p>
      </div>
      {agreements.length === 0 ? (
        <div className="flex flex-col gap-3 px-5 pb-5 text-sm">
          <p className="text-muted">
            {data.status === 'COMMERCIALS_AGREED'
              ? 'Ready to send. They are generated from the current templates (Settings → Document templates).'
              : 'Sent once commercials are agreed.'}
          </p>
          {data.status === 'COMMERCIALS_AGREED' && data.canManage && (
            <Button className="self-start" disabled={send.isPending} onClick={() => send.mutate()}>
              Send agreements
            </Button>
          )}
          <FormError message={send.error ? errorMessage(send.error) : null} />
        </div>
      ) : (
        <table className="data-table min-w-[900px]">
          <thead>
            <tr>
              <th scope="col">Agreement</th>
              <th scope="col">Status</th>
              <th scope="col">Signed copy</th>
              <th scope="col">Valid</th>
              <th scope="col">
                <span className="sr-only">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {agreements.map((agreement) => (
              <AgreementRow
                key={agreement.id}
                agreement={agreement}
                vendorId={vendorId}
                onDone={onDone}
                onRenew={() => renew.mutate(agreement.kind)}
                renewing={renew.isPending}
              />
            ))}
          </tbody>
        </table>
      )}
      {renew.error && (
        <div className="px-5 pb-4">
          <FormError message={errorMessage(renew.error)} />
        </div>
      )}
    </div>
  )
}

function AgreementRow({
  agreement,
  vendorId,
  onDone,
  onRenew,
  renewing,
}: {
  agreement: VendorAgreement
  vendorId: string
  onDone: (message?: string) => void
  onRenew: () => void
  renewing: boolean
}) {
  const [approving, setApproving] = useState(false)
  const [from, setFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [until, setUntil] = useState(() => addYears(new Date().toISOString().slice(0, 10), 3))
  const decide = useMutation({
    mutationFn: async (body: Schemas['VendorAgreementDecisionInput']) =>
      unwrap(
        await api.POST('/api/v1/vendors/{id}/agreements/{agreementId}/decision', {
          params: { path: { id: vendorId, agreementId: agreement.id } },
          body,
        }),
      ),
    onSuccess: (_, body) => {
      setApproving(false)
      onDone(body.approve ? `${agreement.title} verified.` : `${agreement.title} returned to the vendor.`)
    },
  })
  const state = vendorAgreementState(agreement)
  return (
    <tr>
      <td>
        <div className="font-semibold">{agreement.title}</div>
        <div className="text-xs text-muted">
          Revision {agreement.revision} · template v{agreement.templateVersion} ·{' '}
          <FileLink fileId={agreement.generatedFileId} fileName={agreement.generatedFileName ?? 'Generated PDF'} />
        </div>
      </td>
      <td>
        <StatusChip label={state.label} tone={state.tone} />
        {agreement.status === 'REJECTED' && agreement.rejectionReason && (
          <div className="mt-1 max-w-[220px] text-xs text-[#8E1F1F]">{agreement.rejectionReason}</div>
        )}
      </td>
      <td className="max-w-[220px]">
        {agreement.signedFileId ? (
          <>
            <FileLink fileId={agreement.signedFileId} fileName={agreement.signedFileName ?? 'Signed copy'} />
            <div className="text-xs text-muted">{formatDateTime(agreement.signedUploadedAt)}</div>
          </>
        ) : (
          <span className="text-sm text-muted">Not uploaded</span>
        )}
      </td>
      <td className="text-sm">{agreement.validFrom ? `${formatDate(agreement.validFrom)} – ${formatDate(agreement.validUntil)}` : '—'}</td>
      <td>
        <div className="flex flex-col items-end gap-2">
          {agreement.canDecide && !approving && (
            <div className="flex flex-wrap justify-end gap-2">
              <Button variant="secondary" className="h-9 min-h-9" onClick={() => setApproving(true)}>
                Verify
              </Button>
              <ReasonAction
                label="Reject"
                prompt="What is wrong with the signed copy? The vendor will see this."
                confirmLabel="Reject signed copy"
                pending={decide.isPending}
                onConfirm={(reason) => decide.mutate({ approve: false, reason })}
              />
            </div>
          )}
          {approving && (
            <div className="flex w-full flex-col gap-2 rounded-lg border border-line bg-page p-3">
              <div className="grid grid-cols-2 gap-2">
                <label className="block text-[13px] font-semibold text-label">
                  Valid from
                  <input type="date" className={inputClass} value={from} onChange={(event) => setFrom(event.target.value)} />
                </label>
                <label className="block text-[13px] font-semibold text-label">
                  Valid until
                  <input type="date" className={inputClass} value={until} onChange={(event) => setUntil(event.target.value)} />
                </label>
              </div>
              <div className="flex gap-2">
                <Button variant="dark" className="h-9 min-h-9" disabled={decide.isPending} onClick={() => decide.mutate({ approve: true, validFrom: from, validUntil: until })}>
                  Verify agreement
                </Button>
                <Button variant="secondary" className="h-9 min-h-9" onClick={() => setApproving(false)}>
                  Cancel
                </Button>
              </div>
            </div>
          )}
          {agreement.canRenew && (
            <Button variant="secondary" className="h-9 min-h-9" disabled={renewing} onClick={onRenew}>
              Start renewal
            </Button>
          )}
          <FormError message={decide.error ? errorMessage(decide.error) : null} />
        </div>
      </td>
    </tr>
  )
}

function ActivationCard({ data, vendorId, onDone }: Props<Commercials>) {
  const activate = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendors/{id}/activate', { params: { path: { id: vendorId } } })),
    onSuccess: (result) => onDone(`Vendor activated: Vendor ID ${result.vendorNumber}. They start as a pilot vendor.`),
  })
  if (data.vendorNumber) {
    return (
      <div className="card flex flex-wrap items-center gap-3 text-sm">
        <h3 className="section-title">Vendor ID {data.vendorNumber}</h3>
        <span className="text-muted">active since {formatDate(data.activatedAt)}</span>
        {data.pilot && <StatusChip label="Pilot: low-risk jobs only, one at a time" tone="orange" />}
      </div>
    )
  }
  if (data.status !== 'AGREEMENTS_SIGNED') return null
  const ready = data.activationMissing.length === 0
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h3 className="section-title">Activation</h3>
      {ready ? (
        <p>Everything is in place. Activating issues the Vendor ID; the vendor starts as a pilot vendor.</p>
      ) : (
        <MissingList title="Before activation" items={data.activationMissing} />
      )}
      <FormError message={activate.error ? errorMessage(activate.error) : null} />
      {data.canManage && (
        <Button variant="dark" className="self-start" disabled={!ready || activate.isPending} onClick={() => activate.mutate()}>
          Activate vendor
        </Button>
      )}
    </div>
  )
}
