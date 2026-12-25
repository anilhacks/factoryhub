import type { Tone } from './statuses'

/** Order statuses for the back office (EP-19, ST-20.1). */
export const ORDER_STATUSES = [
  { value: '', label: 'All statuses' },
  { value: 'PO_RECEIVED', label: 'PO received' },
  { value: 'PO_RETURNED', label: 'PO returned to the client' },
  { value: 'CONFIRMED', label: 'Confirmed' },
  { value: 'ACCEPTED_BY_OPERATIONS', label: 'Accepted by Operations' },
  { value: 'VENDOR_PO_ISSUED', label: 'Vendor POs issued' },
  { value: 'IN_PRODUCTION', label: 'In production' },
  { value: 'DISPATCHED', label: 'Dispatched' },
  { value: 'DELIVERED', label: 'Delivered' },
  { value: 'CANCELLED', label: 'Cancelled' },
]

export function orderStatusTone(status: string): Tone {
  switch (status) {
    case 'PO_RECEIVED':
      return 'info'
    case 'PO_RETURNED':
      return 'warning'
    case 'CONFIRMED':
    case 'ACCEPTED_BY_OPERATIONS':
      return 'teal'
    case 'VENDOR_PO_ISSUED':
    case 'IN_PRODUCTION':
    case 'DISPATCHED':
      return 'success'
    case 'DELIVERED':
      return 'teal'
    case 'CANCELLED':
      return 'danger'
    default:
      return 'neutral'
  }
}

/** Vendor PO states (ST-20.2). */
export function vendorPoTone(status: string): Tone {
  switch (status) {
    case 'ISSUED':
      return 'info'
    case 'ACKNOWLEDGED':
      return 'success'
    case 'QUERY_RAISED':
      return 'warning'
    default:
      return 'neutral'
  }
}

/** Today in India, as yyyy-mm-dd, for date inputs. */
export function todayInIndia(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(new Date())
}

/** Order statuses counted on the back-office home page. */
export const ACTIVE_ORDER_STATUSES = ['PO_RECEIVED', 'PO_RETURNED', 'CONFIRMED', 'ACCEPTED_BY_OPERATIONS', 'VENDOR_PO_ISSUED', 'IN_PRODUCTION', 'DISPATCHED']
