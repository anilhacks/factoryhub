import { StatusChip } from '../../components/ui/StatusChip'
import type { Schemas } from '../../lib/api/client'
import { formatDate, formatDateTime } from '../../lib/statuses'

type Stage = Schemas['StageView']
type Update = Schemas['UpdateView']

/** Planned against actual date of each production stage (ST-21.1, ST-21.3). */
export function StageList({ stages }: { stages: Stage[] }) {
  return (
    <ol className="flex flex-col divide-y divide-line rounded-lg border border-line">
      {stages.map((stage, index) => (
        <li key={stage.code} className={`flex flex-wrap items-center justify-between gap-2 px-4 py-3 text-sm ${stage.current ? 'bg-page' : ''}`}>
          <div className="flex items-center gap-3">
            <span
              className={`flex size-7 shrink-0 items-center justify-center rounded-full text-xs font-semibold ${
                stage.done ? 'bg-ink text-white' : 'border border-line-strong text-muted'
              }`}
              aria-hidden
            >
              {stage.done ? '✓' : index + 1}
            </span>
            <div>
              <div className="font-semibold">{stage.name}</div>
              <div className="text-xs text-muted">
                planned {formatDate(stage.plannedDate)}
                {stage.actualAt ? ` · reached ${formatDateTime(stage.actualAt)}` : ''}
              </div>
            </div>
          </div>
          {stage.current && <StatusChip label="Current" tone="teal" />}
          {!stage.done && stage.late && <StatusChip label="Late" tone="danger" />}
        </li>
      ))}
    </ol>
  )
}

/** What was reported, newest first. Photos only where the caller passes a way to open them (never the client). */
export function UpdateLog({ updates, onOpenPhoto }: { updates: Update[]; onOpenPhoto?: (fileId: string) => void }) {
  if (updates.length === 0) return <p className="text-sm text-muted">No updates yet.</p>
  return (
    <ul className="flex flex-col gap-2 text-sm">
      {updates.map((update) => (
        <li key={update.id} className="border-l-2 border-line pl-3">
          <div>
            <span className="font-semibold">{update.kind === 'CORRECTION' ? `Stage corrected to “${update.stageName}”` : update.stageName}</span>{' '}
            <span className="text-xs text-muted">
              {formatDateTime(update.at)}
              {update.byName ? ` · ${update.byName}` : ''}
            </span>
          </div>
          {update.note && <div className="text-xs">{update.note}</div>}
          {update.photoFileId && (
            <div className="text-xs">
              Photo:{' '}
              {onOpenPhoto ? (
                <button type="button" className="link-button" onClick={() => onOpenPhoto(update.photoFileId as string)}>
                  {update.photoName ?? 'open'}
                </button>
              ) : (
                (update.photoName ?? 'attached')
              )}
            </div>
          )}
        </li>
      ))}
    </ul>
  )
}
