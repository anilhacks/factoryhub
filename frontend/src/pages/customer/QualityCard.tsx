import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, Notice } from '../../components/ui/Field'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { documentKindLabel, locationLabel } from '../../lib/quality'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { saveBlob } from '../../lib/upload'
import { ReasonAction } from '../backoffice/ReviewParts'
import { MeasurementTable, QapSummary, QualityChip } from '../shared/QualityParts'

type ClientQuality = Schemas['ClientQuality']

/**
 * The order's quality for the client (ST-22.2, ST-22.5, ST-22.6): approve the QAP, see inspection results, decide
 * concessions and approve the QC documents. Nothing about who makes the parts.
 */
export function CustomerQualityCard({ orderId }: { orderId: string }) {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const [fileError, setFileError] = useState<string | null>(null)
  const quality = useQuery({
    queryKey: ['my-order-quality', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/quality', { params: { path: { orderId } } })),
  })
  const path = { params: { path: { orderId } } }
  const done = (data: ClientQuality, message: string) => {
    queryClient.setQueryData(['my-order-quality', orderId], data)
    setNotice(message)
  }
  const approveQap = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/my-orders/{orderId}/quality/qap/approve', path)),
    onSuccess: (data) => done(data, 'Thank you. The QAP is approved.'),
  })
  const returnQap = useMutation({
    mutationFn: async (comment: string) => unwrap(await api.POST('/api/v1/my-orders/{orderId}/quality/qap/return', { ...path, body: { comment } })),
    onSuccess: (data) => done(data, 'Your comments went to factoryHub Quality.'),
  })
  const approvePack = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/my-orders/{orderId}/quality/pack/approve', path)),
    onSuccess: (data) => done(data, 'Thank you. The QC documents are approved.'),
  })
  const returnPack = useMutation({
    mutationFn: async (comment: string) => unwrap(await api.POST('/api/v1/my-orders/{orderId}/quality/pack/return', { ...path, body: { comment } })),
    onSuccess: (data) => done(data, 'Your comments went to factoryHub Quality.'),
  })

  async function download(documentId: string, fileName: string) {
    setFileError(null)
    try {
      const blob = unwrap(
        await api.GET('/api/v1/my-orders/{orderId}/quality/documents/{documentId}', {
          params: { path: { orderId, documentId } },
          parseAs: 'blob',
        }),
      ) as Blob
      saveBlob(blob, fileName)
    } catch (failure) {
      setFileError(errorMessage(failure))
    }
  }

  if (!quality.data) return null
  const data = quality.data
  const nothingYet = !data.qap && data.inspections.length === 0
  return (
    <div className="card flex flex-col gap-5">
      <div>
        <h2 className="section-title">Quality</h2>
        <p className="mt-1 text-sm text-muted">
          {nothingYet
            ? 'factoryHub Quality is preparing the quality assurance plan (QAP) for your approval.'
            : 'The QAP you approve sets what is inspected at each hold point. Results and QC documents appear here.'}
        </p>
      </div>
      <Notice message={notice} />
      {data.qap && (
        <div className="flex flex-col gap-3">
          <p className="flex items-center gap-2 text-sm font-semibold">
            Quality assurance plan, revision {data.qap.revision} <QualityChip status={data.qap.status} />
          </p>
          <QapSummary qap={data.qap} />
          {data.qap.status === 'SENT' && data.mayDecide && (
            <div className="flex flex-wrap gap-2">
              <Button variant="primary" className="h-9 min-h-9" disabled={approveQap.isPending} onClick={() => approveQap.mutate()}>
                Approve QAP
              </Button>
              <ReasonAction
                label="Send comments"
                prompt="What should change?"
                confirmLabel="Send comments"
                pending={returnQap.isPending}
                error={returnQap.error ? errorMessage(returnQap.error) : null}
                onConfirm={(comment) => returnQap.mutate(comment)}
              />
            </div>
          )}
          <FormError message={approveQap.error ? errorMessage(approveQap.error) : null} />
          {data.qap.status === 'SENT' && !data.mayDecide && <p className="text-xs text-muted">Your account owner or an admin approves the QAP.</p>}
        </div>
      )}

      {data.concessions.length > 0 && (
        <div className="flex flex-col gap-3">
          <p className="text-sm font-semibold">Concessions</p>
          {data.concessions.map((concession) => (
            <ConcessionRow key={concession.id} orderId={orderId} concession={concession} mayDecide={data.mayDecide} onDone={done} />
          ))}
        </div>
      )}

      {data.inspections.length > 0 && (
        <div className="flex flex-col gap-3">
          <p className="text-sm font-semibold">Inspections</p>
          {data.inspections.map((inspection, index) => (
            <div key={`${inspection.holdPoint}-${inspection.attempt}-${index}`} className="flex flex-col gap-2 rounded-lg border border-line p-3">
              <p className="flex flex-wrap items-center gap-2 text-sm">
                <span className="font-semibold">{inspection.holdPointLabel}</span>
                {inspection.attempt > 1 && <span className="text-muted">re-inspection</span>}
                <QualityChip status={inspection.status} />
              </p>
              <p className="text-xs text-muted">
                {locationLabel(inspection.location, inspection.tpiaName)}
                {inspection.inspectedAt
                  ? ` · inspected ${formatDateTime(inspection.inspectedAt)}`
                  : inspection.scheduledOn
                    ? ` · planned ${formatDate(inspection.scheduledOn)}`
                    : ''}
              </p>
              {inspection.resultNote && <p className="text-sm">{inspection.resultNote}</p>}
              <MeasurementTable rows={inspection.measurements} />
            </div>
          ))}
        </div>
      )}

      {data.pack && (
        <div className="flex flex-col gap-3">
          <p className="flex items-center gap-2 text-sm font-semibold">
            QC documents <QualityChip status={data.pack.status} />
          </p>
          <ul className="flex flex-col gap-1 text-sm">
            {data.documents.map((document) => (
              <li key={document.id}>
                <button type="button" className="text-ink underline" onClick={() => void download(document.id, document.fileName)}>
                  {document.title}
                </button>{' '}
                <span className="text-muted">· {documentKindLabel(document.kind)}</span>
              </li>
            ))}
          </ul>
          <FormError message={fileError} />
          {data.pack.status === 'SENT' && data.mayDecide && (
            <div className="flex flex-wrap gap-2">
              <Button variant="primary" className="h-9 min-h-9" disabled={approvePack.isPending} onClick={() => approvePack.mutate()}>
                Approve QC documents
              </Button>
              <ReasonAction
                label="Send comments"
                prompt="What is missing or wrong?"
                confirmLabel="Send comments"
                pending={returnPack.isPending}
                error={returnPack.error ? errorMessage(returnPack.error) : null}
                onConfirm={(comment) => returnPack.mutate(comment)}
              />
            </div>
          )}
          <FormError message={approvePack.error ? errorMessage(approvePack.error) : null} />
          {data.pack.status === 'APPROVED' && <p className="text-sm text-[#22602D]">You approved the QC documents {data.pack.decidedAt ? formatDateTime(data.pack.decidedAt) : ''}.</p>}
        </div>
      )}
    </div>
  )
}

