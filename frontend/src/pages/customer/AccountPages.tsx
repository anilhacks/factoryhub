import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { choiceClass, FormError, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import {
  agreementStatus,
  PAYMENT_TERMS,
  paymentTermsLabel,
  visibleAgreements,
  type Account,
  type AgreementView,
} from '../../lib/account'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { customerStatusTone, formatDate, formatDateTime } from '../../lib/statuses'

const ACCOUNT_KEY = ['my-account']

function useMyAccount() {
  return useQuery({
    queryKey: ACCOUNT_KEY,
    queryFn: async () => unwrap(await api.GET('/api/v1/customers/me/account')),
  })
}

/** Customer dashboard (ST-08.5 progress, ST-07.2 contacts, ST-08.3 RFQ availability). */
export function CustomerDashboardPage() {
  const account = useMyAccount()
  if (account.isPending) return <p className="text-sm text-muted">Loading your account…</p>
  if (account.isError) return <FormError message={errorMessage(account.error)} />
  const data = account.data
  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="page-title">Dashboard</h1>
          <p className="page-sub">
            {data.customerNumber ? `Customer ID ${data.customerNumber}` : 'Your factoryHub account is being set up.'}
          </p>
        </div>
        <StatusChip label={data.statusName} tone={customerStatusTone(data.status)} />
      </div>
      <RfqBanner account={data} />
      <div className="grid gap-6 lg:grid-cols-[2fr_1fr]">
        <OnboardingSteps account={data} />
        <ContactsCard account={data} />
      </div>
    </section>
  )
}

