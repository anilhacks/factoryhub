import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { MarkingCanvas, type Rect } from '../../components/files/MarkingCanvas'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { RFQ_FILE_ACCEPT, type RfqDetail } from '../../lib/rfqs'
import { formatDateTime } from '../../lib/statuses'
import { blobToDataUrl, type FilePurpose, type UploadedFile } from '../../lib/upload'

type Queries = Schemas['RfqQueries']
type Query = Schemas['RfqQueryView']
type Message = Schemas['RfqQueryMessageView']
type MessageInput = Schemas['QueryMessageInput']

const PAGED = ['application/pdf', 'image/jpeg', 'image/png']

/**
 * Query threads between factoryHub and the customer on an RFQ or one of its parts (ST-16.2), with areas marked on
 * the drawings. Vendors never take part (D-46). Used on the customer's RFQ page and the back office lead page.
 */
export function RfqQueriesSection({
  rfq,
  side,
  purpose,
  onStatusChange,
}: {
  rfq: RfqDetail
  side: 'STAFF' | 'CUSTOMER'
  purpose: FilePurpose
  onStatusChange: () => void
}) {
  const queryClient = useQueryClient()
  const [raising, setRaising] = useState(false)
  const queries = useQuery({
    queryKey: ['rfq-queries', rfq.id],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/queries', { params: { path: { id: rfq.id } } })),
  })
  const update = (data: Queries) => {
    queryClient.setQueryData(['rfq-queries', rfq.id], data)
    onStatusChange()
  }

  if (queries.isPending) return null
  if (queries.isError) return <FormError message={errorMessage(queries.error)} />
  const view = queries.data
  if (view.queries.length === 0 && !view.mayRaise) return null

  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="section-title">Queries</h2>
          <p className="mt-1 text-xs text-muted">
            {side === 'STAFF'
              ? 'Questions to and from the client about this RFQ. The RFQ shows Queries open while any thread is open.'
              : "Questions between you and factoryHub's engineers about this RFQ. Mark areas on a drawing to point at what you mean."}
          </p>
          <p className="mt-1 text-xs text-muted">
            {view.open} open · {view.closed} closed
            {view.averageResponseHours != null ? ` · average first answer ${hours(view.averageResponseHours)}` : ''}
            {view.overdue > 0 ? ` · ${view.overdue} waiting more than ${hours(view.overdueAfterHours)}` : ''}
          </p>
        </div>
        {view.mayRaise && !raising && <Button onClick={() => setRaising(true)}>New query</Button>}
      </div>
      {raising && (
        <NewQueryForm
          rfq={rfq}
          purpose={purpose}
          onDone={(data) => {
            update(data)
            setRaising(false)
          }}
          onCancel={() => setRaising(false)}
        />
      )}
      {view.queries.map((query) => (
        <QueryThread key={query.id} rfq={rfq} query={query} side={side} purpose={purpose} onChange={update} />
      ))}
    </div>
  )
}

function hours(value: number): string {
  return value < 48 ? `${Math.round(value * 10) / 10} h` : `${Math.round(value / 24)} days`
}

