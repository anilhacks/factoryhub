import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { formatDateTime, taxIdStatus } from '../../lib/statuses'

interface TaxCheckData {
  gstinStatus?: string | null
  gstinLegalName?: string | null
  panStatus?: string | null
  panLegalName?: string | null
  nameMatchScore?: number | null
  checkedAt?: string | null
}

/** GSTIN and PAN lookup with the legal-name match (FR-CO-03, FR-VO-03). Below 80 needs a closer look. */
export function TaxCheckCard({
  check,
  legalName,
  gstin,
  pan,
  onRun,
  running,
  error,
}: {
  check: TaxCheckData
  legalName?: string | null
  gstin?: string | null
  pan?: string | null
  onRun?: () => void
  running?: boolean
  error?: string | null
}) {
  const gst = taxIdStatus(check.gstinStatus)
  const panResult = taxIdStatus(check.panStatus)
  const score = check.nameMatchScore
  return (
    <div className="card flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="section-title">GSTIN and PAN check</h2>
        {onRun && (
          <Button variant="secondary" className="h-9 min-h-9" disabled={running} onClick={onRun}>
            {check.checkedAt ? 'Check again' : 'Run check'}
          </Button>
        )}
      </div>
      <dl className="grid gap-x-6 gap-y-2 text-sm md:grid-cols-[auto_1fr]">
        <dt className="text-muted">Legal name given</dt>
        <dd className="font-semibold">{legalName || '—'}</dd>
        <dt className="text-muted">GSTIN {gstin}</dt>
        <dd className="flex flex-wrap items-center gap-2">
          <StatusChip label={gst.label} tone={gst.tone} />
          {check.gstinLegalName && <span>{check.gstinLegalName}</span>}
        </dd>
        <dt className="text-muted">PAN {pan}</dt>
        <dd className="flex flex-wrap items-center gap-2">
          <StatusChip label={panResult.label} tone={panResult.tone} />
          {check.panLegalName && <span>{check.panLegalName}</span>}
        </dd>
        <dt className="text-muted">Name match</dt>
        <dd>
          {score == null ? (
            '—'
          ) : (
            <StatusChip label={`${score} / 100`} tone={score >= 80 ? 'success' : score >= 60 ? 'warning' : 'danger'} />
          )}
        </dd>
      </dl>
      <p className="text-xs text-muted">Checked {formatDateTime(check.checkedAt)}</p>
      <FormError message={error} />
    </div>
  )
}

interface HistoryRow {
  toStatusName: string
  reason?: string | null
  changedAt: string
}

export function HistoryCard({ entries }: { entries: readonly HistoryRow[] }) {
  return (
    <div className="card">
      <h2 className="section-title">History</h2>
      {entries.length === 0 ? (
        <p className="mt-2 text-sm text-muted">No changes yet.</p>
      ) : (
        <ol className="mt-3 flex flex-col gap-3 border-l-2 border-line pl-4">
          {entries.map((entry, index) => (
            <li key={`${entry.changedAt}-${index}`} className="text-sm">
              <div className="font-semibold">{entry.toStatusName}</div>
              <div className="text-xs text-muted">{formatDateTime(entry.changedAt)}</div>
              {entry.reason && <div className="mt-1 whitespace-pre-line text-body">{entry.reason}</div>}
            </li>
          ))}
        </ol>
      )}
    </div>
  )
}

/** A decision that needs a written reason: the reason box opens in place, then confirms. */
export function ReasonAction({
  label,
  prompt,
  confirmLabel,
  required = true,
  variant = 'secondary',
  disabled,
  pending,
  error,
  onConfirm,
}: {
  label: string
  prompt: string
  confirmLabel: string
  required?: boolean
  variant?: 'primary' | 'secondary' | 'dark'
  disabled?: boolean
  pending?: boolean
  error?: string | null
  onConfirm: (reason: string) => void
}) {
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  if (!open) {
    return (
      <Button variant={variant} className="h-9 min-h-9" disabled={disabled} onClick={() => setOpen(true)}>
        {label}
      </Button>
    )
  }
  return (
    <div className="flex w-full flex-col gap-2 rounded-lg border border-line bg-page p-3">
      <label className="block text-[13px] font-semibold text-label">
        {prompt}
        <textarea className={`${inputClass} h-24 py-2`} value={reason} onChange={(event) => setReason(event.target.value)} />
      </label>
      <FormError message={error} />
      <div className="flex gap-2">
        <Button
          variant="dark"
          className="h-9 min-h-9"
          disabled={pending || (required && reason.trim().length === 0)}
          onClick={() => onConfirm(reason.trim())}
        >
          {confirmLabel}
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={() => setOpen(false)}>
          Cancel
        </Button>
      </div>
    </div>
  )
}
