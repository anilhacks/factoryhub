import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { SearchBox } from '../../components/ui/SearchBox'
import { StatusChip } from '../../components/ui/StatusChip'
import { useSession } from '../../auth/session'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { useListFilters } from '../../lib/listFilters'
import { QUOTATION_PANEL_ACTIONS, RFQ_ACTIONS, RFQ_STATUSES, rfqStatusTone, VENDOR_PANEL_ACTIONS, type RfqDetail, type RfqStatus } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { DetailsCard } from '../customer/RfqPages'
import { MissingList } from '../shared/MissingList'
import { RfqPartsSection } from '../shared/RfqParts'
import { RfqQueriesSection } from '../shared/RfqQueries'
import { AnonymisationPanel } from './AnonymisationPanel'
import { PartReviewPanel } from './PartReviewPanel'
import { QueryMetricsCard } from './QueryMetricsCard'
import { LeadOrderCard } from './OrdersPage'
import { QuotationPanel } from './QuotationPanel'
import { VendorsPanel } from './VendorsPanel'
import { HistoryCard, ReasonAction } from './ReviewParts'

type ClientInput = Schemas['RfqClientInput']

const STAFF_INTAKE = ['FACTORY_HUB_SUPER_ADMIN', 'FACTORY_HUB_ADMIN', 'FACTORY_HUB_SALES']

