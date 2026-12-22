import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { FileLink } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { choiceClass, FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import {
  agreementStatus,
  paymentTermsLabel,
  PROCESSES,
  processLabel,
  visibleAgreements,
  type Account,
  type AgreementView,
  type Process,
} from '../../lib/account'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { ReasonAction } from './ReviewParts'

type Detail = Schemas['CustomerDetail']
type NeedsProfileInput = Schemas['NeedsProfileInput']

const AFTER_KYC = ['KYC_VERIFIED', 'PROFILED', 'AGREEMENTS_PENDING', 'ACCOUNT_ACTIVE', 'FIRST_ORDER_IN_PROGRESS', 'ACTIVE_VERIFIED_PARTNER', 'SUSPENDED']

/**
 * Account set-up of one customer in the back office (EP-07, EP-08): needs profile, RM and engineer,
 * payment terms, NDA and MSA, and activation.
 */
export function CustomerAccountPanel({ customerId, detail }: { customerId: string; detail: Detail }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const account = detail.account
  const update = (data: Account, message?: string) => {
    queryClient.setQueryData<Detail>(['customer', customerId], (old) => (old ? { ...old, account: data } : old))
    void queryClient.invalidateQueries({ queryKey: ['customer', customerId] })
    void queryClient.invalidateQueries({ queryKey: ['customers'] })
    if (message) setNotice(message)
  }

  if (!AFTER_KYC.includes(account.status)) return null
  const path = { params: { path: { id: customerId } } }

  return (
    <section className="flex flex-col gap-6" aria-labelledby="account-setup">
      <div>
        <h2 id="account-setup" className="text-lg font-semibold text-ink">
          Account set-up
        </h2>
        <p className="text-sm text-muted">
          {account.customerNumber
            ? `Customer ID ${account.customerNumber} · active since ${formatDate(account.activatedAt)}`
            : 'Profile the customer, assign the team, send the agreements, then activate.'}
        </p>
      </div>
      <Notice message={notice} />
      <div className="grid gap-6 lg:grid-cols-2">
        <NeedsProfileCard account={account} customerId={customerId} onSaved={update} />
        <div className="flex flex-col gap-6">
          <AssignmentCard account={account} customerId={customerId} onSaved={update} />
          <div className="card text-sm">
            <h3 className="section-title">Payment terms</h3>
            <p className="mt-2">
              <strong>{paymentTermsLabel(account.paymentTerms.terms)}</strong>
              {account.paymentTerms.acceptedAt && (
                <span className="text-muted"> · chosen by the customer {formatDate(account.paymentTerms.acceptedAt)}</span>
              )}
            </p>
            {!account.paymentTerms.terms && (
              <p className="mt-1 text-xs text-muted">The customer chooses these in the portal (Terms &amp; agreements).</p>
            )}
          </div>
        </div>
      </div>
      <AgreementsCard account={account} customerId={customerId} onSaved={update} path={path} />
      <ActivationCard account={account} customerId={customerId} onSaved={update} />
    </section>
  )
}

type SaveProps = { account: Account; customerId: string; onSaved: (data: Account, message?: string) => void }

function NeedsProfileCard({ account, customerId, onSaved }: SaveProps) {
  const existing = account.needsProfile
  const [editing, setEditing] = useState(!existing && account.canManage)
  const [form, setForm] = useState<NeedsProfileInput>(() => ({
    processes: existing?.processes ?? [],
    otherProcess: existing?.otherProcess ?? '',
    materials: existing?.materials ?? '',
    monthlyVolume: existing?.monthlyVolume ?? '',
    batchSize: existing?.batchSize ?? '',
    tolerances: existing?.tolerances ?? '',
    notes: existing?.notes ?? '',
  }))
  const save = useMutation({
    mutationFn: async () =>
      unwrap(await api.PUT('/api/v1/customers/{id}/needs-profile', { params: { path: { id: customerId } }, body: form })),
    onSuccess: (data) => {
      setEditing(false)
      onSaved(data, 'Needs profile saved.')
    },
  })
  const toggle = (process: Process) =>
    setForm((old) => ({
      ...old,
      processes: old.processes.includes(process) ? old.processes.filter((p) => p !== process) : [...old.processes, process],
    }))
  const text = (key: Exclude<keyof NeedsProfileInput, 'processes'>, label: string, multiline = false) => (
    <label className="block text-[13px] font-semibold text-label">
      {label}
      {multiline ? (
        <textarea
          className={`${inputClass} h-20 py-2`}
          value={form[key] ?? ''}
          onChange={(event) => setForm({ ...form, [key]: event.target.value })}
        />
      ) : (
        <input className={inputClass} value={form[key] ?? ''} onChange={(event) => setForm({ ...form, [key]: event.target.value })} />
      )}
    </label>
  )

  return (
    <div className="card flex flex-col gap-3">
      <div className="flex items-center justify-between gap-3">
        <h3 className="section-title">Needs profile</h3>
        {!editing && account.canManage && (
          <button type="button" className="link-button" onClick={() => setEditing(true)}>
            {existing ? 'Edit' : 'Fill in'}
          </button>
        )}
      </div>
      {!editing && !existing && <p className="text-sm text-muted">Not filled in yet.</p>}
      {!editing && existing && (
        <dl className="grid gap-x-6 gap-y-2 text-sm md:grid-cols-[auto_1fr]">
          <dt className="text-muted">Processes</dt>
          <dd>
            {existing.processes.map(processLabel).join(', ')}
            {existing.otherProcess ? ` (${existing.otherProcess})` : ''}
          </dd>
          <dt className="text-muted">Materials</dt>
          <dd>{existing.materials || '—'}</dd>
          <dt className="text-muted">Monthly volume</dt>
          <dd>{existing.monthlyVolume || '—'}</dd>
          <dt className="text-muted">Batch size</dt>
          <dd>{existing.batchSize || '—'}</dd>
          <dt className="text-muted">Tolerances</dt>
          <dd>{existing.tolerances || '—'}</dd>
          <dt className="text-muted">Notes</dt>
          <dd className="whitespace-pre-line">{existing.notes || '—'}</dd>
        </dl>
      )}
      {editing && (
        <form
          className="flex flex-col gap-3"
          onSubmit={(event) => {
            event.preventDefault()
            save.mutate()
          }}
        >
          <fieldset>
            <legend className="text-[13px] font-semibold text-label">Processes needed</legend>
            <div className="mt-1.5 grid grid-cols-2 gap-2 md:grid-cols-3">
              {PROCESSES.map((process) => (
                <label key={process.value} className={choiceClass}>
                  <input type="checkbox" checked={form.processes.includes(process.value)} onChange={() => toggle(process.value)} />
                  {process.label}
                </label>
              ))}
            </div>
          </fieldset>
          {form.processes.includes('OTHER') && text('otherProcess', 'Other process')}
          {text('materials', 'Materials')}
          <div className="grid gap-3 md:grid-cols-2">
            {text('monthlyVolume', 'Monthly volume')}
            {text('batchSize', 'Typical batch size')}
          </div>
          {text('tolerances', 'Tolerances')}
          {text('notes', 'Notes', true)}
          <FormError message={save.error ? errorMessage(save.error) : null} />
          <div className="flex gap-2">
            <Button type="submit" disabled={save.isPending || form.processes.length === 0}>
              Save profile
            </Button>
            {existing && (
              <Button type="button" variant="secondary" onClick={() => setEditing(false)}>
                Cancel
              </Button>
            )}
          </div>
        </form>
      )}
    </div>
  )
}

function AssignmentCard({ account, customerId, onSaved }: SaveProps) {
  const [editing, setEditing] = useState(false)
  const [rm, setRm] = useState(account.relationshipManager?.userId ?? '')
  const [engineer, setEngineer] = useState(account.engineer?.userId ?? '')
  const candidates = useQuery({
    queryKey: ['assignment-candidates'],
    queryFn: async () => unwrap(await api.GET('/api/v1/customers/assignment-candidates')),
    enabled: editing,
  })
  const path = { params: { path: { id: customerId } } }
  const assign = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/customers/{id}/assignment', {
          ...path,
          body: { rmUserId: rm || undefined, engineerUserId: engineer || undefined },
        }),
      ),
    onSuccess: (data) => {
      setEditing(false)
      onSaved(data, 'Team assigned. The customer sees them on their dashboard.')
    },
  })
  const auto = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/customers/{id}/assignment/auto', path)),
    onSuccess: (data) => onSaved(data, 'Assigned to whoever has the fewest customers.'),
  })
  const unfilled = !account.relationshipManager || !account.engineer
  const select = (
    label: string,
    value: string,
    onChange: (value: string) => void,
    options?: Schemas['Candidate'][],
  ) => (
    <label className="block text-[13px] font-semibold text-label">
      {label}
      <select className={inputClass} value={value} onChange={(event) => onChange(event.target.value)}>
        <option value="">Choose…</option>
        {options?.map((candidate) => (
          <option key={candidate.userId} value={candidate.userId}>
            {candidate.name} ({candidate.load} customer{candidate.load === 1 ? '' : 's'})
          </option>
        ))}
      </select>
    </label>
  )

  return (
    <div className="card flex flex-col gap-3 text-sm">
      <div className="flex items-center justify-between gap-3">
        <h3 className="section-title">Relationship team</h3>
        {!editing && account.canManage && (
          <button type="button" className="link-button" onClick={() => setEditing(true)}>
            Change
          </button>
        )}
      </div>
      {!editing && (
        <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
          <dt className="text-muted">Relationship manager</dt>
          <dd>{account.relationshipManager ? `${account.relationshipManager.name} · ${account.relationshipManager.email}` : '—'}</dd>
          <dt className="text-muted">Technical sales engineer</dt>
          <dd>{account.engineer ? `${account.engineer.name} · ${account.engineer.email}` : '—'}</dd>
        </dl>
      )}
      {editing && (
        <div className="flex flex-col gap-3">
          {candidates.isPending && <p className="text-muted">Loading people…</p>}
          {candidates.error && <FormError message={errorMessage(candidates.error)} />}
          {select('Relationship manager', rm, setRm, candidates.data?.relationshipManagers)}
          {select('Technical sales engineer', engineer, setEngineer, candidates.data?.engineers)}
          <FormError message={assign.error ? errorMessage(assign.error) : null} />
          <div className="flex gap-2">
            <Button disabled={assign.isPending || (!rm && !engineer)} onClick={() => assign.mutate()}>
              Save
            </Button>
            <Button variant="secondary" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </div>
      )}
      {!editing && account.canManage && unfilled && (
        <div>
          <Button variant="secondary" className="h-9 min-h-9" disabled={auto.isPending} onClick={() => auto.mutate()}>
            Auto-assign by load
          </Button>
          <FormError message={auto.error ? errorMessage(auto.error) : null} />
        </div>
      )}
    </div>
  )
}

