import type { Tone } from './statuses'

/** Quality labels and colours (EP-22, D-64 to D-66). */

export const HOLD_POINTS = [
  { value: 'RAW', label: 'Raw material' },
  { value: 'IN_PROCESS', label: 'In-process' },
  { value: 'FINAL', label: 'Final' },
] as const

export type HoldPointCode = (typeof HOLD_POINTS)[number]['value']

export const LOCATIONS = [
  { value: 'HUB', label: 'eFactory Hub' },
  { value: 'TPIA', label: 'Third-party agency (TPIA)' },
  { value: 'PRODUCTION_SITE', label: 'Production site (reason required)' },
] as const

export type LocationCode = (typeof LOCATIONS)[number]['value']

export function locationLabel(location: string, tpiaName?: string | null): string {
  switch (location) {
    case 'HUB':
      return 'eFactory Hub'
    case 'TPIA':
      return tpiaName ? `TPIA: ${tpiaName}` : 'Third-party agency'
    case 'PRODUCTION_SITE':
      return 'Production site'
    default:
      return location
  }
}

export const QC_DOCUMENT_KINDS = [
  { value: 'MATERIAL_TEST_CERTIFICATE', label: 'Material test certificate' },
  { value: 'INSPECTION_REPORT', label: 'Inspection report' },
  { value: 'FAI', label: 'First article inspection (FAI)' },
  { value: 'OTHER', label: 'Other' },
] as const

export type QcDocumentKind = (typeof QC_DOCUMENT_KINDS)[number]['value']

export function documentKindLabel(kind: string): string {
  return QC_DOCUMENT_KINDS.find((option) => option.value === kind)?.label ?? kind
}

const STATUS_NAMES: Record<string, string> = {
  DRAFT: 'Draft',
  SENT: 'With the client',
  APPROVED: 'Approved',
  RETURNED: 'Returned with comments',
  REQUESTED: 'To schedule',
  SCHEDULED: 'Scheduled',
  PASSED: 'Passed',
  FAILED: 'Failed',
  OPEN: 'Open',
  AWAITING_REINSPECTION: 'Awaiting re-inspection',
  AWAITING_CLIENT: 'Awaiting the client',
  CLOSED: 'Closed',
  SUBMITTED: 'To verify',
  VERIFIED: 'Verified',
  REJECTED: 'Rejected',
}

export function qualityStatusName(status: string): string {
  return STATUS_NAMES[status] ?? status
}

export function qualityTone(status: string): Tone {
  switch (status) {
    case 'APPROVED':
    case 'PASSED':
    case 'VERIFIED':
    case 'CLOSED':
      return 'success'
    case 'FAILED':
    case 'REJECTED':
    case 'OPEN':
      return 'danger'
    case 'RETURNED':
    case 'REQUESTED':
    case 'SUBMITTED':
    case 'AWAITING_CLIENT':
    case 'AWAITING_REINSPECTION':
      return 'warning'
    case 'SENT':
    case 'SCHEDULED':
      return 'info'
    default:
      return 'neutral'
  }
}

export const DISPOSITIONS = [
  { value: 'REWORK', label: 'Rework (re-inspect)' },
  { value: 'REJECT', label: 'Reject (replace and re-inspect)' },
  { value: 'USE_AS_IS', label: 'Use as is (client concession)' },
] as const

export function dispositionLabel(disposition?: string | null): string {
  return DISPOSITIONS.find((option) => option.value === disposition)?.label ?? '—'
}

/** Limits as "min 25 · max 25.021 mm". */
export function limitsText(lower?: number | null, upper?: number | null, unit?: string | null): string {
  const parts = [lower != null ? `min ${lower}` : null, upper != null ? `max ${upper}` : null].filter(Boolean)
  if (parts.length === 0) return 'Judged by the inspector'
  return `${parts.join(' · ')}${unit ? ` ${unit}` : ''}`
}
