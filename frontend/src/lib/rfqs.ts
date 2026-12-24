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
  { value: 'QUOTED', label: 'Quoted' },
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
  }
}