/** Enquiries and RFQs for the back office (EP-14): verify leads, follow engineering, anonymise drawings. */
export function LeadsPage() {
  const { status, q, setStatus, setQ } = useListFilters()
  const [params, setParams] = useSearchParams()
  const mine = params.get('mine') === 'true'
  const { session } = useSession()
  const [creating, setCreating] = useState(false)
  const rfqs = useQuery({
    queryKey: ['rfqs', status, q, mine],
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/rfqs', {
          params: {
            query: { ...(status ? { status: status as RfqStatus } : {}), ...(q ? { q } : {}), ...(mine ? { mine } : {}) },
          },
        }),
      ),
    placeholderData: keepPreviousData,
  })
  const canCreate = session?.roles.some((role) => STAFF_INTAKE.includes(role)) ?? false

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="page-title">Leads &amp; RFQs</h1>
          <p className="page-sub">Enquiries from Sales and RFQs from customers, newest first. Drafts customers have not sent are not shown.</p>
        </div>
        {canCreate && !creating && <Button onClick={() => setCreating(true)}>New enquiry</Button>}
      </div>
      {creating && <NewEnquiryForm onCancel={() => setCreating(false)} />}
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox
          className="min-w-64 flex-1"
          label="Search"
          value={q}
          onSearch={setQ}
          placeholder="Lead No., title, company, GSTIN, contact name, email or mobile"
        />
        <label className="text-[13px] font-semibold text-label">
          Status
          <select className={`${inputClass} w-64`} value={status} onChange={(event) => setStatus(event.target.value)}>
            {RFQ_STATUSES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <label className="flex min-h-touch items-center gap-2 text-sm">
          <input
            type="checkbox"
            checked={mine}
            onChange={(event) =>
              setParams(
                (current) => {
                  const next = new URLSearchParams(current)
                  if (event.target.checked) next.set('mine', 'true')
                  else next.delete('mine')
                  return next
                },
                { replace: true },
              )
            }
          />
          Mine only
        </label>
      </div>
      <div className="table-wrap">
        {rfqs.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {rfqs.isError && (
          <div className="p-5">
            <FormError message={errorMessage(rfqs.error)} />
          </div>
        )}
        {rfqs.data && rfqs.data.length === 0 && (
          <p className="p-5 text-sm text-muted">{q ? `Nothing matches “${q}”.` : 'No enquiries here.'}</p>
        )}
        {rfqs.data && rfqs.data.length > 0 && (
          <table className="data-table min-w-[960px]">
            <thead>
              <tr>
                <th scope="col">Lead No.</th>
                <th scope="col">Title</th>
                <th scope="col">Client</th>
                <th scope="col">Source</th>
                <th scope="col">Status</th>
                <th scope="col">Engineer</th>
                <th scope="col">Review due</th>
              </tr>
            </thead>
            <tbody>
              {rfqs.data.map((rfq) => (
                <tr key={rfq.id}>
                  <td className="font-mono text-xs">{rfq.leadNumber ?? '—'}</td>
                  <td>
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={rfq.id}>
                      {rfq.title || 'Untitled'}
                    </Link>
                    <div className="text-xs text-muted">
                      {rfq.partCount} part{rfq.partCount === 1 ? '' : 's'}
                    </div>
                  </td>
                  <td>{rfq.companyName}</td>
                  <td>{rfq.source === 'SALES' ? 'Sales' : 'Portal'}</td>
                  <td>
                    <StatusChip label={rfq.statusName} tone={rfqStatusTone(rfq.status)} />
                  </td>
                  <td>{rfq.engineer?.name ?? '—'}</td>
                  <td>{rfq.reviewDueAt ? formatDateTime(rfq.reviewDueAt) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      <QueryMetricsCard />
    </section>
  )
}

function NewEnquiryForm({ onCancel }: { onCancel: () => void }) {
  const navigate = useNavigate()
  const [client, setClient] = useState<ClientInput>({ companyName: '' })
  const [title, setTitle] = useState('')
  const [requirements, setRequirements] = useState('')
  const create = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/rfqs/enquiries', {
          body: { client: clean(client), details: { title: title.trim(), requirements: requirements.trim() || undefined } },
        }),
      ),
    onSuccess: (rfq) => void navigate(rfq.id),
  })
  return (
    <div className="card flex flex-col gap-3">
      <h2 className="section-title">New enquiry</h2>
      <p className="text-xs text-muted">
        A Lead Number is given at once. If the client is already a customer (same GSTIN or email) the enquiry is linked to them; otherwise it
        is linked when they register.
      </p>
      <ClientFields value={client} onChange={setClient} />
      <label className="block text-[13px] font-semibold text-label">
        Title
        <input className={inputClass} value={title} onChange={(event) => setTitle(event.target.value)} />
      </label>
      <label className="block text-[13px] font-semibold text-label">
        What they need
        <textarea className={`${inputClass} h-24 py-2`} value={requirements} onChange={(event) => setRequirements(event.target.value)} />
      </label>
      <FormError message={create.error ? errorMessage(create.error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" disabled={create.isPending || !client.companyName.trim() || !title.trim()} onClick={() => create.mutate()}>
          Create enquiry
        </Button>
        <Button variant="secondary" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  )
}

function clean(client: ClientInput): ClientInput {
  const value = (text?: string | null) => text?.trim() || undefined
  return {
    companyName: client.companyName.trim(),
    gstin: value(client.gstin)?.toUpperCase(),
    contactName: value(client.contactName),
    contactEmail: value(client.contactEmail),
    contactMobile: value(client.contactMobile),
  }
}

function ClientFields({ value, onChange }: { value: ClientInput; onChange: (value: ClientInput) => void }) {
  const field = (key: keyof ClientInput, label: string) => (
    <label className="block text-[13px] font-semibold text-label">
      {label}
      <input className={inputClass} value={value[key] ?? ''} onChange={(event) => onChange({ ...value, [key]: event.target.value })} />
    </label>
  )
  return (
    <div className="grid gap-3 md:grid-cols-3">
      {field('companyName', 'Company')}
      {field('gstin', 'GSTIN')}
      {field('contactName', 'Contact name')}
      {field('contactEmail', 'Contact email')}
      {field('contactMobile', 'Contact mobile')}
    </div>
  )
}

/** One enquiry or RFQ for the back office. */
export function LeadPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['rfq', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}', { params: { path: { id } } })),
  })
  const update = (data: RfqDetail) => {
    queryClient.setQueryData(['rfq', id], data)
    void queryClient.invalidateQueries({ queryKey: ['rfqs'] })
    void queryClient.invalidateQueries({ queryKey: ['anonymisation', id] })
  }
  const act = useMutation({
    mutationFn: async ({ action, reason }: { action: string; reason?: string }) =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/actions', { params: { path: { id } }, body: { action, reason } })),
    onSuccess: (data) => {
      update(data)
      setNotice(`Now ${data.statusName.toLowerCase()}.`)
    },
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const rfq = detail.data
  const inEngineering = !['DRAFT', 'LEAD_CREATED', 'DETAILS_INCOMPLETE', 'ARCHIVED'].includes(rfq.status)
  const actions = rfq.actions.filter((action) => !VENDOR_PANEL_ACTIONS.includes(action) && !QUOTATION_PANEL_ACTIONS.includes(action))
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ['rfq', id] })
    void queryClient.invalidateQueries({ queryKey: ['rfqs'] })
  }

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <Link to=".." relative="path" className="text-sm text-muted hover:underline">
            ← Leads &amp; RFQs
          </Link>
          <h1 className="page-title mt-1">{rfq.title || 'Untitled'}</h1>
          <p className="page-sub">
            {rfq.leadNumber ?? 'No Lead No. yet'} · {rfq.source === 'SALES' ? 'Sales enquiry' : 'Customer portal'} · {rfq.client.companyName} ·
            created {formatDate(rfq.createdAt)}
            {rfq.reviewDueAt ? ` · review due ${formatDateTime(rfq.reviewDueAt)}` : ''}
          </p>
        </div>
        <StatusChip label={rfq.statusName} tone={rfqStatusTone(rfq.status)} />
      </div>
      <Notice message={notice} />

      <div className="grid gap-6 lg:grid-cols-2">
        <ClientCard rfq={rfq} onChange={update} />
        <PeopleCard rfq={rfq} onChange={update} />
      </div>
      <DetailsCard rfq={rfq} onChange={update} />
      <RfqPartsSection rfq={rfq} purpose="ENQUIRY_FILE" onChange={update} />

      {actions.length > 0 && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Next step</h2>
          {rfq.missing.length > 0 && <MissingList title="Before engineering" items={rfq.missing} />}
          <FormError message={act.error ? errorMessage(act.error) : null} />
          <div className="flex flex-wrap gap-2">
            {actions.map((action) => {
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
                <Button key={action} disabled={act.isPending} onClick={() => act.mutate({ action })}>
                  {meta.label}
                </Button>
              )
            })}
          </div>
        </div>
      )}

      {inEngineering && <PartReviewPanel rfq={rfq} onChange={update} />}
      {inEngineering && <RfqQueriesSection rfq={rfq} side="STAFF" purpose="ENQUIRY_FILE" onStatusChange={refresh} />}
      {inEngineering && <AnonymisationPanel rfqId={rfq.id} />}
      {inEngineering && <VendorsPanel rfqId={rfq.id} onStatusChange={refresh} />}
      {inEngineering && <QuotationPanel rfqId={rfq.id} rfqStatus={rfq.status} onStatusChange={refresh} />}
      {['QUOTED', 'FOLLOW_UP', 'WON'].includes(rfq.status) && <LeadOrderCard rfqId={rfq.id} />}
      <HistoryCard entries={rfq.history} />
    </section>
  )
}

