/** Chip colours for statuses, following the mock: blue in progress, amber needs action, green done. */
export type Tone = 'neutral' | 'info' | 'success' | 'warning' | 'danger' | 'teal' | 'orange'

export function customerStatusTone(status: string): Tone {
  switch (status) {
    case 'LEAD':
      return 'neutral'
    case 'KYC_SUBMITTED':
    case 'KYC_VERIFIED':
    case 'PROFILED':
    case 'AGREEMENTS_PENDING':
      return 'info'
    case 'KYC_REJECTED':
      return 'warning'
    case 'SUSPENDED':
    case 'BLACKLISTED':
      return 'danger'
    default:
      return 'success'
  }
}

export function vendorStatusTone(status: string): Tone {
  switch (status) {
    case 'APPLIED':
      return 'info'
    case 'DOCUMENTS_INCOMPLETE':
    case 'CAPA_REQUESTED':
    case 'AGREEMENT_ON_HOLD':
    case 'LOCATION_FLAGGED':
      return 'warning'
    case 'REJECTED':
    case 'SUSPENDED':
    case 'BLACKLISTED':
      return 'danger'
    case 'DESK_SCREENED':
    case 'SITE_VISIT_SCHEDULED':
    case 'LOCATION_VERIFIED':
    case 'PRE_QUALIFIED':
    case 'TECHNICAL_AUDIT':
      return 'teal'
    default:
      return 'success'
  }
}

export function documentStatus(status: string): { label: string; tone: Tone } {
  switch (status) {
    case 'APPROVED':
      return { label: 'Approved', tone: 'success' }
    case 'REJECTED':
      return { label: 'Rejected', tone: 'danger' }
    default:
      return { label: 'Uploaded', tone: 'info' }
  }
}

export function claimStatus(status: string): { label: string; tone: Tone } {
  switch (status) {
    case 'ACCEPTED':
      return { label: 'Accepted', tone: 'success' }
    case 'QUERIED':
      return { label: 'Queried', tone: 'warning' }
    default:
      return { label: 'To check', tone: 'neutral' }
  }
}

/** Tax ID lookup results (FR-CO-03, FR-VO-03). */
export function taxIdStatus(status?: string | null): { label: string; tone: Tone } {
  switch (status) {
    case 'ACTIVE':
      return { label: 'Active', tone: 'success' }
    case 'INACTIVE':
      return { label: 'Not active', tone: 'danger' }
    case 'NOT_FOUND':
      return { label: 'Not found', tone: 'danger' }
    case 'INVALID_FORMAT':
      return { label: 'Invalid format', tone: 'danger' }
    default:
      return { label: 'Not checked', tone: 'neutral' }
  }
}

export function formatDate(value?: string | null): string {
  if (!value) return '—'
  return new Date(value).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' })
}

export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  return new Date(value).toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })
}

export function formatSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}
