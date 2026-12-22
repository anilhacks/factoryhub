import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { FileLink } from '../../components/files/FileUpload'
import { SearchBox } from '../../components/ui/SearchBox'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { useListFilters } from '../../lib/listFilters'
import { customerStatusTone, documentStatus, formatDate, formatDateTime, formatSize } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { CustomerAccountPanel } from './CustomerAccountPanel'
import { HistoryCard, ReasonAction, TaxCheckCard } from './ReviewParts'

type Detail = Schemas['CustomerDetail']

const STATUSES: { value: string; label: string }[] = [
  { value: '', label: 'All statuses' },
  { value: 'KYC_SUBMITTED', label: 'KYC submitted (to review)' },
  { value: 'LEAD', label: 'Lead' },
  { value: 'KYC_REJECTED', label: 'KYC returned' },
  { value: 'KYC_VERIFIED', label: 'KYC verified (to profile)' },
  { value: 'PROFILED', label: 'Profiled (agreements to send)' },
  { value: 'AGREEMENTS_PENDING', label: 'Agreements pending' },
  { value: 'ACCOUNT_ACTIVE', label: 'Account active' },
  { value: 'SUSPENDED', label: 'Suspended' },
]

async function listCustomers(status: string, q: string) {
  return unwrap(
    await api.GET('/api/v1/customers', {
      params: { query: { ...(status ? { status: status as never } : {}), ...(q ? { q } : {}) } },
    }),
  )
}

