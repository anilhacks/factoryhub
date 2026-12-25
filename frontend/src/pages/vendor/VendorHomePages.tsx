import { VendorWork } from './VendorWork'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { FormError, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { auditKindLabel, vendorAgreementState } from '../../lib/audits'
import { formatDate, formatDateTime, vendorStatusTone } from '../../lib/statuses'

function useOnboarding() {
  return useQuery({
    queryKey: ['my-vendor-onboarding'],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendors/me/onboarding')),
  })
}

/** The vendor's home (ST-12.5, ST-26.2): where onboarding stands, booked visits, CAPA, and pilot status. */
export function VendorDashboardPage() {
  const onboarding = useOnboarding()
  const visits = useQuery({
    queryKey: ['my-vendor-visits'],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendors/me/visits')),
  })
  if (onboarding.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (onboarding.isError) return <FormError message={errorMessage(onboarding.error)} />
  const data = onboarding.data
  const waitingForSignature = data.agreements.some((agreement) => agreement.canUploadSignedCopy)

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="page-title">Dashboard</h1>
          <p className="page-sub">
            {data.vendorNumber ? `Vendor ID ${data.vendorNumber} · active since ${formatDate(data.activatedAt)}` : 'Your onboarding with factoryHub.'}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {data.pilot && <StatusChip label="Pilot vendor" tone="orange" />}
          <StatusChip label={data.statusName} tone={vendorStatusTone(data.status)} />
        </div>
      </div>
      <VendorWork />
      {data.pilot && (
        <div className="card border-[#F6CFB2] bg-[#FDEBDD]/40 text-sm">
          <strong>Pilot jobs first.</strong> As a new vendor you receive low-risk jobs, one at a time, until your first order passes
          factoryHub's inspection.
        </div>
      )}
      {waitingForSignature && (
        <div className="card border-[#F1DFA6] bg-[#FFF4D6] text-sm text-[#5C4300]">
          Your agreements are ready to sign.{' '}
          <Link to="/vendor/agreements" className="link-button">
            Open agreements
          </Link>
        </div>
      )}
      {visits.data?.capa && (
        <div className="card flex flex-col gap-1 text-sm">
          <h2 className="section-title">Corrective action due {formatDate(visits.data.capa.dueOn)}</h2>
          <p className="whitespace-pre-line">{visits.data.capa.findings}</p>
          <p className="text-muted">Tell your factoryHub contact when it is complete so the re-audit can be booked.</p>
        </div>
      )}
      <div className="grid gap-6 lg:grid-cols-[2fr_1fr]">
        <div className="card">
          <h2 className="section-title">Onboarding</h2>
          <ol className="mt-4 flex flex-col gap-3">
            {data.steps.map((step, index) => (
              <li key={step.index} className="flex items-center gap-3 text-sm">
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
                <span className="sr-only">{step.state === 'DONE' ? 'done' : step.state === 'CURRENT' ? 'in progress' : 'to do'}</span>
              </li>
            ))}
          </ol>
        </div>
        <div className="card text-sm">
          <h2 className="section-title">Booked visits</h2>
          {visits.isError && <FormError message={errorMessage(visits.error)} />}
          {visits.data && visits.data.visits.length === 0 && <p className="mt-2 text-muted">No visit booked.</p>}
          <ul className="mt-2 flex flex-col gap-3">
            {visits.data?.visits.map((visit) => (
              <li key={visit.id}>
                <div className="font-semibold text-ink">{auditKindLabel(visit.kind)}</div>
                <div>{formatDateTime(visit.scheduledFor)}</div>
                {visit.agenda && <div className="whitespace-pre-line text-muted">{visit.agenda}</div>}
              </li>
            ))}
          </ul>
        </div>
      </div>
    </section>
  )
}

/** The vendor's agreements (ST-12.2, ST-12.3): download, sign, upload the signed copy. */
export function VendorAgreementsPage() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const onboarding = useOnboarding()
  const upload = useMutation({
    mutationFn: async ({ agreementId, fileId }: { agreementId: string; fileId: string }) =>
      unwrap(
        await api.PUT('/api/v1/vendors/me/agreements/{agreementId}/signed-copy', {
          params: { path: { agreementId } },
          body: { fileId },
        }),
      ),
    onSuccess: (data) => {
      queryClient.setQueryData(['my-vendor-onboarding'], data)
      setNotice('Signed copy uploaded. factoryHub will check it.')
    },
  })
  if (onboarding.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (onboarding.isError) return <FormError message={errorMessage(onboarding.error)} />
  const agreements = onboarding.data.agreements.filter((agreement) => agreement.current || agreement.inForce)

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Agreements</h1>
        <p className="page-sub">Download each agreement, sign every page, and upload the signed copy.</p>
      </div>
      <Notice message={notice} />
      <FormError message={upload.error ? errorMessage(upload.error) : null} />
      {agreements.length === 0 ? (
        <p className="card text-sm text-muted">Your agreements are sent once the audits and commercials are complete.</p>
      ) : (
        <ul className="flex flex-col gap-3">
          {agreements.map((agreement) => {
            const state = vendorAgreementState(agreement)
            return (
              <li key={agreement.id} className="card flex flex-col gap-2 text-sm">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h2 className="section-title">{agreement.title}</h2>
                  <StatusChip label={state.label} tone={state.tone} />
                </div>
                <div>
                  <FileLink fileId={agreement.generatedFileId} fileName={agreement.generatedFileName ?? `${agreement.title}.pdf`} />
                </div>
                {agreement.status === 'REJECTED' && agreement.rejectionReason && (
                  <p className="text-[#8E1F1F]">Not accepted: {agreement.rejectionReason}</p>
                )}
                {agreement.signedFileId && (
                  <p className="text-muted">
                    Signed copy: <FileLink fileId={agreement.signedFileId} fileName={agreement.signedFileName ?? 'Signed copy'} /> ·{' '}
                    {formatDateTime(agreement.signedUploadedAt)}
                  </p>
                )}
                {agreement.validFrom && (
                  <p className="text-muted">
                    Valid {formatDate(agreement.validFrom)} – {formatDate(agreement.validUntil)}
                  </p>
                )}
                {agreement.canUploadSignedCopy && (
                  <FileUpload
                    purpose="VENDOR_AGREEMENT"
                    label={agreement.signedFileId ? 'Upload again' : 'Upload signed copy'}
                    disabled={upload.isPending}
                    onUploaded={(file) => upload.mutateAsync({ agreementId: agreement.id, fileId: file.id })}
                  />
                )}
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}