function ClientCard({ rfq, onChange }: { rfq: RfqDetail; onChange: (detail: RfqDetail) => void }) {
  const [editing, setEditing] = useState(false)
  const [client, setClient] = useState<ClientInput>(rfq.client)
  const [linking, setLinking] = useState(false)
  const [search, setSearch] = useState('')
  const [notice, setNotice] = useState<string | null>(null)
  const save = useMutation({
    mutationFn: async () => unwrap(await api.PUT('/api/v1/rfqs/{id}/client', { params: { path: { id: rfq.id } }, body: clean(client) })),
    onSuccess: (data) => {
      onChange(data)
      setEditing(false)
    },
  })
  const choices = useQuery({
    queryKey: ['rfq-customer-choices', search],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/customer-choices', { params: { query: { q: search } } })),
    enabled: linking && search.trim().length >= 2,
  })
  const link = useMutation({
    mutationFn: async (customerId: string | null) =>
      unwrap(
        await api.PUT('/api/v1/rfqs/{id}/customer', {
          params: { path: { id: rfq.id } },
          body: { customerId: customerId ?? undefined },
        }),
      ),
    onSuccess: (data) => {
      onChange(data)
      setLinking(false)
    },
  })
  const invite = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/invitations', {
          body: {
            audience: 'CUSTOMER',
            companyName: rfq.client.companyName,
            contactName: rfq.client.contactName ?? rfq.client.companyName,
            email: rfq.client.contactEmail ?? '',
            mobile: rfq.client.contactMobile || undefined,
            gstin: rfq.client.gstin || undefined,
          },
        }),
      ),
    onSuccess: (invitation) => setNotice(`Invitation sent to ${invitation.email}. The enquiry is linked when they register.`),
  })
  const customer = rfq.customer

  return (
    <div className="card flex flex-col gap-3 text-sm">
      <div className="flex items-center justify-between gap-3">
        <h2 className="section-title">Client</h2>
        {rfq.editable && !editing && (
          <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(true)}>
            Edit
          </Button>
        )}
      </div>
      {editing ? (
        <>
          <ClientFields value={client} onChange={setClient} />
          <FormError message={save.error ? errorMessage(save.error) : null} />
          <div className="flex gap-2">
            <Button variant="dark" className="h-9 min-h-9" disabled={save.isPending || !client.companyName.trim()} onClick={() => save.mutate()}>
              Save
            </Button>
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </>
      ) : (
        <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
          <dt className="text-muted">Company</dt>
          <dd>{rfq.client.companyName}</dd>
          <dt className="text-muted">GSTIN</dt>
          <dd className="font-mono">{rfq.client.gstin || '—'}</dd>
          <dt className="text-muted">Contact</dt>
          <dd>
            {rfq.client.contactName || '—'}
            <div className="text-xs text-muted">{[rfq.client.contactEmail, rfq.client.contactMobile].filter(Boolean).join(' · ')}</div>
          </dd>
        </dl>
      )}
      <div className="border-t border-line pt-3">
        <p className="text-[13px] font-semibold text-label">Customer account</p>
        {customer ? (
          <div className="mt-1">
            <Link className="font-semibold text-ink hover:underline" to={`/backoffice/customers/${customer.id}`}>
              {customer.companyName}
            </Link>{' '}
            <span className="text-xs text-muted">
              {customer.customerNumber ?? customer.leadNumber} · {customer.statusName}
            </span>
            {customer.rfqAllowed ? (
              <p className="mt-1 text-xs text-[#22602D]">May raise RFQs.</p>
            ) : (
              <p className="mt-1 text-xs text-[#7A5600]">{customer.rfqMessage ?? 'Not yet allowed to raise RFQs.'}</p>
            )}
          </div>
        ) : (
          <p className="mt-1 text-muted">Not linked: the client has not registered, or registered with another email and GSTIN.</p>
        )}
        <Notice message={notice} />
        <FormError message={link.error ? errorMessage(link.error) : invite.error ? errorMessage(invite.error) : null} />
        {rfq.canLinkCustomer && (
          <div className="mt-2 flex flex-wrap gap-2">
            {!linking && (
              <Button variant="secondary" className="h-9 min-h-9" onClick={() => setLinking(true)}>
                {customer ? 'Change customer' : 'Link to a customer'}
              </Button>
            )}
            {customer && !linking && (
              <Button variant="secondary" className="h-9 min-h-9" disabled={link.isPending} onClick={() => link.mutate(null)}>
                Unlink
              </Button>
            )}
            {!customer && rfq.client.contactEmail && (
              <Button variant="secondary" className="h-9 min-h-9" disabled={invite.isPending} onClick={() => invite.mutate()}>
                Invite to register
              </Button>
            )}
          </div>
        )}
        {linking && (
          <div className="mt-2 flex flex-col gap-2 rounded-lg border border-line bg-page p-3">
            <SearchBox label="Find customer" value={search} onSearch={setSearch} placeholder="Company, Lead No., Customer ID, GSTIN or email" />
            {choices.data?.length === 0 && <p className="text-xs text-muted">No customers match.</p>}
            <ul className="flex flex-col gap-1">
              {choices.data?.map((choice) => (
                <li key={choice.id} className="flex items-center justify-between gap-2">
                  <span>
                    {choice.companyName}{' '}
                    <span className="text-xs text-muted">
                      {choice.customerNumber ?? choice.leadNumber} · {choice.gstin ?? 'no GSTIN'} · {choice.statusName}
                    </span>
                  </span>
                  <Button variant="secondary" className="h-8 min-h-8 px-3" disabled={link.isPending} onClick={() => link.mutate(choice.id)}>
                    Link
                  </Button>
                </li>
              ))}
            </ul>
            <button type="button" className="link-button self-start text-xs" onClick={() => setLinking(false)}>
              Cancel
            </button>
          </div>
        )}
      </div>
    </div>
  )
}

