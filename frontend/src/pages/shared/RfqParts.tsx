import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { PreviewButton } from '../../components/files/FilePreview'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import {
  FILE_KINDS,
  fileKindLabel,
  partInput,
  RFQ_FILE_ACCEPT,
  type PartRevision,
  type RfqDetail,
  type RfqPartInput,
} from '../../lib/rfqs'
import { formatDateTime, formatSize } from '../../lib/statuses'
import { usePartSelectionFields } from '../../lib/partSelections'
import { PartSelectionFields } from './PartSelectionFields'

type FileInfo = Schemas['FileInfo']
type Purpose = 'RFQ_FILE' | 'ENQUIRY_FILE'

const EMPTY: RfqPartInput = { name: '', files: [] }

/**
 * The parts of an RFQ (ST-14.2, ST-14.4): edited in place before engineering, changed only by a new
 * revision with a change note once engineering has it. Each revision keeps its own files.
 */
export function RfqPartsSection({
  rfq,
  purpose,
  onChange,
}: {
  rfq: RfqDetail
  purpose: Purpose
  onChange: (detail: RfqDetail) => void
}) {
  const [editing, setEditing] = useState<string | null>(null)
  const id = rfq.id
  const save = useMutation({
    mutationFn: async ({ partId, input, changeNote }: { partId?: string; input: RfqPartInput; changeNote?: string }) => {
      if (!partId) return unwrap(await api.POST('/api/v1/rfqs/{id}/parts', { params: { path: { id } }, body: input }))
      if (changeNote !== undefined) {
        return unwrap(
          await api.POST('/api/v1/rfqs/{id}/parts/{partId}/revisions', {
            params: { path: { id, partId } },
            body: { changeNote, part: input },
          }),
        )
      }
      return unwrap(await api.PUT('/api/v1/rfqs/{id}/parts/{partId}', { params: { path: { id, partId } }, body: input }))
    },
    onSuccess: (data) => {
      onChange(data)
      setEditing(null)
    },
  })
  const remove = useMutation({
    mutationFn: async (partId: string) =>
      unwrap(await api.DELETE('/api/v1/rfqs/{id}/parts/{partId}', { params: { path: { id, partId } } })),
    onSuccess: onChange,
  })
  const parts = rfq.parts.filter((part) => !part.removed)
  const canChange = rfq.editable || rfq.revisable

  return (
    <div className="card flex flex-col gap-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="section-title">Parts</h2>
          <p className="mt-1 text-xs text-muted">
            {rfq.revisable
              ? 'Engineering has these parts: a change makes a new revision, with a note on what changed.'
              : 'Each part needs its quantity, material, process and a 2D drawing. Add a 3D model, BOM or tolerance spec where you have one.'}
          </p>
        </div>
        {canChange && editing === null && (
          <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing('new')}>
            Add part
          </Button>
        )}
      </div>
      {editing === 'new' && (
        <PartForm
          initial={EMPTY}
          purpose={purpose}
          pending={save.isPending}
          error={save.error ? errorMessage(save.error) : null}
          onSave={(input) => save.mutate({ input })}
          onCancel={() => setEditing(null)}
        />
      )}
      {parts.length === 0 && editing !== 'new' && <p className="text-sm text-muted">No parts yet.</p>}
      {parts.map((part) =>
        editing === part.id ? (
          <PartForm
            key={part.id}
            title={`${part.label} · ${rfq.revisable ? `revision ${part.current.revision + 1}` : 'edit'}`}
            initial={partInput(part.current)}
            knownFiles={part.current.files.map((file) => file.file)}
            purpose={purpose}
            revise={rfq.revisable}
            pending={save.isPending}
            error={save.error ? errorMessage(save.error) : null}
            onSave={(input, changeNote) => save.mutate({ partId: part.id, input, changeNote })}
            onCancel={() => setEditing(null)}
          />
        ) : (
          <div key={part.id} className="rounded-lg border border-line p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-mono text-xs text-muted">{part.label}</span>
                  <span className="font-semibold">{part.current.name}</span>
                  {part.current.revision > 1 && <StatusChip label={`Rev ${part.current.revision}`} tone="teal" />}
                </div>
                <RevisionFacts revision={part.current} />
              </div>
              {canChange && editing === null && (
                <div className="flex gap-2">
                  <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(part.id)}>
                    {rfq.revisable ? 'Revise' : 'Edit'}
                  </Button>
                  <Button
                    variant="secondary"
                    className="h-9 min-h-9"
                    disabled={remove.isPending}
                    onClick={() => {
                      if (window.confirm(`Remove ${part.label} ${part.current.name}?`)) remove.mutate(part.id)
                    }}
                  >
                    Remove
                  </Button>
                </div>
              )}
            </div>
            <FileTable files={part.current.files.map((file) => ({ kind: file.kind, file: file.file }))} />
            {part.revisions.length > 1 && (
              <details className="mt-3 text-sm">
                <summary className="cursor-pointer text-muted">Revision history ({part.revisions.length})</summary>
                <ol className="mt-2 flex flex-col gap-2 border-l-2 border-line pl-4">
                  {part.revisions.map((revision) => (
                    <li key={revision.id}>
                      <span className="font-semibold">Rev {revision.revision}</span>
                      <span className="text-xs text-muted">
                        {' '}
                        · {formatDateTime(revision.createdAt)}
                        {revision.createdByName ? ` · ${revision.createdByName}` : ''}
                      </span>
                      {revision.changeNote && <div className="text-body">{revision.changeNote}</div>}
                      <div className="text-xs text-muted">
                        Qty {revision.quantity ?? '—'} · {revision.material || '—'} ·{' '}
                        {revision.files.map((file) => file.file.fileName).join(', ')}
                      </div>
                    </li>
                  ))}
                </ol>
              </details>
            )}
          </div>
        ),
      )}
      <FormError message={remove.error ? errorMessage(remove.error) : null} />
    </div>
  )
}

