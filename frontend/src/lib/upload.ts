import { api, ApiError, unwrap, type Schemas } from './api/client'

export type FilePurpose = Schemas['StartUploadRequest']['purpose']
export type UploadedFile = Schemas['FileInfo']

export interface UploadProgress {
  /** Bytes confirmed by storage so far. */
  sent: number
  total: number
}

const RESUME_PREFIX = 'fh-upload:'

/**
 * Uploads a file straight to storage in parts (ST-03.1, D-27). Each part's SHA-256 goes with it, so
 * storage refuses a damaged part. If the connection drops, calling this again with the same file
 * resumes: the parts that already arrived are skipped.
 */
export async function uploadFile(
  file: File,
  purpose: FilePurpose,
  onProgress: (progress: UploadProgress) => void,
  signal?: AbortSignal,
): Promise<UploadedFile> {
  const contentType = typeOf(file)
  const session = await resumeOrStart(file, purpose, contentType)
  const done = new Set(session.uploadedParts)
  let sent = [...done].reduce((sum, part) => sum + partLength(session, part), 0)
  onProgress({ sent, total: file.size })

  for (let part = 1; part <= session.partCount; part++) {
    if (done.has(part)) continue
    if (signal?.aborted) throw new DOMException('Upload cancelled', 'AbortError')
    const start = (part - 1) * session.partSize
    const blob = file.slice(start, start + partLength(session, part))
    const bytes = await blob.arrayBuffer()
    const sha256 = await sha256Base64(bytes)
    const target = unwrap(
      await api.POST('/api/v1/files/uploads/{id}/parts', {
        params: { path: { id: session.fileId } },
        body: { partNumber: part, sha256 },
      }),
    )
    await put(target.url, target.headers, bytes, (loaded) => onProgress({ sent: sent + loaded, total: file.size }), signal)
    sent += bytes.byteLength
    onProgress({ sent, total: file.size })
  }

  const result = unwrap(await api.POST('/api/v1/files/uploads/{id}/complete', { params: { path: { id: session.fileId } } }))
  localStorage.removeItem(resumeKey(file, purpose))
  return result
}

async function resumeOrStart(file: File, purpose: FilePurpose, contentType: string) {
  const key = resumeKey(file, purpose)
  const saved = localStorage.getItem(key)
  if (saved) {
    const existing = await api.GET('/api/v1/files/uploads/{id}', { params: { path: { id: saved } } })
    if (existing.data && existing.data.status === 'UPLOADING' && new Date(existing.data.expiresAt) > new Date()) {
      return existing.data
    }
    localStorage.removeItem(key)
  }
  const session = unwrap(
    await api.POST('/api/v1/files/uploads', {
      body: { purpose, fileName: file.name, contentType, sizeBytes: file.size },
    }),
  )
  localStorage.setItem(key, session.fileId)
  return session
}

function partLength(session: { partSize: number; partCount: number; sizeBytes: number }, part: number): number {
  return part < session.partCount ? session.partSize : session.sizeBytes - session.partSize * (session.partCount - 1)
}

function resumeKey(file: File, purpose: string): string {
  return `${RESUME_PREFIX}${purpose}:${file.name}:${file.size}:${file.lastModified}`
}

/** Types the API accepts, by extension: browsers give none, or a different one, for CAD files. */
const TYPES_BY_EXTENSION: Record<string, string> = {
  pdf: 'application/pdf',
  png: 'image/png',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  dxf: 'image/vnd.dxf',
  dwg: 'image/vnd.dwg',
  step: 'model/step',
  stp: 'model/step',
  csv: 'text/csv',
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
}

/** The file's type as the API names it: by extension first, then what the browser says. */
export function typeOf(file: File): string {
  const extension = file.name.split('.').pop()?.toLowerCase() ?? ''
  return TYPES_BY_EXTENSION[extension] ?? (file.type || 'application/octet-stream')
}

async function sha256Base64(bytes: ArrayBuffer): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes))
  let binary = ''
  digest.forEach((byte) => (binary += String.fromCharCode(byte)))
  return btoa(binary)
}

/** PUT with upload progress (fetch cannot report it). */
function put(
  url: string,
  headers: Record<string, string>,
  body: ArrayBuffer,
  onLoaded: (loaded: number) => void,
  signal?: AbortSignal,
): Promise<void> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('PUT', url)
    Object.entries(headers).forEach(([name, value]) => xhr.setRequestHeader(name, value))
    xhr.upload.onprogress = (event) => onLoaded(event.loaded)
    xhr.onload = () =>
      xhr.status >= 200 && xhr.status < 300
        ? resolve()
        : reject(new ApiError({ status: xhr.status, detail: 'The file could not be stored. Try again.' }))
    xhr.onerror = () => reject(new ApiError({ detail: 'Connection lost. Choose the same file again to resume.' }))
    xhr.onabort = () => reject(new DOMException('Upload cancelled', 'AbortError'))
    signal?.addEventListener('abort', () => xhr.abort())
    xhr.send(body)
  })
}

/** A short-lived, logged link to a file (ST-03.2); inline links open in the browser instead of saving. */
export async function fileLink(fileId: string, inline = false): Promise<string> {
  const link = unwrap(
    await api.POST('/api/v1/files/{id}/download-url', { params: { path: { id: fileId }, query: { inline } } }),
  )
  return link.url
}

/** Opens a short-lived, logged download link (ST-03.2). */
export async function downloadFile(fileId: string): Promise<void> {
  const link = { url: await fileLink(fileId) }
  const anchor = document.createElement('a')
  anchor.href = link.url
  anchor.rel = 'noopener'
  anchor.click()
}

/** How a file type is shown (D-40): PDF and images by the browser, DXF and STEP by viewers, DWG not at all. */
export function previewKind(contentType: string): 'pdf' | 'image' | 'dxf' | 'step' | null {
  if (contentType === 'application/pdf') return 'pdf'
  if (contentType === 'image/jpeg' || contentType === 'image/png') return 'image'
  if (contentType === 'image/vnd.dxf') return 'dxf'
  if (contentType === 'model/step') return 'step'
  return null
}

/** Reads a blob as a data URL: nothing to revoke when a page image changes or a view closes. */
export function blobToDataUrl(blob: Blob): Promise<string> {
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result as string)
    reader.onerror = () => reject(reader.error)
    reader.readAsDataURL(blob)
  })
}

/** Saves a blob under a file name through a temporary link. */
export function saveBlob(blob: Blob, fileName: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10_000)
}
