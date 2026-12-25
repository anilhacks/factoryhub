import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { formatInr, INVITE_STATES, VENDOR_FEASIBILITY } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { ReasonAction } from './ReviewParts'

type Panel = Schemas['RfqVendorPanel']
type Invite = Schemas['RfqVendorInvite']

/**
 * The RFQ's vendors (EP-17), staff only: the shortlist by skills (ST-17.1), invites with a due date once parts
 * are reviewed and drawings released (ST-17.2), the quotes side by side and the vendor chosen per part, or
 * closing the RFQ as not quoted (ST-17.5). Never shown to customers (FR-CF-02).
 */
export function VendorsPanel({ rfqId, onStatusChange }: { rfqId: string; onStatusChange: () => void }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const panel = useQuery({
    queryKey: ['rfq-vendors', rfqId],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/vendors', { params: { path: { id: rfqId } } })),
  })
  const update = (data: Panel, message?: string) => {
    queryClient.setQueryData(['rfq-vendors', rfqId], data)
    onStatusChange()
    setNotice(message ?? null)
  }
  const noQuote = useMutation({
    mutationFn: async (reason: string) =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/no-quote', { params: { path: { id: rfqId } }, body: { reason } })),
    onSuccess: (data) => update(data, 'The RFQ is closed as not quoted. The client and the invited vendors have been told.'),
  })

  if (panel.isPending) return null
  if (panel.isError) return <FormError message={errorMessage(panel.error)} />
  const view = panel.data
  const active = view.status === 'IN_REVIEW' || view.status === 'SENT_TO_VENDORS' || view.invites.length > 0
  if (!active) return null

  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Vendors</h2>
          <p className="mt-1 text-xs text-muted">
            {view.refNo ? `Vendors know this RFQ only as ${view.refNo}. ` : ''}
            {view.released
              ? view.releaseCurrent
                ? `Drawings release ${view.releaseNo} is current.`
                : `Drawings release ${view.releaseNo} is out of date: a part changed since.`
              : 'No anonymised drawings released yet.'}{' '}
            Vendor names are for factoryHub only; the client never sees them.
          </p>
        </div>
        {view.canCompare && (
          <ReasonAction
            label="Close as not quoted"
            prompt="Why is factoryHub not quoting? The client will see this; no vendor is named."
            confirmLabel="Close as not quoted"
            pending={noQuote.isPending}
            error={noQuote.error ? errorMessage(noQuote.error) : null}
            onConfirm={(reason) => noQuote.mutate(reason)}
          />
        )}
      </div>
      <Notice message={notice} />
      {view.canInvite && <InviteForm view={view} onDone={(data, message) => update(data, message)} />}
      {view.invites.length > 0 && <Comparison view={view} onChange={(data) => update(data, 'Choice saved.')} />}
    </div>
  )
}