function OnboardingSteps({ account }: { account: Account }) {
  const links: Record<string, string> = { KYC: '/customer/kyc', TERMS: '/customer/agreements', AGREEMENTS: '/customer/agreements' }
  return (
    <div className="card">
      <h2 className="section-title">Account set-up</h2>
      <ol className="mt-4 flex flex-col gap-3">
        {account.steps.map((step, index) => (
          <li key={step.code} className="flex items-center gap-3 text-sm">
            <span
              aria-hidden
              className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full border text-xs font-semibold ${
                step.state === 'DONE'
                  ? 'border-ink bg-ink text-white'
                  : step.state === 'CURRENT'
                    ? 'border-ink bg-cream text-ink'
                    : 'border-line-strong bg-white text-muted'
              }`}
            >
              {step.state === 'DONE' ? '✓' : index + 1}
            </span>
            <span className={step.state === 'TODO' ? 'text-muted' : 'font-semibold text-ink'}>{step.name}</span>
            <span className="sr-only">
              {step.state === 'DONE' ? 'done' : step.state === 'CURRENT' ? 'in progress' : 'to do'}
            </span>
            {step.state === 'CURRENT' && links[step.code] && (
              <Link to={links[step.code]} className="link-button ml-auto">
                Open
              </Link>
            )}
          </li>
        ))}
      </ol>
    </div>
  )
}

function ContactsCard({ account }: { account: Account }) {
  const people = [
    { role: 'Relationship manager', person: account.relationshipManager },
    { role: 'Technical sales engineer', person: account.engineer },
  ]
  return (
    <div className="card">
      <h2 className="section-title">Your factoryHub contacts</h2>
      <ul className="mt-3 flex flex-col gap-3 text-sm">
        {people.map(({ role, person }) => (
          <li key={role}>
            <div className="text-xs text-muted">{role}</div>
            {person ? (
              <>
                <div className="font-semibold">{person.name}</div>
                <div className="text-xs text-muted">
                  <a className="underline-offset-2 hover:underline" href={`mailto:${person.email}`}>
                    {person.email}
                  </a>
                  {person.mobile ? ` · ${person.mobile}` : ''}
                </div>
              </>
            ) : (
              <div className="text-muted">To be assigned</div>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}

/** Whether RFQs are open, and if not, why (the hard gate of FR-WF-02). */
export function RfqBanner({ account }: { account: Account }) {
  if (account.rfq.allowed) {
    return (
      <div className="card flex flex-wrap items-center justify-between gap-3 text-sm">
        <span>
          <strong>RFQs are open.</strong> Send drawings for a quote; they go to vendors by factoryHub Ref No. only.
        </span>
        <Link to="/customer/rfqs" className="link-button">
          RFQs &amp; quotes
        </Link>
      </div>
    )
  }
  return (
    <div className="card border-[#F6CFB2] bg-[#FDEBDD]/40 text-sm" role="status">
      <strong>RFQs are not open yet.</strong> {account.rfq.message}.
      {account.rfq.missing.length > 0 && <span> Still needed: {account.rfq.missing.join(', ')}.</span>}{' '}
      {(account.rfq.code === 'AGREEMENTS_NOT_SIGNED' || account.rfq.code === 'AGREEMENT_EXPIRED') && (
        <Link to="/customer/agreements" className="link-button">
          Open agreements
        </Link>
      )}
      {account.rfq.code === 'KYC_NOT_VERIFIED' && (
        <Link to="/customer/kyc" className="link-button">
          Open KYC
        </Link>
      )}
    </div>
  )
}

/** RFQ screen until EP-14 is built: shows the gate when RFQs are closed. */
export function CustomerRfqsPage() {
  const account = useMyAccount()
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">RFQs &amp; quotes</h1>
        <p className="page-sub">Send drawings for a quote and compare the quotes you receive.</p>
      </div>
      {account.isPending && <p className="text-sm text-muted">Loading…</p>}
      {account.isError && <FormError message={errorMessage(account.error)} />}
      {account.data && <RfqBanner account={account.data} />}
      {account.data?.rfq.allowed && (
        <div className="card text-sm text-muted">Raising RFQs comes in the next increment (EP-14).</div>
      )}
    </section>
  )
}

/** Payment terms (ST-07.3) and NDA / MSA signing (ST-08.1, ST-08.2). */
export function CustomerAgreementsPage() {
  const queryClient = useQueryClient()
  const account = useMyAccount()
  const [notice, setNotice] = useState<string | null>(null)
  const update = (data: Account) => queryClient.setQueryData(ACCOUNT_KEY, data)
  const terms = useMutation({
    mutationFn: async (value: 'ADVANCE' | 'MILESTONE') =>
      unwrap(await api.PUT('/api/v1/customers/me/payment-terms', { body: { terms: value } })),
    onSuccess: (data) => {
      update(data)
      setNotice('Payment terms saved.')
    },
  })
  const signed = useMutation({
    mutationFn: async ({ agreementId, fileId }: { agreementId: string; fileId: string }) =>
      unwrap(
        await api.PUT('/api/v1/customers/me/agreements/{agreementId}/signed-copy', {
          params: { path: { agreementId } },
          body: { fileId },
        }),
      ),
    onSuccess: (data) => {
      update(data)
      setNotice('Signed copy uploaded. factoryHub will check it and let you know.')
    },
  })

  if (account.isPending) return <p className="text-sm text-muted">Loading your agreements…</p>
  if (account.isError) return <FormError message={errorMessage(account.error)} />
  const data = account.data
  const agreements = visibleAgreements(data.agreements)

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Terms &amp; agreements</h1>
        <p className="page-sub">Choose how you pay, then sign the mutual NDA and the master services agreement.</p>
      </div>
      <Notice message={notice} />

      <div className="card flex flex-col gap-3">
        <h2 className="section-title">Payment terms</h2>
        {data.paymentTerms.editable ? (
          <fieldset className="grid gap-3 md:grid-cols-2" disabled={terms.isPending}>
            <legend className="sr-only">Payment terms</legend>
            {PAYMENT_TERMS.map((option) => (
              <label key={option.value} className={`${choiceClass} items-start py-3`}>
                <input
                  type="radio"
                  name="terms"
                  className="mt-1"
                  checked={data.paymentTerms.terms === option.value}
                  onChange={() => terms.mutate(option.value)}
                />
                <span>
                  <span className="block font-semibold">{option.label}</span>
                  <span className="block text-xs text-muted">{option.description}</span>
                </span>
              </label>
            ))}
          </fieldset>
        ) : (
          <p className="text-sm">
            <strong>{paymentTermsLabel(data.paymentTerms.terms)}</strong>
            {data.paymentTerms.acceptedAt && (
              <span className="text-muted"> · chosen {formatDate(data.paymentTerms.acceptedAt)}</span>
            )}
            {!data.paymentTerms.terms && (
              <span className="block text-xs text-muted">You can choose once your KYC is verified.</span>
            )}
            {data.paymentTerms.terms && (
              <span className="block text-xs text-muted">To change them, ask your relationship manager.</span>
            )}
          </p>
        )}
        <FormError message={terms.error ? errorMessage(terms.error) : null} />
      </div>

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Agreements</h2>
          <p className="mt-1 text-xs text-muted">
            Download each agreement, sign every page, and upload the signed copy (PDF or a clear photo).
          </p>
        </div>
        {agreements.length === 0 ? (
          <p className="px-5 pb-5 text-sm text-muted">
            factoryHub will prepare your NDA and MSA once your profile is complete. You will get an email.
          </p>
        ) : (
          <table className="data-table min-w-[760px]">
            <thead>
              <tr>
                <th scope="col">Agreement</th>
                <th scope="col">Status</th>
                <th scope="col">Valid</th>
                <th scope="col">Signed copy</th>
              </tr>
            </thead>
            <tbody>
              {agreements.map((agreement) => (
                <AgreementRow
                  key={agreement.id}
                  agreement={agreement}
                  onUploaded={(fileId) => signed.mutateAsync({ agreementId: agreement.id, fileId })}
                />
              ))}
            </tbody>
          </table>
        )}
        {signed.error && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(signed.error)} />
          </div>
        )}
      </div>
    </section>
  )
}

function AgreementRow({ agreement, onUploaded }: { agreement: AgreementView; onUploaded: (fileId: string) => Promise<unknown> }) {
  const state = agreementStatus(agreement)
  return (
    <tr>
      <td>
        <div className="font-semibold">{agreement.title}</div>
        <div className="text-xs text-muted">
          {agreement.revision > 1 ? `Renewal ${agreement.revision} · ` : ''}
          <FileLink fileId={agreement.generatedFileId} fileName={agreement.generatedFileName ?? 'Download'} />
        </div>
      </td>
      <td>
        <StatusChip label={state.label} tone={state.tone} />
        {agreement.status === 'REJECTED' && agreement.rejectionReason && (
          <div className="mt-1 max-w-[260px] text-xs text-[#8E1F1F]">{agreement.rejectionReason}</div>
        )}
      </td>
      <td className="text-sm">
        {agreement.validFrom ? `${formatDate(agreement.validFrom)} – ${formatDate(agreement.validUntil)}` : '—'}
      </td>
      <td>
        {agreement.signedFileId && (
          <div className="mb-1 text-sm">
            <FileLink fileId={agreement.signedFileId} fileName={agreement.signedFileName ?? 'Signed copy'} />
            <div className="text-xs text-muted">{formatDateTime(agreement.signedUploadedAt)}</div>
          </div>
        )}
        {agreement.canUploadSignedCopy && (
          <FileUpload
            purpose="CUSTOMER_AGREEMENT"
            label={agreement.signedFileId ? 'Upload a corrected copy' : 'Upload signed copy'}
            onUploaded={(file) => onUploaded(file.id)}
          />
        )}
      </td>
    </tr>
  )
}