function QueryThread({
  rfq,
  query,
  side,
  purpose,
  onChange,
}: {
  rfq: RfqDetail
  query: Query
  side: 'STAFF' | 'CUSTOMER'
  purpose: FilePurpose
  onChange: (data: Queries) => void
}) {
  const [replying, setReplying] = useState(false)
  const path = { params: { path: { id: rfq.id, queryId: query.id } } }
  const close = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/rfqs/{id}/queries/{queryId}/close', path)),
    onSuccess: onChange,
  })
  const reopen = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/rfqs/{id}/queries/{queryId}/reopen', path)),
    onSuccess: onChange,
  })
  const reply = useMutation({
    mutationFn: async (body: MessageInput) =>
      unwrap(await api.POST('/api/v1/rfqs/{id}/queries/{queryId}/messages', { ...path, body })),
    onSuccess: (data) => {
      onChange(data)
      setReplying(false)
    },
  })
  const open = query.status === 'OPEN'
  const waitingOnMe = open && query.awaiting === side

  return (
    <div className={`rounded-lg border p-4 ${query.overdue ? 'border-[#C9862B]' : 'border-line'}`}>
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <p className="text-sm font-semibold">
            {query.partLabel ? `${query.partLabel} · ` : ''}
            {query.subject}
          </p>
          <p className="text-xs text-muted">
            Raised by {query.raisedByName ?? (query.raisedSide === 'STAFF' ? 'factoryHub' : 'the client')} on {formatDateTime(query.raisedAt)}
            {query.closedAt ? ` · closed ${formatDateTime(query.closedAt)}${query.closedByName ? ` by ${query.closedByName}` : ''}` : ''}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {open ? (
            <StatusChip
              label={query.overdue ? 'Overdue' : waitingOnMe ? 'Waiting for your answer' : 'Waiting for the other side'}
              tone={query.overdue ? 'danger' : waitingOnMe ? 'warning' : 'info'}
            />
          ) : (
            <StatusChip label="Closed" tone="neutral" />
          )}
        </div>
      </div>
      <ol className="mt-3 flex flex-col gap-3">
        {query.messages.map((message) => (
          <MessageItem key={message.id} rfqId={rfq.id} message={message} mine={message.side === side} />
        ))}
      </ol>
      {replying ? (
        <MessageForm
          rfq={rfq}
          purpose={purpose}
          submitLabel="Send reply"
          pending={reply.isPending}
          error={reply.error ? errorMessage(reply.error) : null}
          onSubmit={(body) => reply.mutate(body)}
          onCancel={() => setReplying(false)}
        />
      ) : (
        <div className="mt-3 flex flex-wrap gap-2">
          {query.mayReply && (
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => setReplying(true)}>
              Reply
            </Button>
          )}
          {query.mayClose && (
            <Button variant="secondary" className="h-9 min-h-9" disabled={close.isPending} onClick={() => close.mutate()}>
              Close query
            </Button>
          )}
          {query.mayReopen && (
            <Button variant="secondary" className="h-9 min-h-9" disabled={reopen.isPending} onClick={() => reopen.mutate()}>
              Reopen
            </Button>
          )}
        </div>
      )}
      <FormError message={close.error ? errorMessage(close.error) : reopen.error ? errorMessage(reopen.error) : null} />
    </div>
  )
}

function MessageItem({ rfqId, message, mine }: { rfqId: string; message: Message; mine: boolean }) {
  const [showMarkup, setShowMarkup] = useState(false)
  return (
    <li className={`rounded-lg p-3 ${mine ? 'bg-cream/60' : 'bg-page'}`}>
      <p className="text-xs text-muted">
        {message.authorName ? `${message.authorName} · ` : ''}
        {message.side === 'STAFF' ? 'factoryHub' : 'Client'} ·{' '}
        {formatDateTime(message.sentAt)}
      </p>
      <p className="mt-1 whitespace-pre-wrap text-sm">{message.body}</p>
      <div className="mt-2 flex flex-wrap items-center gap-3 text-xs">
        {message.attachment && <FileLink fileId={message.attachment.id} fileName={message.attachment.fileName} />}
        {message.markup && (
          <button type="button" className="cursor-pointer font-semibold underline" onClick={() => setShowMarkup(!showMarkup)}>
            {showMarkup ? 'Hide' : 'Show'} {message.markup.areas.length} marked area{message.markup.areas.length === 1 ? '' : 's'} on{' '}
            {message.markup.fileName}, page {message.markup.page}
          </button>
        )}
      </div>
      {showMarkup && message.markup && (
        <div className="mt-2">
          <PageView
            rfqId={rfqId}
            fileId={message.markup.fileId}
            page={message.markup.page}
            areas={message.markup.areas}
          />
        </div>
      )}
    </li>
  )
}

