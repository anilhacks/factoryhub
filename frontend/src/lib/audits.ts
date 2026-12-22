import type { Schemas } from './api/client'
import type { Tone } from './statuses'

export type AuditDetail = Schemas['AuditDetailView']
export type AuditSummary = Schemas['AuditSummaryView']
export type VendorAudits = Schemas['VendorAuditsView']
export type Commercials = Schemas['CommercialsView']
export type VendorAgreement = Schemas['VendorAgreementView']

export function auditKindLabel(kind: string): string {
  return kind === 'SITE' ? 'Site visit' : 'Technical audit'
}

export function auditState(audit: { status: string; outcome?: string | null }): { label: string; tone: Tone } {
  if (audit.status === 'SCHEDULED') return { label: 'Booked', tone: 'info' }
  if (audit.status === 'CANCELLED') return { label: 'Cancelled', tone: 'neutral' }
  switch (audit.outcome) {
    case 'VERIFIED':
      return { label: 'Location verified', tone: 'success' }
    case 'FLAGGED':
      return { label: 'Location flagged', tone: 'warning' }
    case 'APPROVED':
      return { label: 'Approved', tone: 'success' }
    case 'CAPA':
      return { label: 'CAPA requested', tone: 'warning' }
    case 'REJECTED':
      return { label: 'Rejected', tone: 'danger' }
    default:
      return { label: 'Completed', tone: 'teal' }
  }
}

/** Labels of the audit decisions and validation actions (workflows.yml, vendor-onboarding). */
export const ACTION_LABELS: Record<string, string> = {
  'verify-location': 'Verify location',
  'flag-location': 'Flag location',
  'reject-location': 'Reject location',
  'approve-technical': 'Approve technically',
  'request-capa': 'Request CAPA',
  'reject-vendor': 'Reject vendor',
}

export const CALIBRATION: { value: string; label: string }[] = [
  { value: 'CALIBRATED', label: 'Calibrated' },
  { value: 'DUE_SOON', label: 'Due soon' },
  { value: 'OVERDUE', label: 'Overdue' },
  { value: 'NOT_REQUIRED', label: 'Not required' },
]

export function calibrationLabel(value?: string | null): string {
  return CALIBRATION.find((option) => option.value === value)?.label ?? '—'
}

export const CERTIFICATE_KINDS: { value: string; label: string }[] = [
  { value: 'ISO_9001', label: 'ISO 9001' },
  { value: 'ASME', label: 'ASME' },
  { value: 'AWS', label: 'AWS' },
  { value: 'CALIBRATION', label: 'Calibration certificate' },
  { value: 'OTHER', label: 'Other' },
]

export function certificateLabel(value: string): string {
  return CERTIFICATE_KINDS.find((option) => option.value === value)?.label ?? value
}

/** Score 0 to 5 as the auditor sees it on site. */
export const SCORE_HINTS = ['Absent', 'Poor', 'Weak', 'Adequate', 'Good', 'Excellent']

export function vendorAgreementState(agreement: VendorAgreement): { label: string; tone: Tone } {
  switch (agreement.status) {
    case 'SENT':
      return { label: 'Waiting for signature', tone: 'warning' }
    case 'SIGNED':
      return { label: 'Signed, being checked', tone: 'info' }
    case 'VERIFIED':
      return agreement.inForce ? { label: 'In force', tone: 'success' } : { label: 'Verified', tone: 'teal' }
    case 'REJECTED':
      return { label: 'Signed copy not accepted', tone: 'danger' }
    case 'SUPERSEDED':
      return { label: 'Replaced by renewal', tone: 'neutral' }
    case 'EXPIRED':
      return { label: 'Expired', tone: 'danger' }
    default:
      return { label: agreement.status, tone: 'neutral' }
  }
}

/** Local date and time for a datetime-local input, from an ISO instant. */
export function toLocalInput(iso: string): string {
  const date = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export function money(value?: number | null): string {
  if (value == null) return '—'
  return `₹${value.toLocaleString('en-IN', { maximumFractionDigits: 2 })}`
}
