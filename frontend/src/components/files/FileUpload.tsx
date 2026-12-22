import { useRef, useState } from 'react'
import { errorMessage } from '../../lib/api/client'
import { downloadFile, uploadFile, type FilePurpose, type UploadedFile, type UploadProgress } from '../../lib/upload'
import { Button } from '../ui/Button'
import { FormError } from '../ui/Field'

const ACCEPT = '.pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png'

/**
 * Choose a file and upload it with a progress bar (ST-03.1). If the upload stops, choosing the same
 * file again carries on from where it stopped.
 */
export function FileUpload({
  purpose,
  label = 'Upload',
  onUploaded,
  disabled,
  accept = ACCEPT,
  capture,
}: {
  purpose: FilePurpose
  label?: string
  onUploaded: (file: UploadedFile) => Promise<unknown> | void
  disabled?: boolean
  /** File types the picker offers; defaults to PDF, JPEG and PNG. */
  accept?: string
  /** On phones, open the camera directly (site photos). */
  capture?: 'environment' | 'user'
}) {
  const input = useRef<HTMLInputElement>(null)
  const controller = useRef<AbortController | null>(null)
  const [progress, setProgress] = useState<UploadProgress | null>(null)
  const [error, setError] = useState<string | null>(null)
  const busy = progress !== null

  async function start(file: File) {
    setError(null)
    controller.current = new AbortController()
    setProgress({ sent: 0, total: file.size })
    try {
      const uploaded = await uploadFile(file, purpose, setProgress, controller.current.signal)
      await onUploaded(uploaded)
    } catch (failure) {
      if (!(failure instanceof DOMException && failure.name === 'AbortError')) {
        setError(errorMessage(failure, 'The upload stopped. Choose the same file again to resume.'))
      }
    } finally {
      setProgress(null)
      if (input.current) input.current.value = ''
    }
  }

  const percent = progress && progress.total > 0 ? Math.floor((progress.sent / progress.total) * 100) : 0
  return (
    <div className="flex min-w-0 flex-col gap-2">
      <input
        ref={input}
        type="file"
        accept={accept}
        capture={capture}
        className="sr-only"
        tabIndex={-1}
        onChange={(event) => {
          const file = event.target.files?.[0]
          if (file) void start(file)
        }}
      />
      {busy ? (
        <div className="flex items-center gap-3">
          <div
            className="h-2 w-40 overflow-hidden rounded-full bg-line"
            role="progressbar"
            aria-valuenow={percent}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-label="Upload progress"
          >
            <div className="h-full bg-ink transition-[width]" style={{ width: `${percent}%` }} />
          </div>
          <span className="text-xs text-muted">{percent}%</span>
          <button type="button" className="link-button" onClick={() => controller.current?.abort()}>
            Cancel
          </button>
        </div>
      ) : (
        <Button
          type="button"
          variant="secondary"
          className="h-9 min-h-9 self-start px-3"
          disabled={disabled}
          onClick={() => input.current?.click()}
        >
          {label}
        </Button>
      )}
      <FormError message={error} />
    </div>
  )
}

/** A file name that opens a short-lived download link. */
export function FileLink({ fileId, fileName }: { fileId: string; fileName: string }) {
  const [error, setError] = useState<string | null>(null)
  return (
    <span className="inline-flex min-w-0 flex-col">
      <button
        type="button"
        className="link-button truncate text-left"
        title={`Download ${fileName}`}
        onClick={() => {
          setError(null)
          downloadFile(fileId).catch((failure) => setError(errorMessage(failure)))
        }}
      >
        {fileName}
      </button>
      {error && <span className="text-xs text-[#8E1F1F]">{error}</span>}
    </span>
  )
}
