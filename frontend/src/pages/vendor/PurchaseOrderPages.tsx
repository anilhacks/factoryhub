import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { vendorPoTone } from '../../lib/orders'
import { formatInr } from '../../lib/rfqs'
import { formatDate, formatDateTime } from '../../lib/statuses'
import { saveBlob, uploadFile } from '../../lib/upload'
import { VendorPaymentCard } from './PaymentPages'
import { VendorQualityCard } from './QualityCard'
import { StageList, UpdateLog } from '../shared/ProductionParts'
import { ReasonAction } from '../backoffice/ReviewParts'

type Po = Schemas['VendorPoDetail']

/** The vendor's purchase orders from factoryHub (ST-20.2), by PO Number and Ref No.: no client name anywhere. */
export function VendorPurchaseOrdersPage() {
  const pos = useQuery({ queryKey: ['vendor-pos'], queryFn: async () => unwrap(await api.GET('/api/v1/vendor-pos')) })
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Purchase orders</h1>
        <p className="page-sub">Purchase orders from factoryHub. Acknowledge each one, or raise a query, within two days.</p>
      </div>
      <div className="table-wrap">
        {pos.isPending && <p className="p-5 text-sm text-muted">Loading…</p>}
        {pos.isError && (
          <div className="p-5">
            <FormError message={errorMessage(pos.error)} />
          </div>
        )}
        {pos.data && pos.data.length === 0 && <p className="p-5 text-sm text-muted">No purchase orders yet.</p>}
        {pos.data && pos.data.length > 0 && (
          <table className="data-table min-w-[760px]">
            <thead>
              <tr>
                <th scope="col">PO Number</th>
                <th scope="col">Ref No.</th>
                <th scope="col">Parts</th>
                <th scope="col">Value (excl. GST)</th>
                <th scope="col">Due</th>
                <th scope="col">Status</th>
                <th scope="col">Issued</th>
              </tr>
            </thead>
            <tbody>
              {pos.data.map((row) => (
                <tr key={row.poNumber}>
                  <td className="font-mono text-xs">
                    <Link className="font-semibold text-ink underline-offset-2 hover:underline" to={row.poNumber}>
                      {row.poNumber}
                    </Link>
                  </td>
                  <td className="font-mono text-xs">{row.refNo}</td>
                  <td>{row.partCount}</td>
                  <td className="whitespace-nowrap">{formatInr(row.total)}</td>
                  <td className="whitespace-nowrap">{formatDate(row.dueDate)}</td>
                  <td>
                    <StatusChip label={row.statusName} tone={vendorPoTone(row.status)} />
                  </td>
                  <td className="whitespace-nowrap text-xs">{formatDateTime(row.issuedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

export function VendorPurchaseOrderPage() {
  const { poNumber = '' } = useParams()
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const [fileError, setFileError] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const po = useQuery({
    queryKey: ['vendor-po', poNumber],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-pos/{poNumber}', { params: { path: { poNumber } } })),
  })
  const done = (data: Po, message: string) => {
    queryClient.setQueryData(['vendor-po', poNumber], data)
    void queryClient.invalidateQueries({ queryKey: ['vendor-pos'] })
    setNotice(message)
  }
  const acknowledge = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/vendor-pos/{poNumber}/acknowledge', { params: { path: { poNumber } } })),
    onSuccess: (data) => done(data, 'Purchase order acknowledged. Thank you.'),
  })
  const query = useMutation({
    mutationFn: async (text: string) => unwrap(await api.POST('/api/v1/vendor-pos/{poNumber}/query', { params: { path: { poNumber } }, body: { text } })),
    onSuccess: (data) => done(data, 'Query sent to factoryHub. We will answer it here.'),
  })

  async function fetchFile(fileId: string, fileName: string, view: boolean) {
    setBusy(fileId)
    setFileError(null)
    try {
      const blob = unwrap(
        await api.GET('/api/v1/vendor-pos/{poNumber}/files/{fileId}', {
          params: { path: { poNumber, fileId }, query: { inline: view } },
          parseAs: 'blob',
        }),
      ) as Blob
      if (view) {
        const url = URL.createObjectURL(blob)
        window.open(url, '_blank', 'noopener')
        setTimeout(() => URL.revokeObjectURL(url), 60_000)
      } else {
        saveBlob(blob, fileName)
      }
    } catch (failure) {
      setFileError(errorMessage(failure))
    } finally {
      setBusy(null)
    }
  }

  if (po.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (po.isError) return <FormError message={errorMessage(po.error)} />
  const data = po.data
  const actionError = acknowledge.error ?? query.error

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <Link to=".." relative="path" className="text-sm text-muted hover:underline">
            ← Purchase orders
          </Link>
          <h1 className="page-title mt-1">{data.poNumber}</h1>
          <p className="page-sub">
            Ref No. {data.refNo} · issued {formatDateTime(data.issuedAt)} · due {formatDate(data.dueDate)}
          </p>
        </div>
        <StatusChip label={data.statusName} tone={vendorPoTone(data.status)} />
      </div>
      <Notice message={notice} />

      <div className="card flex flex-col gap-2 text-sm">
        <h2 className="section-title">Terms</h2>
        <p>
          Value {formatInr(data.total)} excl. GST · payment{' '}
          {data.paymentTermsDays != null ? `${data.paymentTermsDays} days` : 'as agreed'}
          {data.paymentTermsNote ? ` (${data.paymentTermsNote})` : ''}
        </p>
        {data.instructions && <p>Instructions: {data.instructions}</p>}
        {data.queryText && (
          <p>
            <span className="font-semibold">Your query</span> ({formatDateTime(data.queryAt)}): {data.queryText}
          </p>
        )}
        {data.answerText && (
          <p>
            <span className="font-semibold">factoryHub&apos;s answer</span> ({formatDateTime(data.answeredAt)}): {data.answerText}
          </p>
        )}
        {data.acknowledgedAt && <p className="text-muted">Acknowledged {formatDateTime(data.acknowledgedAt)}</p>}
        <FormError message={actionError ? errorMessage(actionError) : null} />
        {data.mayRespond && (
          <div className="flex flex-wrap gap-2">
            <Button variant="primary" className="h-9 min-h-9" disabled={acknowledge.isPending} onClick={() => acknowledge.mutate()}>
              Acknowledge PO
            </Button>
            <ReasonAction
              label="Raise a query"
              prompt="What needs clarifying before you start?"
              confirmLabel="Send query"
              pending={query.isPending}
              onConfirm={(text) => query.mutate(text)}
            />
          </div>
        )}
      </div>

      <ProductionCard poNumber={data.poNumber} acknowledged={data.status === 'ACKNOWLEDGED'} />
      <VendorQualityCard poNumber={data.poNumber} />
      <VendorPaymentCard poNumber={data.poNumber} />

      <div className="card flex flex-col gap-3">
        <h2 className="section-title">Lines</h2>
        <div className="overflow-x-auto">
          <table className="data-table min-w-[720px]">
            <thead>
              <tr>
                <th>Part</th>
                <th>Material</th>
                <th>Qty</th>
                <th>Price / unit</th>
                <th>Amount</th>
              </tr>
            </thead>
            <tbody>
              {data.lines.map((line) => (
                <tr key={`${line.partLabel}-${line.partRevision}`}>
                  <td>
                    <span className="font-semibold">{line.partLabel}</span> <span className="text-xs text-muted">rev {line.partRevision}</span>
                    <span className="block text-xs">{line.description}</span>
                  </td>
                  <td>{line.material ?? '—'}</td>
                  <td>{line.quantity}</td>
                  <td className="whitespace-nowrap">{formatInr(line.unitPrice)}</td>
                  <td className="whitespace-nowrap">{formatInr(line.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card flex flex-col gap-3">
        <h2 className="section-title">Drawings</h2>
        <p className="text-xs text-muted">Downloads are watermarked with your Vendor ID and logged.</p>
        <FormError message={fileError} />
        <ul className="flex flex-col gap-2 text-sm">
          {data.files.map((file) => (
            <li key={file.fileId} className="flex flex-wrap items-center gap-3">
              <span>{file.fileName}</span>
              <button type="button" className="link-button" disabled={busy === file.fileId} onClick={() => void fetchFile(file.fileId, file.fileName, true)}>
                View
              </button>
              <button type="button" className="link-button" disabled={busy === file.fileId} onClick={() => void fetchFile(file.fileId, file.fileName, false)}>
                Download
              </button>
            </li>
          ))}
        </ul>
      </div>
    </section>
  )
}

/** Production stages on the PO (ST-21.1): the vendor reports the next one, with a note and a photo from the phone. */
function ProductionCard({ poNumber, acknowledged }: { poNumber: string; acknowledged: boolean }) {
  const queryClient = useQueryClient()
  const [note, setNote] = useState('')
  const [photo, setPhoto] = useState<File | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [inputKey, setInputKey] = useState(0)
  const production = useQuery({
    queryKey: ['vendor-po-production', poNumber],
    queryFn: async () => unwrap(await api.GET('/api/v1/vendor-pos/{poNumber}/production', { params: { path: { poNumber } } })),
  })
  const report = useMutation({
    mutationFn: async (stage: string) => {
      const photoFileId = photo ? (await uploadFile(photo, 'PRODUCTION_PHOTO', () => {})).id : undefined
      return unwrap(
        await api.POST('/api/v1/vendor-pos/{poNumber}/production', {
          params: { path: { poNumber } },
          body: { stage, note: note.trim() || undefined, photoFileId },
        }),
      )
    },
    onSuccess: (data) => {
      queryClient.setQueryData(['vendor-po-production', poNumber], data)
      void queryClient.invalidateQueries({ queryKey: ['vendor-po-quality', poNumber] })
      setNote('')
      setPhoto(null)
      setInputKey((key) => key + 1)
      setNotice(`Thank you. “${data.currentStageName ?? ''}” recorded.`)
    },
  })
  if (production.isPending) return null
  if (production.isError) return <FormError message={errorMessage(production.error)} />
  const data = production.data
  return (
    <div className="card flex flex-col gap-4">
      <div>
        <h2 className="section-title">Production</h2>
        <p className="mt-1 text-xs text-muted">Report each stage when you reach it, in order. Photos and notes go to factoryHub only.</p>
      </div>
      <Notice message={notice} />
      {!acknowledged && <p className="text-sm text-muted">Acknowledge the purchase order to start reporting production.</p>}
      {acknowledged && data.nextStage && data.blockedBy && (
        <p className="rounded-lg border border-[#F1DFA6] bg-[#FFF4D6] px-3 py-2 text-sm text-[#5C4300]">
          Next: {data.nextStageName}. {data.blockedBy}
        </p>
      )}
      {data.mayUpdate && data.nextStage && (
        <form
          className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4"
          onSubmit={(event) => {
            event.preventDefault()
            report.mutate(data.nextStage as string)
          }}
        >
          <p className="text-sm font-semibold">Next: {data.nextStageName}</p>
          <label className="block text-[13px] font-semibold text-label">
            Note (optional)
            <textarea className={`${inputClass} h-16 py-2`} maxLength={2000} value={note} onChange={(event) => setNote(event.target.value)} />
          </label>
          <label className="block text-[13px] font-semibold text-label">
            Photo (optional; no labels or papers that name the client)
            <input
              key={inputKey}
              type="file"
              accept="image/jpeg,image/png"
              capture="environment"
              className="mt-1.5 block text-sm"
              onChange={(event) => setPhoto(event.target.files?.[0] ?? null)}
            />
          </label>
          <FormError message={report.error ? errorMessage(report.error) : null} />
          <div>
            <Button type="submit" variant="primary" className="h-11 min-h-11 w-full sm:w-auto" disabled={report.isPending}>
              {report.isPending ? 'Sending…' : `Mark “${data.nextStageName}” reached`}
            </Button>
          </div>
        </form>
      )}
      <StageList stages={data.stages} />
      <details className="text-sm">
        <summary className="cursor-pointer text-muted">Updates ({data.updates.length})</summary>
        <div className="mt-3">
          <UpdateLog updates={data.updates} />
        </div>
      </details>
    </div>
  )
}