function AgreementsCard({ account, customerId, onSaved, path }: SaveProps & { path: { params: { path: { id: string } } } }) {
  const [showAll, setShowAll] = useState(false)
  const send = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/customers/{id}/agreements/send', path)),
    onSuccess: (data) => onSaved(data, 'NDA and MSA generated and sent to the customer for signature.'),
  })
  const renew = useMutation({
    mutationFn: async (kind: 'NDA' | 'MSA') =>
      unwrap(await api.POST('/api/v1/customers/{id}/agreements/{kind}/renew', { params: { path: { id: customerId, kind } } })),
    onSuccess: (data) => onSaved(data, 'Renewal sent to the customer for signature.'),
  })
  const agreements = showAll ? account.agreements : visibleAgreements(account.agreements)
  const canSend = account.canManage && account.status === 'PROFILED'

  return (
    <div className="table-wrap">
      <div className="flex flex-wrap items-start justify-between gap-3 px-5 py-4">
        <div>
          <h3 className="section-title">NDA and MSA</h3>
          <p className="mt-1 text-xs text-muted">
            Open the signed copy, check every page is signed, then verify it with its validity dates or reject it.
          </p>
        </div>
        {account.agreements.length > agreements.length || showAll ? (
          <button type="button" className="link-button" onClick={() => setShowAll(!showAll)}>
            {showAll ? 'Show current only' : 'Show all revisions'}
          </button>
        ) : null}
      </div>
      {account.agreements.length === 0 ? (
        <div className="flex flex-col gap-3 px-5 pb-5 text-sm">
          <p className="text-muted">
            {account.status === 'KYC_VERIFIED'
              ? 'Save the needs profile first; then the agreements can be sent.'
              : 'Not sent yet. They are generated from the current templates (Settings → Templates).'}
          </p>
          {canSend && (
            <div>
              <Button disabled={send.isPending} onClick={() => send.mutate()}>
                Send NDA and MSA
              </Button>
            </div>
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
                customerId={customerId}
                today={account.today}
                onSaved={onSaved}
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

function addYears(date: string, years: number): string {
  const [y, m, d] = date.split('-').map(Number)
  return `${y + years}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
}

function AgreementRow({
  agreement,
  customerId,
  today,
  onSaved,
  onRenew,
  renewing,
}: {
  agreement: AgreementView
  customerId: string
  today: string
  onSaved: (data: Account, message?: string) => void
  onRenew: () => void
  renewing: boolean
}) {
  const [approving, setApproving] = useState(false)
  const [from, setFrom] = useState(today)
  const [until, setUntil] = useState(addYears(today, 3))
  const decide = useMutation({
    mutationFn: async (body: Schemas['AgreementDecisionInput']) =>
      unwrap(
        await api.POST('/api/v1/customers/{id}/agreements/{agreementId}/decision', {
          params: { path: { id: customerId, agreementId: agreement.id } },
          body,
        }),
      ),
    onSuccess: (data, body) => {
      setApproving(false)
      onSaved(data, body.approve ? `${agreement.title} verified.` : `${agreement.title} returned to the customer.`)
    },
  })
  const state = agreementStatus(agreement)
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
        {agreement.rejectionReason && agreement.status === 'REJECTED' && (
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
      <td className="text-sm">
        {agreement.validFrom ? `${formatDate(agreement.validFrom)} – ${formatDate(agreement.validUntil)}` : '—'}
      </td>
      <td>
        <div className="flex flex-col items-end gap-2">
          {agreement.canDecide && !approving && (
            <div className="flex flex-wrap justify-end gap-2">
              <Button variant="secondary" className="h-9 min-h-9" onClick={() => setApproving(true)}>
                Verify
              </Button>
              <ReasonAction
                label="Reject"
                prompt="What is wrong with the signed copy? The customer will see this."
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
                <Button
                  variant="dark"
                  className="h-9 min-h-9"
                  disabled={decide.isPending}
                  onClick={() => decide.mutate({ approve: true, validFrom: from, validUntil: until })}
                >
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

function ActivationCard({ account, customerId, onSaved }: SaveProps) {
  const activate = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/customers/{id}/activate', { params: { path: { id: customerId } } })),
    onSuccess: (data) => onSaved(data, `Account activated: Customer ID ${data.customerNumber}. The customer has been welcomed by email.`),
  })
  if (account.customerNumber || account.status !== 'AGREEMENTS_PENDING') return null
  const ready = account.activationMissing.length === 0
  return (
    <div className="card flex flex-col gap-3">
      <h3 className="section-title">Activation</h3>
      {ready ? (
        <p className="text-sm">Everything is in place. Activating issues the Customer ID and opens RFQs.</p>
      ) : (
        <MissingList title="Before activation" items={account.activationMissing} />
      )}
      <FormError message={activate.error ? errorMessage(activate.error) : null} />
      {account.canManage && (
        <div>
          <Button variant="dark" disabled={!ready || activate.isPending} onClick={() => activate.mutate()}>
            Activate account
          </Button>
        </div>
      )}
    </div>
  )
}
