import { lazy, Suspense, useEffect, useState } from 'react'
import { errorMessage, type Schemas } from '../../lib/api/client'
import { downloadFile, fileLink, previewKind } from '../../lib/upload'
import { Button } from '../ui/Button'
import { FormError } from '../ui/Field'

const DxfView = lazy(() => import('./DxfView'))
const StepView = lazy(() => import('./StepView'))

type FileInfo = Schemas['FileInfo']

/** A button that opens the file in a viewer over the page; DWG and spreadsheets only download. */
export function PreviewButton({ file, label = 'View' }: { file: FileInfo; label?: string }) {
  const [open, setOpen] = useState(false)
  if (!previewKind(file.contentType)) return null
  return (
    <>
      <button type="button" className="link-button" onClick={() => setOpen(true)}>
        {label}
      </button>
      {open && <PreviewDialog file={file} onClose={() => setOpen(false)} />}
    </>
  )
}

function PreviewDialog({ file, onClose }: { file: FileInfo; onClose: () => void }) {
  const kind = previewKind(file.contentType)
  const [url, setUrl] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let live = true
    fileLink(file.id, true)
      .then((link) => live && setUrl(link))
      .catch((failure) => live && setError(errorMessage(failure)))
    const close = (event: KeyboardEvent) => event.key === 'Escape' && onClose()
    window.addEventListener('keydown', close)
    return () => {
      live = false
      window.removeEventListener('keydown', close)
    }
  }, [file.id, onClose])

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Preview of ${file.fileName}`}
      className="fixed inset-0 z-50 flex flex-col bg-black/60 p-3 md:p-8"
      onClick={onClose}
    >
      <div className="flex min-h-0 flex-1 flex-col overflow-hidden rounded-xl bg-white" onClick={(event) => event.stopPropagation()}>
        <div className="flex items-center justify-between gap-3 border-b border-line px-4 py-3">
          <span className="truncate text-sm font-semibold">{file.fileName}</span>
          <div className="flex gap-2">
            <Button variant="secondary" className="h-9 min-h-9" onClick={() => void downloadFile(file.id)}>
              Download
            </Button>
            <Button variant="dark" className="h-9 min-h-9" onClick={onClose}>
              Close
            </Button>
          </div>
        </div>
        <div className="min-h-0 flex-1 bg-page">
          {error && (
            <div className="p-4">
              <FormError message={error} />
            </div>
          )}
          {url && kind === 'pdf' && <iframe title={file.fileName} src={url} className="h-full w-full border-0" />}
          {url && kind === 'image' && (
            <div className="flex h-full items-center justify-center overflow-auto p-4">
              <img src={url} alt={file.fileName} className="max-h-full max-w-full object-contain" />
            </div>
          )}
          {url && (kind === 'dxf' || kind === 'step') && (
            <Suspense fallback={<p className="p-4 text-sm text-muted">Loading viewer…</p>}>
              {kind === 'dxf' ? <DxfView url={url} /> : <StepView url={url} />}
            </Suspense>
          )}
        </div>
      </div>
    </div>
  )
}
