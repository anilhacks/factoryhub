import type { Tone } from './statuses'

/** Receipt methods (ST-23.1, D-68). */
export const RECEIPT_METHODS = [
  { value: 'BANK_TRANSFER', label: 'Bank transfer' },
  { value: 'CHEQUE', label: 'Cheque' },
  { value: 'UPI', label: 'UPI' },
  { value: 'CASH', label: 'Cash' },
  { value: 'OTHER', label: 'Other' },
]

/** Order costs besides vendor POs, for the margin (ST-23.4). */
export const COST_KINDS = [
  { value: 'LOGISTICS', label: 'Logistics' },
  { value: 'INSPECTION', label: 'Inspection' },
  { value: 'MATERIAL', label: 'Material' },
  { value: 'OTHER', label: 'Other' },
]

/** Proof of delivery file kinds (ST-24.5). */
export const POD_KINDS = [
  { value: 'SIGNATURE', label: 'Signature' },
  { value: 'PHOTO', label: 'Photo' },
  { value: 'GRN', label: 'GRN' },
  { value: 'OTHER', label: 'Other' },
]

/** Delivery scopes (FR-PS-19, D-70). */
export const DELIVERY_SCOPES = [
  { value: 'FACTORY_HUB', label: "factoryHub delivers to the client's works" },
  { value: 'CLIENT', label: 'Client collects from the Hub pick-up point' },
]

export const SHIPMENT_STEP_LABELS: Record<string, string> = {
  BOOKED: 'Booked',
  PICKED_UP: 'Picked up',
  IN_TRANSIT: 'In transit',
  READY_FOR_COLLECTION: 'Ready for collection at the Hub',
  DELIVERED: 'Delivered',
}

export function paymentTone(status: string): Tone {
  switch (status) {
    case 'PAID':
      return 'success'
    case 'RELEASED':
      return 'teal'
    case 'PART_PAID':
      return 'warning'
    default:
      return 'danger'
  }
}

export function shipmentTone(status: string): Tone {
  switch (status) {
    case 'DELIVERED':
      return 'success'
    case 'READY_FOR_COLLECTION':
      return 'teal'
    default:
      return 'info'
  }
}

export function payableTone(state: string): Tone {
  switch (state) {
    case 'PAID':
      return 'success'
    case 'SCHEDULED':
      return 'teal'
    case 'OVERDUE':
      return 'danger'
    case 'WAITING_INSPECTION':
      return 'warning'
    default:
      return 'neutral'
  }
}
