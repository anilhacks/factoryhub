import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { FileLink } from '../../components/files/FileUpload'
import { SearchBox } from '../../components/ui/SearchBox'
import { Button } from '../../components/ui/Button'
import { choiceClass, FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { useListFilters } from '../../lib/listFilters'
import { claimStatus, formatDate, formatDateTime, formatSize, vendorStatusTone } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { HistoryCard, ReasonAction, TaxCheckCard } from './ReviewParts'
import { VendorValidationPanel } from './VendorValidationPanel'

type Detail = Schemas['VendorDetail']

const STATUSES: { value: string; label: string }[] = [
  { value: '', label: 'All statuses' },
  { value: 'APPLIED', label: 'Applied' },
  { value: 'DOCUMENTS_INCOMPLETE', label: 'Documents incomplete' },
  { value: 'DESK_SCREENED', label: 'Desk screened' },
  { value: 'SITE_VISIT_SCHEDULED', label: 'Site visit scheduled' },
  { value: 'LOCATION_FLAGGED', label: 'Location flagged' },
  { value: 'LOCATION_VERIFIED', label: 'Location verified' },
  { value: 'PRE_QUALIFIED', label: 'Pre-qualified' },
  { value: 'TECHNICAL_AUDIT', label: 'Technical audit' },
  { value: 'CAPA_REQUESTED', label: 'CAPA requested' },
  { value: 'TECHNICALLY_APPROVED', label: 'Technically approved' },
  { value: 'COMMERCIALS_AGREED', label: 'Commercials agreed' },
  { value: 'AGREEMENT_ON_HOLD', label: 'Agreement on hold' },
  { value: 'AGREEMENTS_SIGNED', label: 'Agreements signed' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'SUSPENDED', label: 'Suspended' },
]

/** Vendors and where they are in onboarding (EP-09). */
export function VendorsPage() {
  const { status, q, setStatus, setQ } = useListFilters()
  const vendors = useQuery({
    queryKey: ['vendors', status, q],
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/vendors', {
          params: { query: { ...(status ? { status: status as never } : {}), ...(q ? { q } : {}) } },
        }),
      ),
    placeholderData: keepPreviousData,
  })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Vendors</h1>
        <p className="page-sub">Vendor applications and approved vendors, newest first.</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox
          className="min-w-64 flex-1"
          label="Search"
          value={q}
          onSearch={setQ}
          placeholder="Company, vendor ID, GSTIN, PAN, city, contact name, email or mobile"
        />
        <label className="text-[13px] font-semibold text-label">
          Status
          <select className={`${inputClass} w-64`} value={status} onChange={(event) => setStatus(event.target.value)}>
            {STATUSES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="table-wrap">
        {vendors.isPending && <p className="p-5 text-sm text-muted">Loading vendors…</p>}
        {vendors.isError && (
          <div className="p-5">
            <FormError message={errorMessage(vendors.error)} />
          </div>
        )}
        {vendors.data && vendors.data.length === 0 && (
          <p className="p-5 text-sm text-muted">{q ? `No vendors match “${q}”.` : 'No vendors here.'}</p>
        )}
        {vendors.data && vendors.data.length > 0 && (
          <table className="data-table min-w-[860px]">
            <thead>
              <tr>
                <th scope="col">Company</th>
                <th scope="col">GSTIN</th>
                <th scope="col">Factory</th>
                <th scope="col">Status</th>
                <th scope="col">Tier</th>
                <th scope="col">Submitted</th>
              </tr>
            </thead>
            <tbody>
              {vendors.data.map((vendor) => (
                <tr key={vendor.id}>
                  <td>
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={vendor.id}>
                      {vendor.companyName}
                    </Link>
                    {vendor.possibleDuplicate && (
                      <span className="ml-2">
                        <StatusChip label="Possible duplicate" tone="orange" />
                      </span>
                    )}
                  </td>
                  <td className="font-mono text-xs">{vendor.gstin}</td>
                  <td>{vendor.factoryLocation}</td>
                  <td>
                    <StatusChip label={vendor.statusName} tone={vendorStatusTone(vendor.status)} />
                  </td>
                  <td>{vendor.tierName ?? '—'}</td>
                  <td>{formatDate(vendor.submittedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/** Desk screening of one vendor (ST-09.4, ST-09.5): tax IDs, machine claims, skills and tier, then decide. */
export function VendorScreeningPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['vendor', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendors/{id}', { params: { path: { id } } })),
  })
  const update = (data: Detail) => {
    queryClient.setQueryData(['vendor', id], data)
    void queryClient.invalidateQueries({ queryKey: ['vendors'] })
  }
  const path = { params: { path: { id } } }
  const recheck = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendors/{id}/screening/tax-id-check', path)),
    onSuccess: update,
  })
  const claim = useMutation({
    mutationFn: async ({ machineId, accept, note }: { machineId: string; accept: boolean; note?: string }) =>
      unwrap(
        await api.POST('/api/v1/vendors/{id}/machines/{machineId}/claim', {
          params: { path: { id, machineId } },
          body: { accept, note },
        }),
      ),
    onSuccess: update,
  })
  const decide = useMutation({
    mutationFn: async ({ kind, reason }: { kind: 'complete' | 'return' | 'reject'; reason?: string }) => {
      if (kind === 'complete') return unwrap(await api.POST('/api/v1/vendors/{id}/screening/complete', path))
      if (kind === 'return') return unwrap(await api.POST('/api/v1/vendors/{id}/return', { ...path, body: { reason: reason! } }))
      return unwrap(await api.POST('/api/v1/vendors/{id}/reject', { ...path, body: { reason: reason! } }))
    },
    onSuccess: (data, { kind }) => {
      update(data)
      setNotice(
        kind === 'complete'
          ? 'Desk screening complete. The vendor moves on to the site visit.'
          : kind === 'return'
            ? 'Application returned to the vendor with your note.'
            : 'Application rejected. The vendor has been told by email.',
      )
    },
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading vendor…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const { vendor, application, screening, history, actions } = detail.data
  const awaiting = screening.awaitingScreening

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <Link to=".." relative="path" className="text-sm text-muted hover:underline">
            ← Vendors
          </Link>
          <h1 className="page-title mt-1">{vendor.companyName}</h1>
          <p className="page-sub">
            GSTIN {vendor.gstin} · {vendor.factoryLocation} · submitted {formatDate(vendor.submittedAt)}
          </p>
        </div>
        <StatusChip label={vendor.statusName} tone={vendorStatusTone(vendor.status)} />
      </div>
      {detail.data.duplicateReason && (
        <div className="card border-[#F6CFB2] bg-[#FDEBDD]/40 text-sm">
          <strong>Possible duplicate:</strong> {detail.data.duplicateReason}
        </div>
      )}
      <Notice message={notice} />

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="card flex flex-col gap-2 text-sm">
          <h2 className="section-title">Application</h2>
          <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
            <dt className="text-muted">Legal name</dt>
            <dd>{application.legalName || '—'}</dd>
            <dt className="text-muted">PAN</dt>
            <dd className="font-mono">{application.pan || '—'}</dd>
            <dt className="text-muted">Udyam</dt>
            <dd className="font-mono">{application.udyamNumber || '—'}</dd>
            <dt className="text-muted">Factory</dt>
            <dd>
              {[application.factoryAddress, application.factoryCity, application.factoryState, application.factoryPincode]
                .filter(Boolean)
                .join(', ') || '—'}
            </dd>
            <dt className="text-muted">Bank</dt>
            <dd>
              {application.bankAccountName || '—'} · {application.bankAccountNumber || '—'} · {application.bankIfsc || '—'} ·{' '}
              {application.bankName || '—'}
            </dd>
            <dt className="text-muted">Contacts</dt>
            <dd className="flex flex-col gap-1">
              {application.contacts.map((contact) => (
                <span key={contact.email}>
                  <strong>{contact.name}</strong>
                  {contact.designation && `, ${contact.designation}`} · {contact.email} · {contact.mobile}
                </span>
              ))}
            </dd>
          </dl>
          {application.missing.length > 0 && <MissingList title="Missing from the application" items={application.missing} />}
        </div>
        <TaxCheckCard
          check={{ ...screening, checkedAt: screening.taxIdsCheckedAt }}
          legalName={application.legalName}
          gstin={vendor.gstin}
          pan={application.pan}
          onRun={awaiting ? () => recheck.mutate() : undefined}
          running={recheck.isPending}
          error={recheck.error ? errorMessage(recheck.error) : null}
        />
      </div>

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Documents</h2>
        </div>
        <table className="data-table min-w-[640px]">
          <thead>
            <tr>
              <th scope="col">Document</th>
              <th scope="col">File</th>
              <th scope="col">Uploaded</th>
            </tr>
          </thead>
          <tbody>
            {application.documents.map((item) => (
              <tr key={item.code}>
                <td className="font-semibold">
                  {item.name}
                  {!item.mandatory && <span className="ml-1 text-xs font-normal text-muted">(optional)</span>}
                </td>
                <td className="max-w-[300px]">
                  {item.document ? (
                    <>
                      <FileLink fileId={item.document.fileId} fileName={item.document.fileName} />
                      <span className="ml-2 text-xs text-muted">{formatSize(item.document.sizeBytes)}</span>
                    </>
                  ) : (
                    <span className="text-sm text-muted">Not uploaded</span>
                  )}
                </td>
                <td>{formatDateTime(item.document?.uploadedAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Machine claims</h2>
          <p className="mt-1 text-xs text-muted">Accept each claim, or query it with a note the vendor will see.</p>
        </div>
        {application.machines.length === 0 ? (
          <p className="px-5 pb-5 text-sm text-muted">No machines listed.</p>
        ) : (
          <table className="data-table min-w-[900px]">
            <thead>
              <tr>
                <th scope="col">Machine</th>
                <th scope="col">Qty</th>
                <th scope="col">Bed size</th>
                <th scope="col">Precision</th>
                <th scope="col">Check</th>
                <th scope="col">
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {application.machines.map((machine) => {
                const state = claimStatus(machine.claimStatus)
                return (
                  <tr key={machine.id}>
                    <td>
                      <div className="font-semibold">{machine.machineType}</div>
                      <div className="text-xs text-muted">
                        {machine.make} {machine.model}
                      </div>
                    </td>
                    <td>{machine.quantity}</td>
                    <td>{machine.bedSize ?? '—'}</td>
                    <td>{machine.precision ?? '—'}</td>
                    <td>
                      <StatusChip label={state.label} tone={state.tone} />
                      {machine.claimNote && <div className="mt-1 max-w-[220px] text-xs text-body">{machine.claimNote}</div>}
                    </td>
                    <td>
                      {awaiting && (
                        <div className="flex flex-wrap justify-end gap-2">
                          {machine.claimStatus !== 'ACCEPTED' && (
                            <Button
                              variant="secondary"
                              className="h-9 min-h-9"
                              disabled={claim.isPending}
                              onClick={() => claim.mutate({ machineId: machine.id, accept: true })}
                            >
                              Accept
                            </Button>
                          )}
                          <ReasonAction
                            label="Query"
                            prompt="What needs checking about this machine?"
                            confirmLabel="Query claim"
                            pending={claim.isPending}
                            onConfirm={(note) => claim.mutate({ machineId: machine.id, accept: false, note })}
                          />
                        </div>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        )}
        {claim.error && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(claim.error)} />
          </div>
        )}
      </div>

      <ScreeningForm key={`${vendor.status}-${screening.tierId ?? ''}-${screening.note ?? ''}`} id={id} screening={screening} editable={awaiting} onSaved={update} />

      {(actions.includes('complete-desk-screening') || actions.includes('return-application') || actions.includes('reject-application')) && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Decision</h2>
          {awaiting && <MissingList title="Before completing the screening" items={screening.open} />}
          <FormError message={decide.error ? errorMessage(decide.error) : null} />
          <div className="flex flex-wrap gap-2">
            {actions.includes('complete-desk-screening') && (
              <Button disabled={decide.isPending || screening.open.length > 0} onClick={() => decide.mutate({ kind: 'complete' })}>
                Complete desk screening
              </Button>
            )}
            {actions.includes('return-application') && (
              <ReasonAction
                label="Return to vendor"
                prompt="What should the vendor correct or add? They will see this note."
                confirmLabel="Return application"
                pending={decide.isPending}
                onConfirm={(reason) => decide.mutate({ kind: 'return', reason })}
              />
            )}
            {actions.includes('reject-application') && (
              <ReasonAction
                label="Reject"
                prompt="Why is this application rejected? The vendor will be told."
                confirmLabel="Reject application"
                pending={decide.isPending}
                onConfirm={(reason) => decide.mutate({ kind: 'reject', reason })}
              />
            )}
          </div>
        </div>
      )}

      <VendorValidationPanel vendorId={id} status={vendor.status} />

      <HistoryCard entries={history} />
    </section>
  )
}

function ScreeningForm({
  id,
  screening,
  editable,
  onSaved,
}: {
  id: string
  screening: Schemas['Screening']
  editable: boolean
  onSaved: (data: Detail) => void
}) {
  const [skillIds, setSkillIds] = useState(screening.skills.filter((skill) => skill.selected).map((skill) => skill.id))
  const [tierId, setTierId] = useState(screening.tierId ?? '')
  const [note, setNote] = useState(screening.note ?? '')
  const [saved, setSaved] = useState(false)
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/vendors/{id}/screening', {
          params: { path: { id } },
          body: { skillIds, tierId: tierId || undefined, note: note.trim() || undefined },
        }),
      ),
    onSuccess: (data) => {
      onSaved(data)
      setSaved(true)
    },
  })
  const toggle = (skillId: string) => {
    setSaved(false)
    setSkillIds((current) => (current.includes(skillId) ? current.filter((s) => s !== skillId) : [...current, skillId]))
  }
  return (
    <div className="card flex flex-col gap-4">
      <h2 className="section-title">Skills and tier</h2>
      <fieldset disabled={!editable}>
        <legend className="text-[13px] font-semibold text-label">Core skills</legend>
        <div className="mt-1.5 flex flex-wrap gap-2">
          {screening.skills.map((skill) => (
            <label key={skill.id} className={choiceClass}>
              <input type="checkbox" checked={skillIds.includes(skill.id)} onChange={() => toggle(skill.id)} /> {skill.name}
            </label>
          ))}
        </div>
      </fieldset>
      <div className="grid gap-4 md:grid-cols-[280px_1fr]">
        <label className="block text-[13px] font-semibold text-label">
          Machining tier
          <select
            className={inputClass}
            disabled={!editable || screening.tiers.length === 0}
            value={tierId}
            onChange={(event) => {
              setSaved(false)
              setTierId(event.target.value)
            }}
          >
            <option value="">{screening.tiers.length === 0 ? 'No tiers set up yet' : 'Not set'}</option>
            {screening.tiers.map((tier) => (
              <option key={tier.id} value={tier.id}>
                {tier.name}
              </option>
            ))}
          </select>
          {screening.tiers.length === 0 && (
            <span className="mt-1 block text-xs font-normal text-muted">Tier definitions are open (O-09); add them in Settings.</span>
          )}
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Screening note
          <textarea
            className={`${inputClass} h-24 py-2`}
            disabled={!editable}
            value={note}
            onChange={(event) => {
              setSaved(false)
              setNote(event.target.value)
            }}
          />
        </label>
      </div>
      {editable && (
        <div className="flex flex-wrap items-center gap-3">
          <Button variant="dark" className="h-9 min-h-9" disabled={save.isPending} onClick={() => save.mutate()}>
            Save screening
          </Button>
          {saved && <span className="text-sm text-[#22602D]">Saved</span>}
          <FormError message={save.error ? errorMessage(save.error) : null} />
        </div>
      )}
    </div>
  )
}
