import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { RFQ_ACTIONS, rfqStatusTone, type RfqDetail } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { HistoryCard, ReasonAction } from '../backoffice/ReviewParts'
import { MissingList } from '../shared/MissingList'
import { RfqPartsSection } from '../shared/RfqParts'
import { RfqQueriesSection } from '../shared/RfqQueries'
import { useMyAccount } from '../../lib/account'
import { RfqBanner } from './AccountPages'
import { ClientQuotationsSection } from './ClientQuotations'

/** The customer's RFQs and enquiries, and a new RFQ once RFQs are open (ST-14.2, ST-08.3). */
export function CustomerRfqsPage() {
  const account = useMyAccount()
  const navigate = useNavigate()
  const rfqs = useQuery({
    queryKey: ['my-rfqs'],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/mine')),
  })
  const create = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/rfqs')),
    onSuccess: (rfq) => void navigate(rfq.id),
  })
  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="page-title">RFQs &amp; quotes</h1>
          <p className="page-sub">Send drawings for a quote. They go to vendors under a factoryHub Ref No., never with your name.</p>
        </div>
        {account.data?.rfq.allowed && (
          <Button disabled={create.isPending} onClick={() => create.mutate()}>
            New RFQ
          </Button>
        )}
      </div>
      {account.data && !account.data.rfq.allowed && <RfqBanner account={account.data} />}
      <FormError message={create.error ? errorMessage(create.error) : null} />
      <div className="table-wrap">
        {rfqs.isPending && <p className="p-5 text-sm text-muted">Loading RFQs…</p>}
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
                <th scope="col">Lead No.</th>
                <th scope="col">Title</th>
                <th scope="col">Parts</th>
                <th scope="col">Status</th>
                <th scope="col">Submitted</th>
              </tr>
            </thead>
            <tbody>
              {rfqs.data.map((rfq) => (
                <tr key={rfq.id}>
                  <td className="font-mono text-xs">{rfq.leadNumber ?? '—'}</td>
                  <td>
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={rfq.id}>
                      {rfq.title || 'Untitled draft'}
                    </Link>
                  </td>
                  <td>{rfq.partCount}</td>
                  <td>
                    <StatusChip label={rfq.statusName} tone={rfqStatusTone(rfq.status)} />
                  </td>
                  <td>{formatDate(rfq.submittedAt ?? rfq.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/** One RFQ: details, parts with their files, submit, revisions and history (ST-14.2 to ST-14.4). */
export function CustomerRfqPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['rfq', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}', { params: { path: { id } } })),
  })
  const update = (data: RfqDetail) => {
    queryClient.setQueryData(['rfq', id], data)
    void queryClient.invalidateQueries({ queryKey: ['my-rfqs'] })
  }
  const act = useMutation({
    mutationFn: async ({ action, reason }: { action: string; reason?: string }) =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/actions', { params: { path: { id } }, body: { action, reason } })),
    onSuccess: (data, { action }) => {
      update(data)
      setNotice(
        action === 'submit' || action === 'resubmit'
          ? `Sent to factoryHub as ${data.leadNumber}. An engineer will review it and come back to you.`
          : 'Done.',
      )
    },
  })
  const discard = useMutation({
    mutationFn: async () => unwrap(await api.DELETE('/api/v1/rfqs/{id}', { params: { path: { id } } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['my-rfqs'] })
      void navigate('..', { relative: 'path' })
    },
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading RFQ…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const rfq = detail.data

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <Link to=".." relative="path" className="text-sm text-muted hover:underline">
            ← RFQs &amp; quotes
          </Link>
          <h1 className="page-title mt-1">{rfq.title || 'New RFQ'}</h1>
          <p className="page-sub">
            {rfq.leadNumber ? `${rfq.leadNumber} · ` : ''}started {formatDate(rfq.createdAt)}
            {rfq.engineer ? ` · engineer ${rfq.engineer.name}` : ''}
            {rfq.reviewDueAt ? ` · review due ${formatDateTime(rfq.reviewDueAt)}` : ''}
          </p>
        </div>
        <StatusChip label={rfq.statusName} tone={rfqStatusTone(rfq.status)} />
      </div>
      <Notice message={notice} />

      {['QUOTED', 'FOLLOW_UP', 'WON', 'LOST'].includes(rfq.status) && (
        <ClientQuotationsSection rfqId={rfq.id} onStatusChange={() => void queryClient.invalidateQueries({ queryKey: ['rfq', id] })} />
      )}
      <DetailsCard rfq={rfq} onChange={update} />
      <RfqPartsSection rfq={rfq} purpose="RFQ_FILE" onChange={update} />
      {!['DRAFT', 'LEAD_CREATED', 'DETAILS_INCOMPLETE'].includes(rfq.status) && (
        <RfqQueriesSection
          rfq={rfq}
          side="CUSTOMER"
          purpose="RFQ_FILE"
          onStatusChange={() => void queryClient.invalidateQueries({ queryKey: ['rfq', id] })}
        />
      )}

      {(rfq.actions.length > 0 || rfq.status === 'DRAFT') && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Send</h2>
          {rfq.editable && <MissingList title="Before you submit" items={rfq.missing} />}
          <FormError message={act.error ? errorMessage(act.error) : discard.error ? errorMessage(discard.error) : null} />
          <div className="flex flex-wrap gap-2">
            {rfq.actions.map((action) => {
              const meta = RFQ_ACTIONS[action] ?? { label: action }
              return meta.reason ? (
                <ReasonAction
                  key={action}
                  label={meta.label}
                  prompt={meta.reason}
                  confirmLabel={meta.label}
                  pending={act.isPending}
                  onConfirm={(reason) => act.mutate({ action, reason })}
                />
              ) : (
                <Button
                  key={action}
                  disabled={act.isPending || ((action === 'submit' || action === 'resubmit') && rfq.missing.length > 0)}
                  onClick={() => act.mutate({ action })}
                >
                  {meta.label}
                </Button>
              )
            })}
            {rfq.status === 'DRAFT' && (
              <Button
                variant="secondary"
                disabled={discard.isPending}
                onClick={() => {
                  if (window.confirm('Delete this draft and its parts?')) discard.mutate()
                }}
              >
                Delete draft
              </Button>
            )}
          </div>
        </div>
      )}

      <HistoryCard entries={rfq.history} />
    </section>
  )
}

/** Title, requirements and the optional PO (D-39: a PO is needed only at order confirmation). */
export function DetailsCard({ rfq, onChange }: { rfq: RfqDetail; onChange: (detail: RfqDetail) => void }) {
  const [editing, setEditing] = useState(rfq.editable && !rfq.title)
  const [title, setTitle] = useState(rfq.title)
  const [requirements, setRequirements] = useState(rfq.requirements ?? '')
  const [poNumber, setPoNumber] = useState(rfq.poNumber ?? '')
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/rfqs/{id}/details', {
          params: { path: { id: rfq.id } },
          body: {
            title: title.trim(),
            requirements: requirements.trim() || undefined,
            poNumber: poNumber.trim() || undefined,
            poFileId: rfq.poFile?.id,
          },
        }),
      ),
    onSuccess: (data) => {
      onChange(data)
      setEditing(false)
    },
  })

  if (!editing) {
    return (
      <div className="card flex flex-col gap-2 text-sm">
        <div className="flex items-center justify-between gap-3">
          <h2 className="section-title">What you need</h2>
          {rfq.editable && (
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(true)}>
              Edit
            </Button>
          )}
        </div>
        <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
          <dt className="text-muted">Title</dt>
          <dd>{rfq.title || '—'}</dd>
          <dt className="text-muted">Requirements</dt>
          <dd className="whitespace-pre-line">{rfq.requirements || '—'}</dd>
          <dt className="text-muted">PO number</dt>
          <dd>{rfq.poNumber || 'Not yet (needed when you confirm an order)'}</dd>
        </dl>
      </div>
    )
  }
  return (
    <div className="card flex flex-col gap-3">
      <h2 className="section-title">What you need</h2>
      <label className="block text-[13px] font-semibold text-label">
        Title
        <input className={inputClass} value={title} onChange={(event) => setTitle(event.target.value)} placeholder="For example: Gearbox housings, batch of 120" />
      </label>
      <label className="block text-[13px] font-semibold text-label">
        Requirements
        <textarea
          className={`${inputClass} h-24 py-2`}
          value={requirements}
          onChange={(event) => setRequirements(event.target.value)}
          placeholder="Finish, heat treatment, inspection, delivery date, packing…"
        />
      </label>
      <label className="block text-[13px] font-semibold text-label">
        PO number (optional)
        <input className={`${inputClass} md:w-72`} value={poNumber} onChange={(event) => setPoNumber(event.target.value)} />
      </label>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" className="h-9 min-h-9" disabled={save.isPending || !title.trim()} onClick={() => save.mutate()}>
          Save
        </Button>
        {rfq.title && (
          <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(false)}>
            Cancel
          </Button>
        )}
      </div>
    </div>
  )
}