function ConcessionRow({
  orderId,
  concession,
  mayDecide,
  onDone,
}: {
  orderId: string
  concession: Schemas['Concession']
  mayDecide: boolean
  onDone: (data: ClientQuality, message: string) => void
}) {
  const path = { params: { path: { orderId, ncrId: concession.id } } }
  const accept = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/my-orders/{orderId}/quality/concessions/{ncrId}/accept', path)),
    onSuccess: (data) => onDone(data, 'Concession accepted.'),
  })
  const refuse = useMutation({
    mutationFn: async (comment: string) => unwrap(await api.POST('/api/v1/my-orders/{orderId}/quality/concessions/{ncrId}/refuse', { ...path, body: { comment } })),
    onSuccess: (data) => onDone(data, 'Concession refused. factoryHub Quality will arrange rework or replacement.'),
  })
  return (
    <div className="flex flex-col gap-2 rounded-lg border border-line p-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <span className="font-mono font-semibold">{concession.ncrNumber}</span> · {concession.holdPointLabel} inspection
        <QualityChip status={concession.status} />
      </p>
      <p>Found: {concession.description}</p>
      <p className="text-muted">factoryHub proposes to use the parts as they are: {concession.reason}</p>
      {concession.clientDecision && (
        <p className="text-muted">
          You {concession.clientDecision === 'ACCEPTED' ? 'accepted' : 'refused'}
          {concession.clientComment ? `: ${concession.clientComment}` : '.'}
        </p>
      )}
      {concession.status === 'AWAITING_CLIENT' && mayDecide && (
        <div className="flex flex-wrap gap-2">
          <Button variant="primary" className="h-9 min-h-9" disabled={accept.isPending} onClick={() => accept.mutate()}>
            Accept as is
          </Button>
          <ReasonAction
            label="Refuse"
            prompt="Why not? factoryHub will arrange rework or replacement."
            confirmLabel="Refuse concession"
            pending={refuse.isPending}
            error={refuse.error ? errorMessage(refuse.error) : null}
            onConfirm={(comment) => refuse.mutate(comment)}
          />
        </div>
      )}
      <FormError message={accept.error ? errorMessage(accept.error) : null} />
    </div>
  )
}
