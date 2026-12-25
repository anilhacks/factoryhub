import type { Schemas } from './api/client'
import type { operations } from './api/schema'
import type { Tone } from './statuses'

export type RfqDetail = Schemas['RfqDetail']
export type RfqSummary = Schemas['RfqSummary']
export type RfqPart = Schemas['RfqPartView']
export type PartRevision = Schemas['PartRevisionView']
export type RfqPartInput = Schemas['RfqPartInput']
export type RfqStatus = NonNullable<NonNullable<operations['listRfqs']['parameters']['query']>['status']>

/** File kinds on a part revision (ST-14.2). */
export const FILE_KINDS = [
  { value: 'DRAWING_2D', label: '2D drawing' },
  { value: 'MODEL_3D', label: '3D model' },
  { value: 'BOM', label: 'BOM' },
  { value: 'TOLERANCE_SPEC', label: 'Tolerance spec' },
  { value: 'OTHER', label: 'Other' },
] as const

export function fileKindLabel(kind: string): string {
  return FILE_KINDS.find((option) => option.value === kind)?.label ?? kind
}

/** What the RFQ file picker offers: drawings, CAD models and BOMs (D-40). */
export const RFQ_FILE_ACCEPT = '.pdf,.jpg,.jpeg,.png,.dxf,.dwg,.step,.stp,.csv,.xlsx'

export const RFQ_STATUSES: { value: RfqStatus | ''; label: string }[] = [
  { value: '', label: 'All statuses' },
  { value: 'LEAD_CREATED', label: 'Lead created (to verify)' },
  { value: 'DETAILS_INCOMPLETE', label: 'Details incomplete' },
  { value: 'IN_REVIEW', label: 'In back office review' },
  { value: 'QUERIES_OPEN', label: 'Queries open' },
  { value: 'SENT_TO_VENDORS', label: 'Sent to vendors' },
  { value: 'NOT_QUOTED', label: 'Not quoted' },
  { value: 'QUOTED', label: 'Quoted' },
  { value: 'FOLLOW_UP', label: 'Follow-up' },
  { value: 'WON', label: 'Won' },
  { value: 'LOST', label: 'Lost' },
  { value: 'ARCHIVED', label: 'Archived' },
]

export function rfqStatusTone(status: string): Tone {
  switch (status) {
    case 'DRAFT':
      return 'neutral'
    case 'LEAD_CREATED':
    case 'IN_REVIEW':
      return 'info'
    case 'DETAILS_INCOMPLETE':
    case 'QUERIES_OPEN':
      return 'warning'
    case 'SENT_TO_VENDORS':
    case 'QUOTED':
    case 'FOLLOW_UP':
      return 'teal'
    case 'WON':
      return 'success'
    case 'LOST':
    case 'NOT_QUOTED':
      return 'danger'
    default:
      return 'neutral'
  }
}

/** Labels of workflow actions on an RFQ, and whether each needs a reason. */
export const RFQ_ACTIONS: Record<string, { label: string; reason?: string }> = {
  submit: { label: 'Submit for review' },
  'verify-details': { label: 'Verify and send to engineering' },
  'return-details': { label: 'Return for details', reason: 'What is missing? The client will see this.' },
  resubmit: { label: 'Send corrected details' },
  'details-corrected': { label: 'Details corrected' },
  withdraw: { label: 'Withdraw', reason: 'Why are you withdrawing this RFQ?' },
  archive: { label: 'Archive', reason: 'Why is this enquiry closed?' },
}

/** The input to save a part as it is now, with a change made to it. */
export function partInput(revision: PartRevision): RfqPartInput {
  return {
    name: revision.name,
    customerPartNumber: revision.customerPartNumber ?? undefined,
    material: revision.material ?? undefined,
    quantity: revision.quantity ?? undefined,
    tolerance: revision.tolerance ?? undefined,
    notes: revision.notes ?? undefined,
    files: revision.files.map((file) => ({ kind: file.kind, fileId: file.file.id })),
    selections: revision.selections.map((selection) => ({
      key: selection.key,
      codes: selection.codes,
      otherText: selection.otherText ?? undefined,
    })),
  }
}