function NewQueryForm({
  rfq,
  purpose,
  onDone,
  onCancel,
}: {
  rfq: RfqDetail
  purpose: FilePurpose
  onDone: (data: Queries) => void
  onCancel: () => void
}) {
  const [subject, setSubject] = useState('')
  const [partId, setPartId] = useState('')
  const raise = useMutation({
    mutationFn: async (message: MessageInput) =>
      unwrap(
        await api.POST('/api/v1/rfqs/{id}/queries', {
          params: { path: { id: rfq.id } },
          body: { subject: subject.trim(), partId: partId || undefined, message },
        }),
      ),
    onSuccess: onDone,
  })
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4">
      <div className="grid gap-3 md:grid-cols-[2fr_1fr]">
        <label className="block text-[13px] font-semibold text-label">
          Subject
          <input className={inputClass} value={subject} maxLength={200} onChange={(event) => setSubject(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          About
          <select className={inputClass} value={partId} onChange={(event) => setPartId(event.target.value)}>
            <option value="">The whole RFQ</option>
            {rfq.parts
              .filter((part) => !part.removed)
              .map((part) => (
                <option key={part.id} value={part.id}>
                  {part.label} {part.current.name}
                </option>
              ))}
          </select>
        </label>
      </div>
      <MessageForm
        rfq={rfq}
        purpose={purpose}
        submitLabel="Send query"
        disabled={!subject.trim()}
        pending={raise.isPending}
        error={raise.error ? errorMessage(raise.error) : null}
        onSubmit={(message) => raise.mutate(message)}
        onCancel={onCancel}
      />
    </div>
  )
}

/** A message with an optional attachment and optional rectangles marked on one page of a drawing of the RFQ. */
function MessageForm({
  rfq,
  purpose,
  submitLabel,
  disabled,
  pending,
  error,
  onSubmit,
  onCancel,
}: {
  rfq: RfqDetail
  purpose: FilePurpose
  submitLabel: string
  disabled?: boolean
  pending: boolean
  error: string | null
  onSubmit: (message: MessageInput) => void
  onCancel: () => void
}) {
  const [body, setBody] = useState('')
  const [attachment, setAttachment] = useState<UploadedFile | null>(null)
  const [marking, setMarking] = useState(false)
  const [markFile, setMarkFile] = useState('')
  const [page, setPage] = useState(1)
  const [areas, setAreas] = useState<Rect[]>([])
  const drawings = rfq.parts
    .filter((part) => !part.removed)
    .flatMap((part) =>
      part.current.files
        .filter((file) => PAGED.includes(file.file.contentType))
        .map((file) => ({ id: file.file.id, label: `${part.label} · ${file.file.fileName}` })),
    )
  const markup = marking && markFile && areas.length > 0 ? { fileId: markFile, page, areas } : undefined

  return (
    <div className="mt-3 flex flex-col gap-3">
      <label className="block text-[13px] font-semibold text-label">
        Message
        <textarea className={`${inputClass} h-24 py-2`} value={body} maxLength={4000} onChange={(event) => setBody(event.target.value)} />
      </label>
      <div className="flex flex-wrap items-center gap-3 text-sm">
        {attachment ? (
          <span className="flex items-center gap-2">
            Attached: {attachment.fileName}
            <button type="button" className="cursor-pointer text-xs underline" onClick={() => setAttachment(null)}>
              Remove
            </button>
          </span>
        ) : (
          <FileUpload purpose={purpose} label="Attach a file" accept={RFQ_FILE_ACCEPT} onUploaded={(file) => setAttachment(file)} />
        )}
        {drawings.length > 0 && !marking && (
          <Button
            variant="secondary"
            className="h-9 min-h-9"
            onClick={() => {
              setMarking(true)
              setMarkFile(drawings[0].id)
            }}
          >
            Mark areas on a drawing
          </Button>
        )}
      </div>
      {marking && (
        <div className="flex flex-col gap-2">
          <div className="flex flex-wrap items-center gap-3">
            <select
              className={`${inputClass} w-auto`}
              value={markFile}
              onChange={(event) => {
                setMarkFile(event.target.value)
                setPage(1)
                setAreas([])
              }}
            >
              {drawings.map((drawing) => (
                <option key={drawing.id} value={drawing.id}>
                  {drawing.label}
                </option>
              ))}
            </select>
            <span className="text-xs text-muted">
              Drag on the page to mark an area · {areas.length} marked
            </span>
            <button
              type="button"
              className="cursor-pointer text-xs underline"
              onClick={() => {
                setMarking(false)
                setAreas([])
              }}
            >
              No mark-up
            </button>
          </div>
          {markFile && (
            <PageView
              rfqId={rfq.id}
              fileId={markFile}
              page={page}
              onPage={(next) => {
                setPage(next)
                setAreas([])
              }}
              areas={areas}
              onDraw={(rect) => setAreas((current) => [...current, rect])}
              onRemove={(rect) => setAreas((current) => current.filter((item) => item !== rect))}
            />
          )}
        </div>
      )}
      <FormError message={error} />
      <div className="flex gap-2">
        <Button
          variant="dark"
          className="h-9 min-h-9"
          disabled={disabled || pending || !body.trim()}
          onClick={() => onSubmit({ body: body.trim(), attachmentFileId: attachment?.id, markup })}
        >
          {submitLabel}
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  )
}

/** One page of a drawing on the RFQ with rectangles on it; editable when onDraw is given. */
function PageView({
  rfqId,
  fileId,
  page,
  onPage,
  areas,
  onDraw,
  onRemove,
}: {
  rfqId: string
  fileId: string
  page: number
  onPage?: (page: number) => void
  areas: Rect[]
  onDraw?: (rect: Rect) => void
  onRemove?: (rect: Rect) => void
}) {
  const pages = useQuery({
    queryKey: ['rfq-file-pages', rfqId, fileId],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/{id}/files/{fileId}/pages', { params: { path: { id: rfqId, fileId } } })),
    staleTime: Infinity,
  })
  const image = useQuery({
    queryKey: ['rfq-file-page-image', rfqId, fileId, page],
    queryFn: async () =>
      blobToDataUrl(
        unwrap(
          await api.GET('/api/v1/rfqs/{id}/files/{fileId}/pages/{page}/image', {
            params: { path: { id: rfqId, fileId, page } },
            parseAs: 'blob',
          }),
        ) as Blob,
      ),
    staleTime: Infinity,
  })
  const count = pages.data?.length ?? 0
  const size = pages.data?.[page - 1]
  if (pages.isError || image.isError) return <FormError message={errorMessage(pages.error ?? image.error)} />
  return (
    <div className="flex flex-col gap-2">
      {onPage && count > 1 && (
        <div className="flex items-center gap-2 text-sm">
          <Button variant="secondary" className="h-9 min-h-9" disabled={page <= 1} onClick={() => onPage(page - 1)}>
            ‹
          </Button>
          Page {page} of {count}
          <Button variant="secondary" className="h-9 min-h-9" disabled={page >= count} onClick={() => onPage(page + 1)}>
            ›
          </Button>
        </div>
      )}
      {image.data && size ? (
        <MarkingCanvas
          imageUrl={image.data}
          aspect={size.width / size.height}
          areas={areas.map((rect, index) => ({
            rect,
            label: String(index + 1),
            className: 'border-[#C9862B] bg-[#C9862B]/10',
            onRemove: onRemove ? () => onRemove(rect) : undefined,
          }))}
          onDraw={onDraw}
        />
      ) : (
        <p className="text-sm text-muted">Rendering page…</p>
      )}
    </div>
  )
}