function RevisionFacts({ revision }: { revision: PartRevision }) {
  const facts = [
    revision.customerPartNumber && `Your part no. ${revision.customerPartNumber}`,
    `Qty ${revision.quantity ?? '—'}`,
    revision.material ? `Material ${revision.material}` : 'Material —',
    ...revision.selections
      .filter((selection) => selection.summary !== revision.material)
      .map((selection) => `${selection.label} ${selection.summary}${selection.complete ? '' : ' (incomplete)'}`),
    revision.tolerance && `Tolerance ${revision.tolerance}`,
  ].filter(Boolean)
  return (
    <div className="mt-1 text-sm text-body">
      {facts.join(' · ')}
      {revision.notes && <div className="mt-1 whitespace-pre-line text-xs text-muted">{revision.notes}</div>}
    </div>
  )
}

function FileTable({ files }: { files: { kind: string; file: FileInfo }[] }) {
  if (files.length === 0) return <p className="mt-3 text-sm text-muted">No files.</p>
  return (
    <ul className="mt-3 flex flex-col gap-2">
      {files.map((entry) => (
        <li key={entry.file.id} className="flex flex-wrap items-center gap-3 text-sm">
          <span className="w-28 shrink-0 text-xs font-semibold text-label">{fileKindLabel(entry.kind)}</span>
          <span className="min-w-0 max-w-[320px]">
            <FileLink fileId={entry.file.id} fileName={entry.file.fileName} />
          </span>
          <span className="text-xs text-muted">{formatSize(entry.file.sizeBytes)}</span>
          <PreviewButton file={entry.file} />
        </li>
      ))}
    </ul>
  )
}