/** The engineer's feasibility of a part (ST-16.1). */
export const FEASIBILITY: Record<string, { label: string; tone: Tone }> = {
  FEASIBLE: { label: 'Feasible', tone: 'success' },
  FEASIBLE_WITH_CHANGES: { label: 'Feasible with changes', tone: 'warning' },
  NOT_FEASIBLE: { label: 'Not feasible', tone: 'danger' },
}

/** A vendor's answer per part (ST-17.4). */
export const VENDOR_FEASIBILITY: Record<string, { label: string; tone: Tone }> = {
  CAN_MAKE: { label: 'Can make', tone: 'success' },
  CAN_MAKE_WITH_CHANGES: { label: 'Can make with changes', tone: 'warning' },
  CANNOT_MAKE: { label: 'Cannot make', tone: 'danger' },
}

/** Vendor invite states (ST-17.2). */
export const INVITE_STATES: Record<string, { label: string; tone: Tone }> = {
  INVITED: { label: 'Invited', tone: 'info' },
  QUOTED: { label: 'Quoted', tone: 'success' },
  DECLINED: { label: 'Declined', tone: 'neutral' },
  CLOSED: { label: 'Closed', tone: 'neutral' },
}

/** Workflow actions taken from the Vendors panel, not the action bar. */
export const VENDOR_PANEL_ACTIONS = ['send-to-vendors', 'no-quote']

/** Workflow actions taken from the Quotation panel, or by the system, not the action bar (EP-18). */
export const QUOTATION_PANEL_ACTIONS = ['mark-lost', 'send-quote', 'followed-up']

/** Customer quotation states (EP-18). */
export const QUOTATION_STATES: Record<string, Tone> = {
  DRAFT: 'neutral',
  AWAITING_APPROVAL: 'warning',
  SENT: 'teal',
  ACCEPTED: 'success',
  REJECTED: 'danger',
  REVISION_REQUESTED: 'warning',
  SUPERSEDED: 'neutral',
  CLOSED: 'neutral',
}

/** Filters of the back-office Quotations list; EXPIRED means sent and past its validity. */
export const QUOTATION_FILTERS = [
  { value: '', label: 'All statuses' },
  { value: 'DRAFT', label: 'Draft' },
  { value: 'AWAITING_APPROVAL', label: 'Awaiting approval' },
  { value: 'SENT', label: 'Sent' },
  { value: 'EXPIRED', label: 'Expired' },
  { value: 'REVISION_REQUESTED', label: 'Revision requested' },
  { value: 'ACCEPTED', label: 'Accepted' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'CLOSED', label: 'Closed (lost)' },
]

/** Kinds of follow-up logged with the client (ST-18.4). */
export const ACTIVITY_KINDS = [
  { value: 'CALL', label: 'Call' },
  { value: 'EMAIL', label: 'Email' },
  { value: 'MEETING', label: 'Meeting' },
  { value: 'NOTE', label: 'Note' },
] as const

const INR = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 2 })

export function formatInr(value?: number | null): string {
  return value == null ? '—' : INR.format(value)
}

/** Enquiry statuses counted on the back-office home page: the ones where work is still to do. */
export const ACTIVE_RFQ_STATUSES = ['LEAD_CREATED', 'DETAILS_INCOMPLETE', 'IN_REVIEW', 'QUERIES_OPEN', 'SENT_TO_VENDORS', 'QUOTED', 'FOLLOW_UP']

/** Quotation states counted on the back-office home page. */
export const ACTIVE_QUOTATION_STATES = ['DRAFT', 'AWAITING_APPROVAL', 'SENT', 'REVISION_REQUESTED']
