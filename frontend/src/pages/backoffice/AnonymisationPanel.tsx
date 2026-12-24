import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef, useState, type PointerEvent } from 'react'
import { PreviewButton } from '../../components/files/FilePreview'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { fileKindLabel, RFQ_FILE_ACCEPT } from '../../lib/rfqs'
import { formatDateTime, type Tone } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'
import { ReasonAction } from './ReviewParts'

type View = Schemas['AnonymisationView']
type Source = Schemas['SourceView']
type Release = Schemas['ReleaseView']
type AreaInput = Schemas['AreaInput']

const STATES: Record<string, { label: string; tone: Tone }> = {
  TO_DO: { label: 'To do', tone: 'warning' },
  FLATTENED: { label: 'Anonymised', tone: 'success' },
  CLEANED_UPLOAD: { label: 'Cleaned copy', tone: 'success' },
  EXCLUDED: { label: 'Not for vendors', tone: 'neutral' },
}

const RELEASE_STATES: Record<string, { label: string; tone: Tone }> = {
  AWAITING_CHECK: { label: 'Awaiting second check', tone: 'info' },
  RELEASED: { label: 'Released', tone: 'success' },
  REJECTED: { label: 'Returned', tone: 'danger' },
  WITHDRAWN: { label: 'Withdrawn', tone: 'neutral' },
}

/**
 * Anonymisation of an RFQ's drawings (EP-15, D-41): each original file is anonymised by the server (PDF,
 * JPG, PNG), replaced by an engineer's cleaned copy, or kept from vendors; then the checklist and, when the
 * setting is on, a second engineer's check release them under the Ref No.
 */