function PeopleCard({ rfq, onChange }: { rfq: RfqDetail; onChange: (detail: RfqDetail) => void }) {
  const [choosing, setChoosing] = useState(false)
  const engineers = useQuery({
    queryKey: ['rfq-engineers'],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/engineers')),
    enabled: choosing,
  })
  const assign = useMutation({
    mutationFn: async (userId: string) =>
      unwrap(await api.PUT('/api/v1/rfqs/{id}/engineer', { params: { path: { id: rfq.id } }, body: { userId } })),
    onSuccess: (data) => {
      onChange(data)
      setChoosing(false)
    },
  })
  return (
    <div className="card flex flex-col gap-3 text-sm">
      <h2 className="section-title">People</h2>
      <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
        <dt className="text-muted">Engineer</dt>
        <dd>{rfq.engineer?.name ?? 'Assigned when the RFQ enters review'}</dd>
        <dt className="text-muted">Sales owner</dt>
        <dd>{rfq.salesOwner?.name ?? '—'}</dd>
        <dt className="text-muted">Submitted</dt>
        <dd>{rfq.submittedAt ? formatDateTime(rfq.submittedAt) : '—'}</dd>
      </dl>
      {rfq.canAssign && !choosing && (
        <Button variant="secondary" className="h-9 min-h-9 self-start" onClick={() => setChoosing(true)}>
          Change engineer
        </Button>
      )}
      {choosing && (
        <div className="flex flex-col gap-2 rounded-lg border border-line bg-page p-3">
          {engineers.isPending && <p className="text-xs text-muted">Loading engineers…</p>}
          <ul className="flex flex-col gap-1">
            {engineers.data?.map((engineer) => (
              <li key={engineer.userId} className="flex items-center justify-between gap-2">
                <span>
                  {engineer.name} <span className="text-xs text-muted">{engineer.openReviews} open reviews</span>
                </span>
                <Button
                  variant="secondary"
                  className="h-8 min-h-8 px-3"
                  disabled={assign.isPending || engineer.userId === rfq.engineer?.id}
                  onClick={() => assign.mutate(engineer.userId)}
                >
                  Assign
                </Button>
              </li>
            ))}
          </ul>
          <FormError message={assign.error ? errorMessage(assign.error) : null} />
          <button type="button" className="link-button self-start text-xs" onClick={() => setChoosing(false)}>
            Cancel
          </button>
        </div>
      )}
    </div>
  )
}