function InviteForm({ view, onDone }: { view: Panel; onDone: (data: Panel, message: string) => void }) {
  const [chosen, setChosen] = useState<string[]>([])
  const [showAll, setShowAll] = useState(false)
  const [dueDate, setDueDate] = useState(() => {
    const date = new Date()
    date.setDate(date.getDate() + 7)
    return date.toISOString().slice(0, 10)
  })
  const [instructions, setInstructions] = useState('')
  const invite = useMutation({
    mutationFn: async (vendorIds: string[]) =>
      unwrap(
        await api.POST('/api/v1/rfqs/{id}/vendor-invites', {
          params: { path: { id: view.rfqId } },
          body: { vendorIds, dueDate, instructions: instructions.trim() || undefined },
        }),
      ),
    onSuccess: (data, vendorIds) => {
      setChosen([])
      onDone(data, `Sent to ${vendorIds.length} vendor${vendorIds.length === 1 ? '' : 's'}.`)
    },
  })
  const candidates = view.candidates.filter((candidate) => showAll || candidate.matches || candidate.invited)
  const toggle = (id: string) => setChosen((current) => (current.includes(id) ? current.filter((item) => item !== id) : [...current, id]))
  const outdated = view.invites.filter((item) => item.outdated && (item.status === 'INVITED' || item.status === 'QUOTED'))

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4">
      <div>
        <p className="text-sm font-semibold">Send to vendors</p>
        <p className="text-xs text-muted">
          Active, pilot and approved active vendors only. Matching means the vendor has every skill the parts need
          {view.requiredSkills.length > 0 ? ` (${view.requiredSkills.join(', ')})` : ''}. Machines shown are those the technical audit verified.
        </p>
      </div>
      {view.sendMissing.length > 0 && <MissingList title="Before vendors can be invited" items={view.sendMissing} />}
      {outdated.length > 0 && view.sendMissing.length === 0 && (
        <div className="flex flex-wrap items-center gap-2 text-sm">
          {outdated.length} invited vendor{outdated.length === 1 ? ' has' : 's have'} out-of-date drawings.
          <Button
            variant="secondary"
            className="h-9 min-h-9"
            disabled={invite.isPending}
            onClick={() => invite.mutate(outdated.map((item) => item.vendorId))}
          >
            Send the update to them
          </Button>
        </div>
      )}
      <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" checked={showAll} onChange={(event) => setShowAll(event.target.checked)} />
        Show vendors without the required skills
      </label>
      {candidates.length === 0 ? (
        <p className="text-sm text-muted">No active vendor has the required skills.</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="data-table">
            <thead>
              <tr>
                <th />
                <th>Vendor</th>
                <th>Location</th>
                <th>Status</th>
                <th>Skills</th>
                <th>Verified machines</th>
              </tr>
            </thead>
            <tbody>
              {candidates.map((candidate) => (
                <tr key={candidate.vendor.id}>
                  <td>
                    <input
                      type="checkbox"
                      aria-label={`Choose ${candidate.vendor.companyName}`}
                      checked={chosen.includes(candidate.vendor.id)}
                      onChange={() => toggle(candidate.vendor.id)}
                    />
                  </td>
                  <td>
                    <span className="font-semibold">{candidate.vendor.companyName}</span>
                    <span className="block text-xs text-muted">
                      {candidate.vendor.vendorNumber ?? '—'}
                      {candidate.invited ? ' · invited' : ''}
                    </span>
                  </td>
                  <td>{[candidate.vendor.city, candidate.vendor.state].filter(Boolean).join(', ') || '—'}</td>
                  <td>{candidate.vendor.statusName}</td>
                  <td>
                    {candidate.vendor.skillNames.join(', ') || '—'}
                    {!candidate.matches && <span className="block text-xs text-[#8E1F1F]">Lacks {candidate.missingSkills.join(', ')}</span>}
                  </td>
                  <td className="text-xs">
                    {candidate.vendor.machines.length === 0
                      ? 'None verified'
                      : candidate.vendor.machines
                          .map((machine) => `${machine.quantity} × ${machine.machineType} ${machine.make}${machine.model ? ` ${machine.model}` : ''}`)
                          .join('; ')}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="grid gap-3 md:grid-cols-[12rem_1fr]">
        <label className="block text-[13px] font-semibold text-label">
          Quotes due by (23:59 IST)
          <input type="date" className={inputClass} value={dueDate} onChange={(event) => setDueDate(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Instructions to vendors (optional)
          <input className={inputClass} maxLength={2000} value={instructions} onChange={(event) => setInstructions(event.target.value)} />
        </label>
      </div>
      <FormError message={invite.error ? errorMessage(invite.error) : null} />
      <div>
        <Button variant="dark" disabled={invite.isPending || chosen.length === 0 || !dueDate} onClick={() => invite.mutate(chosen)}>
          Send RFQ to {chosen.length || ''} vendor{chosen.length === 1 ? '' : 's'}
        </Button>
      </div>
    </div>
  )
}

/** Quotes side by side per part, and the vendor chosen for each (ST-17.5). */
function Comparison({ view, onChange }: { view: Panel; onChange: (data: Panel) => void }) {
  const select = useMutation({
    mutationFn: async ({ partId, inviteId }: { partId: string; inviteId: string | null }) =>
      unwrap(
        await api.PUT('/api/v1/rfqs/{id}/vendor-selections', {
          params: { path: { id: view.rfqId } },
          body: { parts: [{ partId, inviteId: inviteId ?? undefined }] },
        }),
      ),
    onSuccess: onChange,
  })
  const selected = (partId: string) => view.selections.find((selection) => selection.partId === partId)?.inviteId

  return (
    <div className="flex flex-col gap-4">
      <div className="overflow-x-auto">
        <table className="data-table">
          <thead>
            <tr>
              <th>Vendor</th>
              <th>Status</th>
              <th>Due</th>
              <th>Quote</th>
              <th>Downloads</th>
            </tr>
          </thead>
          <tbody>
            {view.invites.map((invite) => (
              <tr key={invite.id}>
                <td>
                  <span className="font-semibold">{invite.vendorName}</span>
                  <span className="block text-xs text-muted">{invite.vendorNumber ?? '—'}</span>
                </td>
                <td>
                  <StatusChip label={INVITE_STATES[invite.status]?.label ?? invite.status} tone={INVITE_STATES[invite.status]?.tone ?? 'neutral'} />
                  {invite.outdated && <span className="block text-xs text-[#8E1F1F]">{invite.outdatedNote ?? 'Out of date'}</span>}
                  {invite.declinedReason && <span className="block text-xs text-muted">{invite.declinedReason}</span>}
                  {invite.remindedAt && <span className="block text-xs text-muted">Reminded {formatDateTime(invite.remindedAt)}</span>}
                </td>
                <td>{formatDateTime(invite.dueAt)}</td>
                <td className="text-xs">
                  {invite.quote ? (
                    <>
                      Submitted {formatDate(invite.quote.submittedAt)}
                      {invite.quote.edition > 1 ? ` (changed ${invite.quote.edition - 1}×)` : ''}
                      {invite.quote.remarks && <span className="block">{invite.quote.remarks}</span>}
                    </>
                  ) : (
                    '—'
                  )}
                </td>
                <td>{invite.downloads}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <FormError message={select.error ? errorMessage(select.error) : null} />
      {view.parts.map((part) => {
        const quoted = view.invites.filter((invite) => invite.quote?.lines.some((line) => line.partId === part.partId))
        return (
          <div key={part.partId} className="rounded-lg border border-line p-4">
            <p className="text-sm font-semibold">
              {part.label} <span className="font-normal text-muted">rev {part.revision} · qty {part.quantity ?? '—'} · {part.material ?? '—'}</span>
            </p>
            {part.description && <p className="text-xs text-muted">{part.description}</p>}
            {quoted.length === 0 ? (
              <p className="mt-2 text-sm text-muted">No quotes yet.</p>
            ) : (
              <div className="mt-2 overflow-x-auto">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Choose</th>
                      <th>Vendor</th>
                      <th>Feasibility</th>
                      <th>Price per unit (excl. GST)</th>
                      <th>Total</th>
                      <th>Lead time</th>
                      <th>Remarks</th>
                    </tr>
                  </thead>
                  <tbody>
                    {quoted.map((invite) => (
                      <QuoteRow
                        key={invite.id}
                        invite={invite}
                        partId={part.partId}
                        quantity={part.quantity ?? undefined}
                        chosen={selected(part.partId) === invite.id}
                        canChoose={view.canCompare && invite.status === 'QUOTED'}
                        pending={select.isPending}
                        onChoose={(inviteId) => select.mutate({ partId: part.partId, inviteId })}
                      />
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        )
      })}
    </div>
  )
}

function QuoteRow({
  invite,
  partId,
  quantity,
  chosen,
  canChoose,
  pending,
  onChoose,
}: {
  invite: Invite
  partId: string
  quantity?: number
  chosen: boolean
  canChoose: boolean
  pending: boolean
  onChoose: (inviteId: string | null) => void
}) {
  const line = invite.quote?.lines.find((item) => item.partId === partId)
  if (!line) return null
  const makes = line.feasibility !== 'CANNOT_MAKE'
  return (
    <tr className={chosen ? 'bg-cream/60' : undefined}>
      <td>
        {canChoose && makes ? (
          <input
            type="radio"
            name={`choose-${partId}`}
            aria-label={`Choose ${invite.vendorName}`}
            checked={chosen}
            disabled={pending}
            onChange={() => onChoose(invite.id)}
            onClick={() => chosen && onChoose(null)}
          />
        ) : chosen ? (
          'Chosen'
        ) : null}
      </td>
      <td>{invite.vendorName}</td>
      <td>
        <StatusChip label={VENDOR_FEASIBILITY[line.feasibility]?.label ?? line.feasibility} tone={VENDOR_FEASIBILITY[line.feasibility]?.tone ?? 'neutral'} />
        {line.outdated && <span className="block text-xs text-[#8E1F1F]">Quoted on revision {line.partRevision}</span>}
      </td>
      <td>{formatInr(line.unitPrice)}</td>
      <td>{line.unitPrice != null && quantity ? formatInr(line.unitPrice * quantity) : '—'}</td>
      <td>{line.leadTimeDays != null ? `${line.leadTimeDays} days` : '—'}</td>
      <td className="text-xs">{line.remarks ?? ''}</td>
    </tr>
  )
}