export function AnonymisationPanel({ rfqId }: { rfqId: string }) {
  const queryClient = useQueryClient()
  const key = ['anonymisation', rfqId]
  const [marking, setMarking] = useState<Source | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const view = useQuery({
    queryKey: key,
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/anonymisation', { params: { path: { id: rfqId } } })),
  })
  const update = (data: View) => queryClient.setQueryData(key, data)
  const path = (fileId: string) => ({ params: { path: { id: rfqId, fileId } } })
  const change = useMutation({
    mutationFn: async (
      step:
        | { kind: 'cleaned'; fileId: string; uploadId: string }
        | { kind: 'exclude'; fileId: string; reason: string }
        | { kind: 'reset'; fileId: string },
    ) => {
      if (step.kind === 'cleaned') {
        return unwrap(
          await api.POST('/api/v1/rfqs/{id}/anonymisation/sources/{fileId}/cleaned', { ...path(step.fileId), body: { fileId: step.uploadId } }),
        )
      }
      if (step.kind === 'exclude') {
        return unwrap(
          await api.POST('/api/v1/rfqs/{id}/anonymisation/sources/{fileId}/exclude', { ...path(step.fileId), body: { reason: step.reason } }),
        )
      }
      return unwrap(await api.DELETE('/api/v1/rfqs/{id}/anonymisation/sources/{fileId}', path(step.fileId)))
    },
    onSuccess: update,
  })

  if (view.isPending) return <p className="text-sm text-muted">Loading anonymisation…</p>
  if (view.isError) return <FormError message={errorMessage(view.error)} />
  const data = view.data

  if (marking) {
    return (
      <AreaEditor
        rfqId={rfqId}
        source={marking}
        refNo={data.refNo}
        onDone={(result) => {
          update(result)
          setMarking(null)
          setNotice(`${marking.partLabel} ${fileKindLabel(marking.kind)} anonymised. Open the copy to check it.`)
        }}
        onCancel={() => setMarking(null)}
      />
    )
  }

  return (
    <div className="flex flex-col gap-6">
      <div className="table-wrap">
        <div className="flex flex-wrap items-start justify-between gap-3 px-5 py-4">
          <div>
            <h2 className="section-title">Anonymised drawings</h2>
            <p className="mt-1 text-xs text-muted">
              Vendors see these files only, under Ref No. <span className="font-mono font-semibold text-ink">{data.refNo ?? '—'}</span>. Every file
              on the current revisions must be anonymised or kept from vendors.
            </p>
          </div>
          {data.released ? (
            <StatusChip label="Released to vendors" tone="success" />
          ) : (
            <StatusChip label="Not released" tone="warning" />
          )}
        </div>
        <Notice message={notice} />
        <table className="data-table min-w-[960px]">
          <thead>
            <tr>
              <th scope="col">Part</th>
              <th scope="col">Original</th>
              <th scope="col">State</th>
              <th scope="col">For vendors</th>
              <th scope="col">
                <span className="sr-only">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {data.sources.map((source) => {
              const state = STATES[source.state] ?? { label: source.state, tone: 'neutral' as Tone }
              return (
                <tr key={source.file.id}>
                  <td>
                    <div className="font-mono text-xs">
                      {source.partLabel} · Rev {source.revision}
                    </div>
                    <div className="text-xs text-muted">
                      {source.partName} · {fileKindLabel(source.kind)}
                    </div>
                  </td>
                  <td className="max-w-[260px]">
                    <div className="flex flex-wrap items-center gap-x-3">
                      <FileLink fileId={source.file.id} fileName={source.file.fileName} />
                      <PreviewButton file={source.file} />
                    </div>
                  </td>
                  <td>
                    <StatusChip label={state.label} tone={state.tone} />
                    {source.excludedReason && <div className="mt-1 max-w-[200px] text-xs text-muted">{source.excludedReason}</div>}
                  </td>
                  <td className="max-w-[240px]">
                    {source.anonymised ? (
                      <div className="flex flex-wrap items-center gap-x-3">
                        <FileLink fileId={source.anonymised.id} fileName={source.anonymised.fileName} />
                        <PreviewButton file={source.anonymised} />
                      </div>
                    ) : (
                      <span className="text-sm text-muted">—</span>
                    )}
                  </td>
                  <td>
                    {data.canAnonymise && (
                      <div className="flex flex-wrap justify-end gap-2">
                        {source.flattenable && (
                          <Button variant="secondary" className="h-9 min-h-9" onClick={() => setMarking(source)}>
                            {source.state === 'FLATTENED' ? 'Mark again' : 'Mark areas'}
                          </Button>
                        )}
                        <FileUpload
                          purpose="ANONYMISATION_SOURCE"
                          label="Cleaned copy"
                          accept={RFQ_FILE_ACCEPT}
                          disabled={change.isPending}
                          onUploaded={(file) => change.mutateAsync({ kind: 'cleaned', fileId: source.file.id, uploadId: file.id })}
                        />
                        {source.kind !== 'DRAWING_2D' && source.state !== 'EXCLUDED' && (
                          <ReasonAction
                            label="Not for vendors"
                            prompt="Why do vendors not need this file?"
                            confirmLabel="Keep from vendors"
                            pending={change.isPending}
                            onConfirm={(reason) => change.mutate({ kind: 'exclude', fileId: source.file.id, reason })}
                          />
                        )}
                        {source.state !== 'TO_DO' && (
                          <Button
                            variant="secondary"
                            className="h-9 min-h-9"
                            disabled={change.isPending}
                            onClick={() => change.mutate({ kind: 'reset', fileId: source.file.id })}
                          >
                            Start over
                          </Button>
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
        {change.error && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(change.error)} />
          </div>
        )}
      </div>
      <ReleaseCard rfqId={rfqId} view={data} onChange={update} />
    </div>
  )
}

function ReleaseCard({ rfqId, view, onChange }: { rfqId: string; view: View; onChange: (view: View) => void }) {
  const [checked, setChecked] = useState<string[]>([])
  const [note, setNote] = useState('')
  const release = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/anonymisation/release', { params: { path: { id: rfqId } }, body: { checklist: checked } })),
    onSuccess: (data) => {
      onChange(data)
      setChecked([])
    },
  })
  const decide = useMutation({
    mutationFn: async ({ approve, text }: { approve: boolean; text?: string }) => {
      const params = { params: { path: { id: rfqId, releaseId: view.awaitingCheck?.id ?? '' } }, body: { note: text || undefined } }
      return unwrap(
        approve
          ? await api.POST('/api/v1/rfqs/{id}/anonymisation/releases/{releaseId}/approve', params)
          : await api.POST('/api/v1/rfqs/{id}/anonymisation/releases/{releaseId}/reject', params),
      )
    },
    onSuccess: (data) => {
      onChange(data)
      setNote('')
    },
  })
  const awaiting = view.awaitingCheck

  return (
    <div className="card flex flex-col gap-4">
      <div>
        <h2 className="section-title">Release to vendors</h2>
        <p className="mt-1 text-xs text-muted">
          {view.secondCheckRequired
            ? 'A second engineer checks every release before vendors can see the drawings.'
            : 'The second check is turned off in Settings: a release goes out when you confirm the checklist.'}
        </p>
      </div>
      {awaiting ? (
        <div className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4 text-sm">
          <div>
            <span className="font-semibold">Release {awaiting.releaseNo}</span> prepared by {awaiting.preparedBy ?? '—'} on{' '}
            {formatDateTime(awaiting.preparedAt)} · {awaiting.fileCount} file{awaiting.fileCount === 1 ? '' : 's'}
          </div>
          <ul className="list-disc pl-5 text-xs text-body">
            {awaiting.checklist.map((item) => (
              <li key={item}>{item}</li>
            ))}
          </ul>
          {view.canCheck ? (
            <>
              <p className="text-xs text-muted">Open each copy above and check it against the checklist.</p>
              <label className="block text-[13px] font-semibold text-label">
                Note (optional when approving)
                <textarea className={`${inputClass} h-20 py-2`} value={note} onChange={(event) => setNote(event.target.value)} />
              </label>
              <FormError message={decide.error ? errorMessage(decide.error) : null} />
              <div className="flex flex-wrap gap-2">
                <Button variant="dark" disabled={decide.isPending} onClick={() => decide.mutate({ approve: true, text: note.trim() })}>
                  Approve and release
                </Button>
                <Button
                  variant="secondary"
                  disabled={decide.isPending || !note.trim()}
                  title={note.trim() ? undefined : 'Write what must be fixed'}
                  onClick={() => decide.mutate({ approve: false, text: note.trim() })}
                >
                  Return with note
                </Button>
              </div>
            </>
          ) : (
            <p className="text-xs text-muted">Waiting for another engineer to check it.</p>
          )}
        </div>
      ) : (
        <>
          {view.released ? (
            <p className="text-sm text-[#22602D]">
              Released to vendors. Changing any file now withdraws the release until it is checked and released again.
            </p>
          ) : (
            <MissingList title="Before releasing" items={view.missing} />
          )}
          {view.canRelease && (
            <fieldset className="flex flex-col gap-2">
              <legend className="text-[13px] font-semibold text-label">Checklist: confirm each item for every file</legend>
              {view.checklist.map((item) => (
                <label key={item.code} className="flex items-start gap-2 text-sm">
                  <input
                    type="checkbox"
                    className="mt-1"
                    checked={checked.includes(item.code)}
                    onChange={(event) =>
                      setChecked((current) => (event.target.checked ? [...current, item.code] : current.filter((code) => code !== item.code)))
                    }
                  />
                  {item.label}
                </label>
              ))}
            </fieldset>
          )}
          <FormError message={release.error ? errorMessage(release.error) : null} />
          {view.canRelease && (
            <Button
              className="self-start"
              disabled={release.isPending || checked.length < view.checklist.length}
              onClick={() => release.mutate()}
            >
              {view.secondCheckRequired ? 'Send for second check' : 'Release to vendors'}
            </Button>
          )}
        </>
      )}
      {view.releases.length > 0 && <ReleaseHistory releases={view.releases} />}
    </div>
  )
}

function ReleaseHistory({ releases }: { releases: Release[] }) {
  return (
    <div>
      <h3 className="text-[13px] font-semibold text-label">Releases</h3>
      <ol className="mt-2 flex flex-col gap-2 border-l-2 border-line pl-4 text-sm">
        {releases.map((release) => {
          const state = RELEASE_STATES[release.status] ?? { label: release.status, tone: 'neutral' as Tone }
          return (
            <li key={release.id}>
              <span className="font-semibold">Release {release.releaseNo}</span> <StatusChip label={state.label} tone={state.tone} />
              {release.outdated && (
                <span className="ml-1">
                  <StatusChip label="Out of date: parts changed" tone="orange" />
                </span>
              )}
              <div className="text-xs text-muted">
                Prepared by {release.preparedBy ?? '—'} {formatDateTime(release.preparedAt)}
                {release.checkedBy ? ` · checked by ${release.checkedBy} ${formatDateTime(release.checkedAt)}` : ''}
              </div>
              {release.checkNote && <div className="text-xs text-body">{release.checkNote}</div>}
            </li>
          )
        })}
      </ol>
    </div>
  )
}

type Mode = 'title' | 'mask'
interface Rect {
  x: number
  y: number
  width: number
  height: number
}

/**
 * Marks the title block (on every page) and areas to mask (per page) on a preview of the drawing. Areas are
 * kept as fractions of the page, so they fit the full-resolution rendering the server makes.
 */
function AreaEditor({
  rfqId,
  source,
  refNo,
  onDone,
  onCancel,
}: {
  rfqId: string
  source: Source
  refNo?: string
  onDone: (view: View) => void
  onCancel: () => void
}) {
  const fileId = source.file.id
  const [page, setPage] = useState(1)
  const [mode, setMode] = useState<Mode>(source.titleBlock ? 'mask' : 'title')
  const [titleBlock, setTitleBlock] = useState<Rect | null>(source.titleBlock ?? null)
  const [masks, setMasks] = useState<AreaInput[]>(source.masks.map((mask) => ({ ...mask })))
  const pages = useQuery({
    queryKey: ['source-pages', rfqId, fileId],
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/rfqs/{id}/anonymisation/sources/{fileId}/pages', { params: { path: { id: rfqId, fileId } } })),
  })
  const image = useQuery({
    queryKey: ['source-page-image', rfqId, fileId, page],
    queryFn: async () => {
      const result = await api.GET('/api/v1/rfqs/{id}/anonymisation/sources/{fileId}/pages/{page}/image', {
        params: { path: { id: rfqId, fileId, page } },
        parseAs: 'blob',
      })
      // A data URL: nothing to revoke when the page changes or the editor closes.
      const blob = unwrap(result) as Blob
      return await new Promise<string>((resolve, reject) => {
        const reader = new FileReader()
        reader.onload = () => resolve(reader.result as string)
        reader.onerror = () => reject(reader.error)
        reader.readAsDataURL(blob)
      })
    },
    staleTime: Infinity,
  })
  const flatten = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.POST('/api/v1/rfqs/{id}/anonymisation/sources/{fileId}/flatten', {
          params: { path: { id: rfqId, fileId } },
          body: { titleBlock: titleBlock ?? undefined, masks },
        }),
      ),
    onSuccess: onDone,
  })
  const pageCount = pages.data?.length ?? 0
  const size = pages.data?.[page - 1]

  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">
            Anonymise {source.partLabel} {fileKindLabel(source.kind)}
          </h2>
          <p className="mt-1 text-xs text-muted">
            Drag on the drawing. The title block is covered on every page with factoryHub&apos;s block and Ref No. {refNo ?? ''}; masked areas are
            painted over. The copy is a flat image of each page, so no hidden text or file properties remain.
          </p>
        </div>
        <Button variant="secondary" className="h-9 min-h-9" onClick={onCancel}>
          Back
        </Button>
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <div role="radiogroup" aria-label="What to mark" className="flex gap-2">
          {(
            [
              ['title', 'Title block'],
              ['mask', 'Mask an area'],
            ] as const
          ).map(([value, label]) => (
            <button
              key={value}
              type="button"
              role="radio"
              aria-checked={mode === value}
              className={`min-h-touch rounded-lg border px-4 text-sm font-semibold ${
                mode === value ? 'border-ink bg-ink text-white' : 'border-line-strong bg-white text-body'
              }`}
              onClick={() => setMode(value)}
            >
              {label}
            </button>
          ))}
        </div>
        {pageCount > 1 && (
          <div className="flex items-center gap-2 text-sm">
            <Button variant="secondary" className="h-9 min-h-9" disabled={page <= 1} onClick={() => setPage(page - 1)}>
              ‹
            </Button>
            Page {page} of {pageCount}
            <Button variant="secondary" className="h-9 min-h-9" disabled={page >= pageCount} onClick={() => setPage(page + 1)}>
              ›
            </Button>
          </div>
        )}
        <span className="text-xs text-muted">
          {titleBlock ? 'Title block marked' : 'No title block'} · {masks.length} masked area{masks.length === 1 ? '' : 's'}
        </span>
      </div>
      {(pages.isError || image.isError) && <FormError message={errorMessage(pages.error ?? image.error)} />}
      {image.data && size ? (
        <MarkingCanvas
          imageUrl={image.data}
          aspect={size.width / size.height}
          titleBlock={titleBlock}
          masks={masks.filter((mask) => (mask.page ?? 1) === page)}
          onDraw={(rect) => (mode === 'title' ? setTitleBlock(rect) : setMasks((current) => [...current, { ...rect, page }]))}
          onRemoveMask={(mask) => setMasks((current) => current.filter((item) => item !== mask))}
          onRemoveTitle={() => setTitleBlock(null)}
        />
      ) : (
        !(pages.isError || image.isError) && <p className="text-sm text-muted">Rendering page…</p>
      )}
      <FormError message={flatten.error ? errorMessage(flatten.error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" disabled={flatten.isPending || (!titleBlock && masks.length === 0)} onClick={() => flatten.mutate()}>
          {flatten.isPending ? 'Making the copy…' : 'Make anonymised copy'}
        </Button>
        <Button variant="secondary" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  )
}

function MarkingCanvas({
  imageUrl,
  aspect,
  titleBlock,
  masks,
  onDraw,
  onRemoveMask,
  onRemoveTitle,
}: {
  imageUrl: string
  aspect: number
  titleBlock: Rect | null
  masks: AreaInput[]
  onDraw: (rect: Rect) => void
  onRemoveMask: (mask: AreaInput) => void
  onRemoveTitle: () => void
}) {
  const box = useRef<HTMLDivElement>(null)
  const [start, setStart] = useState<{ x: number; y: number } | null>(null)
  const [current, setCurrent] = useState<{ x: number; y: number } | null>(null)

  const point = (event: PointerEvent) => {
    const bounds = box.current!.getBoundingClientRect()
    return {
      x: Math.min(Math.max((event.clientX - bounds.left) / bounds.width, 0), 1),
      y: Math.min(Math.max((event.clientY - bounds.top) / bounds.height, 0), 1),
    }
  }
  const drawing = start && current ? toRect(start, current) : null

  return (
    <div className="overflow-auto rounded-lg border border-line bg-page p-2">
      <div
        ref={box}
        className="relative mx-auto w-full max-w-[1100px] cursor-crosshair touch-none select-none"
        style={{ aspectRatio: String(aspect) }}
        onPointerDown={(event) => {
          if ((event.target as HTMLElement).dataset.remove) return
          event.currentTarget.setPointerCapture(event.pointerId)
          setStart(point(event))
          setCurrent(point(event))
        }}
        onPointerMove={(event) => start && setCurrent(point(event))}
        onPointerUp={() => {
          if (drawing && drawing.width > 0.005 && drawing.height > 0.005) onDraw(drawing)
          setStart(null)
          setCurrent(null)
        }}
      >
        <img src={imageUrl} alt="Page preview" className="pointer-events-none absolute inset-0 h-full w-full" draggable={false} />
        {titleBlock && <Box rect={titleBlock} label="Title block" className="border-ink bg-cream/70" onRemove={onRemoveTitle} />}
        {masks.map((mask, index) => (
          <Box key={index} rect={mask} label="Mask" className="border-[#8E1F1F] bg-white/80" onRemove={() => onRemoveMask(mask)} />
        ))}
        {drawing && <div className="absolute border-2 border-dashed border-ink" style={position(drawing)} />}
      </div>
    </div>
  )
}

function Box({ rect, label, className, onRemove }: { rect: Rect; label: string; className: string; onRemove: () => void }) {
  return (
    <div className={`absolute border-2 ${className}`} style={position(rect)}>
      <span className="absolute left-0 top-0 flex items-center gap-1 bg-white/90 px-1 text-[10px] font-semibold">
        {label}
        <button type="button" data-remove="1" aria-label={`Remove ${label.toLowerCase()}`} className="cursor-pointer px-0.5" onClick={onRemove}>
          ×
        </button>
      </span>
    </div>
  )
}

function toRect(a: { x: number; y: number }, b: { x: number; y: number }): Rect {
  return { x: Math.min(a.x, b.x), y: Math.min(a.y, b.y), width: Math.abs(a.x - b.x), height: Math.abs(a.y - b.y) }
}

function position(rect: Rect) {
  return { left: `${rect.x * 100}%`, top: `${rect.y * 100}%`, width: `${rect.width * 100}%`, height: `${rect.height * 100}%` }
}