/** Customers with their onboarding status; KYC submissions first in line for review (EP-06). */
export function CustomersPage() {
  const { status, q, setStatus, setQ } = useListFilters()
  const customers = useQuery({
    queryKey: ['customers', status, q],
    queryFn: () => listCustomers(status, q),
    placeholderData: keepPreviousData,
  })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Customers</h1>
        <p className="page-sub">Leads and customers, newest first. Open one to review its KYC or set up its account.</p>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <SearchBox
          className="min-w-64 flex-1"
          label="Search"
          value={q}
          onSearch={setQ}
          placeholder="Company, Lead No., Customer ID, GSTIN, PAN, city, contact name, email or mobile"
        />
        <label className="text-[13px] font-semibold text-label">
          Status
          <select
            className={`${inputClass} w-64`}
            value={status}
            onChange={(event) => setStatus(event.target.value)}
          >
            {STATUSES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>
      <div className="table-wrap">
        {customers.isPending && <p className="p-5 text-sm text-muted">Loading customers…</p>}
        {customers.isError && (
          <div className="p-5">
            <FormError message={errorMessage(customers.error)} />
          </div>
        )}
        {customers.data && customers.data.length === 0 && (
          <p className="p-5 text-sm text-muted">{q ? `No customers match “${q}”.` : 'No customers here.'}</p>
        )}
        {customers.data && customers.data.length > 0 && (
          <table className="data-table min-w-[820px]">
            <thead>
              <tr>
                <th scope="col">Lead No.</th>
                <th scope="col">Company</th>
                <th scope="col">Location</th>
                <th scope="col">Status</th>
                <th scope="col">KYC submitted</th>
                <th scope="col">Registered</th>
              </tr>
            </thead>
            <tbody>
              {customers.data.map((customer) => (
                <tr key={customer.id}>
                  <td className="font-mono text-xs">{customer.leadNumber}</td>
                  <td>
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={customer.id}>
                      {customer.companyName}
                    </Link>
                    {customer.possibleDuplicate && (
                      <span className="ml-2">
                        <StatusChip label="Possible duplicate" tone="orange" />
                      </span>
                    )}
                  </td>
                  <td>{customer.location}</td>
                  <td>
                    <StatusChip label={customer.statusName} tone={customerStatusTone(customer.status)} />
                  </td>
                  <td>{formatDate(customer.kycSubmittedAt)}</td>
                  <td>{formatDate(customer.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/**
 * One customer: KYC review (ST-06.4, ST-06.5) with tax ID check and per-document decisions, then account
 * set-up (EP-07, EP-08) once the KYC is verified.
 */
export function CustomerReviewPage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['customer', id],
    queryFn: async () => unwrap(await api.GET('/api/v1/customers/{id}', { params: { path: { id } } })),
  })
  const update = (data: Detail) => {
    queryClient.setQueryData(['customer', id], data)
    void queryClient.invalidateQueries({ queryKey: ['customers'] })
  }
  const recheck = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/customers/{id}/kyc/tax-id-check', { params: { path: { id } } })),
    onSuccess: update,
  })
  const decideDocument = useMutation({
    mutationFn: async ({ documentId, approve, reason }: { documentId: string; approve: boolean; reason?: string }) =>
      unwrap(
        await api.POST('/api/v1/customers/{id}/kyc/documents/{documentId}/decision', {
          params: { path: { id, documentId } },
          body: { approve, reason },
        }),
      ),
    onSuccess: update,
  })
  const complete = useMutation({
    mutationFn: async ({ decision, note }: { decision: 'VERIFY' | 'RETURN'; note?: string }) =>
      unwrap(await api.POST('/api/v1/customers/{id}/kyc/decision', { params: { path: { id } }, body: { decision, note } })),
    onSuccess: (data, { decision }) => {
      update(data)
      setNotice(
        decision === 'VERIFY'
          ? 'KYC verified. The customer has been told by email.'
          : 'KYC returned to the customer with your note.',
      )
    },
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading customer…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const { customer, kyc, taxCheck, contacts, history, actions } = detail.data
  const inReview = customer.status === 'KYC_SUBMITTED'
  const documents = kyc.checklist.filter((item) => item.document)
  const undecided = documents.filter((item) => item.document?.status === 'UPLOADED').length
  const rejected = documents.filter((item) => item.document?.status === 'REJECTED').length

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <Link to=".." relative="path" className="text-sm text-muted hover:underline">
            ← Customers
          </Link>
          <h1 className="page-title mt-1">{customer.companyName}</h1>
          <p className="page-sub">
            {customer.leadNumber} · {customer.location} · {detail.data.primaryIndustry} · registered{' '}
            {formatDate(customer.createdAt)}
          </p>
        </div>
        <StatusChip label={customer.statusName} tone={customerStatusTone(customer.status)} />
      </div>
      {detail.data.duplicateReason && (
        <div className="card border-[#F6CFB2] bg-[#FDEBDD]/40 text-sm">
          <strong>Possible duplicate:</strong> {detail.data.duplicateReason}
        </div>
      )}
      <Notice message={notice} />

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="card flex flex-col gap-2 text-sm">
          <h2 className="section-title">Company details</h2>
          <dl className="grid gap-x-6 gap-y-2 md:grid-cols-[auto_1fr]">
            <dt className="text-muted">Legal name</dt>
            <dd>{kyc.legalName || '—'}</dd>
            <dt className="text-muted">GSTIN</dt>
            <dd className="font-mono">{kyc.gstin || '—'}</dd>
            <dt className="text-muted">PAN</dt>
            <dd className="font-mono">{kyc.pan || '—'}</dd>
            <dt className="text-muted">CIN</dt>
            <dd className="font-mono">{kyc.cin || '—'}</dd>
            {kyc.addresses.map((address) => (
              <div key={address.kind} className="contents">
                <dt className="text-muted capitalize">{address.kind.toLowerCase()} address</dt>
                <dd>
                  {address.addressLine}, {address.city}, {address.state} {address.pincode}
                </dd>
              </div>
            ))}
            <dt className="text-muted">Bank</dt>
            <dd>
              {kyc.bankAccountName || '—'} · {kyc.bankAccountNumber || '—'} · {kyc.bankIfsc || '—'} · {kyc.bankName || '—'}
            </dd>
            <dt className="text-muted">Submitted</dt>
            <dd>{formatDateTime(kyc.submittedAt)}</dd>
          </dl>
        </div>
        <TaxCheckCard
          check={taxCheck}
          legalName={kyc.legalName}
          gstin={kyc.gstin}
          pan={kyc.pan}
          onRun={kyc.gstin ? () => recheck.mutate() : undefined}
          running={recheck.isPending}
          error={recheck.error ? errorMessage(recheck.error) : null}
        />
      </div>

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">KYC documents</h2>
          <p className="mt-1 text-xs text-muted">Open each file, then approve it or reject it with a reason the customer will see.</p>
        </div>
        <table className="data-table min-w-[820px]">
          <thead>
            <tr>
              <th scope="col">Document</th>
              <th scope="col">File</th>
              <th scope="col">Decision</th>
              <th scope="col">
                <span className="sr-only">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {kyc.checklist.map((item) => {
              const document = item.document
              const state = document ? documentStatus(document.status) : null
              return (
                <tr key={item.code}>
                  <td>
                    <div className="font-semibold">{item.name}</div>
                    {!item.mandatory && <div className="text-xs text-muted">Optional</div>}
                  </td>
                  <td className="max-w-[260px]">
                    {document ? (
                      <>
                        <FileLink fileId={document.fileId} fileName={document.fileName} />
                        <div className="text-xs text-muted">
                          {formatSize(document.sizeBytes)} · {formatDateTime(document.uploadedAt)}
                        </div>
                      </>
                    ) : (
                      <span className="text-sm text-muted">Not uploaded</span>
                    )}
                  </td>
                  <td>
                    {state && <StatusChip label={state.label} tone={state.tone} />}
                    {document?.reason && <div className="mt-1 max-w-[240px] text-xs text-[#8E1F1F]">{document.reason}</div>}
                  </td>
                  <td>
                    {document && inReview && (
                      <div className="flex flex-wrap justify-end gap-2">
                        {document.status !== 'APPROVED' && (
                          <Button
                            variant="secondary"
                            className="h-9 min-h-9"
                            disabled={decideDocument.isPending}
                            onClick={() => decideDocument.mutate({ documentId: document.id, approve: true })}
                          >
                            Approve
                          </Button>
                        )}
                        {document.status !== 'REJECTED' && (
                          <ReasonAction
                            label="Reject"
                            prompt="Why is this document not acceptable?"
                            confirmLabel="Reject document"
                            pending={decideDocument.isPending}
                            onConfirm={(reason) => decideDocument.mutate({ documentId: document.id, approve: false, reason })}
                          />
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
        {decideDocument.error && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(decideDocument.error)} />
          </div>
        )}
      </div>

      {inReview && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Decision</h2>
          {undecided > 0 ? (
            <MissingList title="Before deciding" items={[`${undecided} document${undecided === 1 ? '' : 's'} still to approve or reject`]} />
          ) : rejected > 0 ? (
            <p className="text-sm text-body">
              {rejected} document{rejected === 1 ? ' was' : 's were'} rejected: return the KYC so the customer can correct it.
            </p>
          ) : (
            <p className="text-sm text-body">All documents are approved. You can verify the KYC.</p>
          )}
          <FormError message={complete.error ? errorMessage(complete.error) : null} />
          <div className="flex flex-wrap gap-2">
            {actions.includes('verify-kyc') && (
              <Button
                disabled={complete.isPending || undecided > 0 || rejected > 0}
                onClick={() => complete.mutate({ decision: 'VERIFY' })}
              >
                Verify KYC
              </Button>
            )}
            {actions.includes('reject-kyc') && (
              <ReasonAction
                label="Return to customer"
                prompt="What should the customer correct? They will see this note."
                confirmLabel="Return KYC"
                disabled={undecided > 0}
                pending={complete.isPending}
                onConfirm={(note) => complete.mutate({ decision: 'RETURN', note })}
              />
            )}
          </div>
        </div>
      )}

      <CustomerAccountPanel customerId={id} detail={detail.data} />

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="card">
          <h2 className="section-title">Contacts</h2>
          <ul className="mt-3 flex flex-col gap-2 text-sm">
            {contacts.map((contact) => (
              <li key={contact.email}>
                <span className="font-semibold">{contact.name}</span>
                {contact.primary && <span className="ml-1 text-xs text-muted">(primary)</span>}
                <div className="text-xs text-muted">
                  {contact.email} · {contact.mobile}
                </div>
              </li>
            ))}
          </ul>
        </div>
        <HistoryCard entries={history} />
      </div>
    </section>
  )
}
