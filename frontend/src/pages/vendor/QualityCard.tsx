import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { documentKindLabel, locationLabel, QC_DOCUMENT_KINDS, type QcDocumentKind } from '../../lib/quality'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { uploadFile } from '../../lib/upload'
import { MeasurementTable, QapSummary, QualityChip } from '../shared/QualityParts'

/**
 * Quality on a purchase order for the vendor (EP-22): the approved QAP it works to, its inspections and NCRs, and
 * the QC documents it adds (MTC, inspection reports, FAI).
 */
export function VendorQualityCard({ poNumber }: { poNumber: string }) {
  const queryClient = useQueryClient()
  const [kind, setKind] = useState<QcDocumentKind>('MATERIAL_TEST_CERTIFICATE')
  const [title, setTitle] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [inputKey, setInputKey] = useState(0)
  const [notice, setNotice] = useState<string | null>(null)
  const quality = useQuery({
    queryKey: ['vendor-po-quality', poNumber],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-pos/{poNumber}/quality', { params: { path: { poNumber } } })),
  })
  const add = useMutation({
    mutationFn: async () => {
      const fileId = (await uploadFile(file as File, 'QC_DOCUMENT', () => {})).id
      return unwrap(await api.POST('/api/v1/vendor-pos/{poNumber}/quality/documents', { params: { path: { poNumber } }, body: { kind, title, fileId } }))
    },
    onSuccess: (data) => {
      queryClient.setQueryData(['vendor-po-quality', poNumber], data)
      setTitle('')
      setFile(null)
      setInputKey((key) => key + 1)
      setNotice('Document sent to factoryHub Quality.')
    },
  })
  if (!quality.data) return null
  const data = quality.data
  return (
    <div className="card flex flex-col gap-5">
      <div>
        <h2 className="section-title">Quality</h2>
        <p className="mt-1 text-xs text-muted">
          {data.qap
            ? 'Work to this quality plan. At each hold point factoryHub inspects the parts; report the next stage once the inspection passes.'
            : 'The quality plan is not approved yet. Stages with a hold point wait for it.'}
        </p>
      </div>
      <Notice message={notice} />
      {data.qap && <QapSummary qap={data.qap} showReasons />}

      {data.inspections.length > 0 && (
        <div className="flex flex-col gap-3">
          <p className="text-sm font-semibold">Inspections</p>
          {data.inspections.map((inspection) => (
            <div key={inspection.id ?? `${inspection.holdPoint}-${inspection.attempt}`} className="flex flex-col gap-2 rounded-lg border border-line p-3">
              <p className="flex flex-wrap items-center gap-2 text-sm">
                <span className="font-semibold">{inspection.holdPointLabel}</span>
                {inspection.attempt > 1 && <span className="text-muted">re-inspection {inspection.attempt}</span>}
                <QualityChip status={inspection.status} />
              </p>
              <p className="text-xs text-muted">
                {locationLabel(inspection.location, inspection.tpiaName)}
                {inspection.scheduledOn ? ` · ${formatDate(inspection.scheduledOn)}` : ' · date to be set'}
                {inspection.inspectedAt ? ` · inspected ${formatDateTime(inspection.inspectedAt)}` : ''}
              </p>
              {inspection.resultNote && <p className="text-sm">{inspection.resultNote}</p>}
              <MeasurementTable rows={inspection.measurements} />
            </div>
          ))}
        </div>
      )}

      {data.ncrs.length > 0 && (
        <div className="flex flex-col gap-3">
          <p className="text-sm font-semibold">Non-conformance reports</p>
          {data.ncrs.map((ncr) => (
            <div key={ncr.ncrNumber} className="flex flex-col gap-1 rounded-lg border border-line p-3 text-sm">
              <p className="flex flex-wrap items-center gap-2">
                <span className="font-mono font-semibold">{ncr.ncrNumber}</span> · {ncr.holdPointLabel}
                <QualityChip status={ncr.status} />
              </p>
              <p>{ncr.description}</p>
              {ncr.disposition && (
                <p className="text-muted">
                  {ncr.disposition === 'REWORK' ? 'Rework' : ncr.disposition === 'REJECT' ? 'Rejected, replace' : 'Use as is, subject to the client'}:{' '}
                  {ncr.dispositionReason}
                </p>
              )}
              {ncr.outcome && <p className="text-muted">Outcome: {ncr.outcome}</p>}
            </div>
          ))}
        </div>
      )}

      <div className="flex flex-col gap-3">
        <p className="text-sm font-semibold">QC documents</p>
        {data.documents.length === 0 && <p className="text-sm text-muted">Add material test certificates, your inspection reports and FAI here.</p>}
        {data.documents.map((document) => (
          <p key={document.id} className="flex flex-wrap items-center gap-2 text-sm">
            <span className="font-semibold">{document.title}</span> · {documentKindLabel(document.kind)} · {document.fileName}
            <QualityChip status={document.status} />
            {document.reviewNote && <span className="block w-full text-muted">Rejected: {document.reviewNote}</span>}
          </p>
        ))}
        {data.mayUpload ? (
          <form
            className="grid gap-3 rounded-lg border border-line bg-page p-3 sm:grid-cols-2"
            onSubmit={(event) => {
              event.preventDefault()
              add.mutate()
            }}
          >
            <label className="block text-[13px] font-semibold text-label">
              Kind
              <select className={inputClass} value={kind} onChange={(event) => setKind(event.target.value as QcDocumentKind)}>
                {QC_DOCUMENT_KINDS.map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            </label>
            <label className="block text-[13px] font-semibold text-label">
              Title
              <input className={inputClass} required maxLength={200} value={title} onChange={(event) => setTitle(event.target.value)} />
            </label>
            <label className="block text-[13px] font-semibold text-label sm:col-span-2">
              File (PDF or photo)
              <input
                key={inputKey}
                type="file"
                required
                accept="application/pdf,image/jpeg,image/png"
                className="mt-1.5 block text-sm"
                onChange={(event) => setFile(event.target.files?.[0] ?? null)}
              />
            </label>
            <div className="sm:col-span-2">
              <FormError message={add.error ? errorMessage(add.error) : null} />
            </div>
            <div>
              <Button type="submit" variant="primary" className="h-11 min-h-11 w-full sm:w-auto" disabled={!file || add.isPending}>
                {add.isPending ? 'Sending…' : 'Add document'}
              </Button>
            </div>
          </form>
        ) : (
          <p className="text-xs text-muted">The QC documents are with the client; no more can be added now.</p>
        )}
      </div>
    </div>
  )
}