function PartForm({
  title,
  initial,
  knownFiles = [],
  purpose,
  revise = false,
  pending,
  error,
  onSave,
  onCancel,
}: {
  title?: string
  initial: RfqPartInput
  knownFiles?: FileInfo[]
  purpose: Purpose
  revise?: boolean
  pending: boolean
  error: string | null
  onSave: (input: RfqPartInput, changeNote?: string) => void
  onCancel: () => void
}) {
  const [part, setPart] = useState(initial)
  const [quantity, setQuantity] = useState(initial.quantity ? String(initial.quantity) : '')
  const [changeNote, setChangeNote] = useState('')
  const [kind, setKind] = useState<string>(initial.files.some((file) => file.kind === 'DRAWING_2D') ? 'MODEL_3D' : 'DRAWING_2D')
  const [known, setKnown] = useState<Record<string, FileInfo>>(() =>
    Object.fromEntries(knownFiles.map((file) => [file.id, file])),
  )
  const selectionFields = usePartSelectionFields()
  const fields = selectionFields.data ?? []
  // When a configured field fills the material, the free-text box gives way to it (D-67).
  const materialFromSelection = fields.some((field) => field.materialText)
  const set = (key: keyof RfqPartInput, value: string) => setPart((current) => ({ ...current, [key]: value || undefined }))
  const quantityValue = quantity.trim() === '' ? undefined : Number(quantity)
  const quantityValid = quantityValue === undefined || (Number.isInteger(quantityValue) && quantityValue > 0)
  const ready = part.name.trim().length > 0 && quantityValid && (!revise || changeNote.trim().length > 0)

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-ink/30 bg-page p-4">
      {title && <h3 className="text-sm font-semibold">{title}</h3>}
      <div className="grid gap-3 md:grid-cols-3">
        <TextInput label="Part name" value={part.name} onChange={(value) => setPart({ ...part, name: value })} />
        <TextInput label="Your part number" value={part.customerPartNumber ?? ''} onChange={(value) => set('customerPartNumber', value)} />
        <label className="block text-[13px] font-semibold text-label">
          Quantity
          <input
            className={`${inputClass} ${quantityValid ? '' : 'border-[#8E1F1F]'}`}
            inputMode="numeric"
            value={quantity}
            onChange={(event) => setQuantity(event.target.value)}
          />
        </label>
        {!materialFromSelection && !selectionFields.isPending && (
          <TextInput label="Material" value={part.material ?? ''} onChange={(value) => set('material', value)} />
        )}
        <TextInput label="Tolerance" value={part.tolerance ?? ''} onChange={(value) => set('tolerance', value)} />
      </div>
      {fields.length > 0 && (
        <PartSelectionFields
          fields={fields}
          value={part.selections ?? []}
          onChange={(selections) => setPart((current) => ({ ...current, selections }))}
        />
      )}
      <FormError message={selectionFields.error ? errorMessage(selectionFields.error) : null} />
      <label className="block text-[13px] font-semibold text-label">
        Notes
        <textarea className={`${inputClass} h-20 py-2`} value={part.notes ?? ''} onChange={(event) => set('notes', event.target.value)} />
      </label>
      <div>
        <p className="text-[13px] font-semibold text-label">Files</p>
        <ul className="mt-2 flex flex-col gap-2">
          {part.files.map((file, index) => (
            <li key={file.fileId} className="flex flex-wrap items-center gap-3 text-sm">
              <span className="w-28 shrink-0 text-xs font-semibold text-label">{fileKindLabel(file.kind)}</span>
              <span className="min-w-0 max-w-[320px] truncate">{known[file.fileId]?.fileName ?? 'File'}</span>
              <button
                type="button"
                className="link-button text-xs"
                onClick={() => setPart({ ...part, files: part.files.filter((_, at) => at !== index) })}
              >
                Remove
              </button>
            </li>
          ))}
          {part.files.length === 0 && <li className="text-sm text-muted">No files yet.</li>}
        </ul>
        <div className="mt-3 flex flex-wrap items-end gap-3">
          <label className="text-[13px] font-semibold text-label">
            Kind
            <select className={`${inputClass} w-44`} value={kind} onChange={(event) => setKind(event.target.value)}>
              {FILE_KINDS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <FileUpload
            purpose={purpose}
            label="Add file"
            accept={RFQ_FILE_ACCEPT}
            onUploaded={(file) => {
              setKnown((current) => ({ ...current, [file.id]: file }))
              setPart((current) => ({ ...current, files: [...current.files, { kind, fileId: file.id }] }))
            }}
          />
        </div>
        <p className="mt-1 text-xs text-muted">PDF, JPG, PNG, DXF, DWG, STEP, CSV or XLSX, up to 100 MB each.</p>
      </div>
      {revise && (
        <label className="block text-[13px] font-semibold text-label">
          What changed in this revision?
          <textarea className={`${inputClass} h-20 py-2`} value={changeNote} onChange={(event) => setChangeNote(event.target.value)} />
        </label>
      )}
      <FormError message={error} />
      <div className="flex gap-2">
        <Button
          variant="dark"
          className="h-9 min-h-9"
          disabled={pending || !ready}
          onClick={() =>
            onSave(
              {
                ...part,
                name: part.name.trim(),
                quantity: quantityValue,
                material: materialFromSelection ? undefined : part.material,
              },
              revise ? changeNote.trim() : undefined,
            )
          }
        >
          {revise ? 'Save new revision' : 'Save part'}
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  )
}

function TextInput({ label, value, onChange }: { label: string; value: string; onChange: (value: string) => void }) {
  return (
    <label className="block text-[13px] font-semibold text-label">
      {label}
      <input className={inputClass} value={value} onChange={(event) => onChange(event.target.value)} />
    </label>
  )
}
