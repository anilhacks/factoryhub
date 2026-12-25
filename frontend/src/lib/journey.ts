import type { Schemas } from './api/client'
import { formatInr } from './rfqs'
import { formatDate } from './statuses'

/**
 * The order journey shown beside the order number: every step from PO to delivery, what is done and what is
 * pending. Built from the data each order page already loads (order, quality, production, payments, dispatch), so
 * it follows the same access rules as the sections below it; the client's journey never names a vendor.
 */

/** done: finished · active: factoryHub (or the vendor) is working on it · waiting: someone else must act
 * (the client, for the back office; you, for the client) · problem: something failed or was returned · todo: later. */
export type StepState = 'done' | 'active' | 'waiting' | 'problem' | 'todo'

export type JourneyStep = {
  key: string
  label: string
  state: StepState
  detail?: string
  /** Element id of the section on the page that deals with this step. */
  section?: string
}

const RANK: Record<string, number> = {
  PO_RECEIVED: 0,
  PO_RETURNED: 0,
  CONFIRMED: 1,
  ACCEPTED_BY_OPERATIONS: 2,
  VENDOR_PO_ISSUED: 3,
  IN_PRODUCTION: 4,
  DISPATCHED: 5,
  DELIVERED: 6,
}

export const rankOf = (status: string) => RANK[status] ?? -1

type Position = Schemas['PaymentPosition']
type Pack = Schemas['PackView'] | undefined
type Qap = Schemas['QapView'] | undefined

function step(key: string, label: string, state: StepState, detail?: string, section?: string): JourneyStep {
  return { key, label, state, detail, section }
}

function qapStep(qap: Qap, rank: number, forClient: boolean): JourneyStep {
  const label = 'QAP approved'
  if (rank >= 5 || qap?.status === 'APPROVED') {
    return step('qap', label, 'done', qap?.decidedAt ? `Approved ${formatDate(qap.decidedAt)}` : undefined, 'journey-quality')
  }
  if (qap?.status === 'SENT') {
    return step('qap', label, 'waiting', forClient ? 'Review and approve the quality plan' : 'With the client to approve', 'journey-quality')
  }
  if (qap?.status === 'RETURNED') {
    return forClient
      ? step('qap', label, 'active', 'factoryHub is revising the plan after your comments', 'journey-quality')
      : step('qap', label, 'problem', `Returned by the client${qap.clientComment ? `: ${qap.clientComment}` : ''}`, 'journey-quality')
  }
  if (rank >= 1) {
    return step('qap', label, 'active', forClient ? 'factoryHub is preparing the quality plan' : 'Quality to write and send the QAP', 'journey-quality')
  }
  return step('qap', label, 'todo', undefined, 'journey-quality')
}

function packStep(pack: Pack, holdPointsCleared: boolean, rank: number, forClient: boolean): JourneyStep {
  const label = 'QC documents'
  if (rank >= 5 || pack?.status === 'APPROVED') return step('qc', label, 'done', 'Approved', 'journey-quality')
  if (pack?.status === 'SENT') {
    return step('qc', label, 'waiting', forClient ? 'Review and approve the QC documents' : 'With the client to approve', 'journey-quality')
  }
  if (pack?.status === 'RETURNED') {
    return forClient
      ? step('qc', label, 'active', 'factoryHub is revising the documents after your comments', 'journey-quality')
      : step('qc', label, 'problem', `Returned by the client${pack.clientComment ? `: ${pack.clientComment}` : ''}`, 'journey-quality')
  }
  if (holdPointsCleared) {
    return step('qc', label, 'active', forClient ? 'factoryHub is preparing the QC documents' : 'Quality to verify and send the documents', 'journey-quality')
  }
  return step('qc', label, 'todo', undefined, 'journey-quality')
}

function paymentStep(position: Position | undefined, rank: number, forClient: boolean): JourneyStep {
  const label = 'Payment'
  if (!position) return step('payment', label, rank >= 5 ? 'done' : 'todo', undefined, 'journey-payments')
  if (position.dispatchAllowed) return step('payment', label, 'done', position.statusName, 'journey-payments')
  const outstanding = `${formatInr(position.outstanding)} outstanding`
  if (position.status === 'PART_PAID') return step('payment', label, forClient ? 'waiting' : 'active', `Part paid, ${outstanding}`, 'journey-payments')
  return step('payment', label, forClient ? 'waiting' : 'todo', outstanding, 'journey-payments')
}

function shipmentSteps(
  shipment: { status: string; eta: string; deliveredAt?: string; statusName: string; scope: string } | undefined,
  ready: boolean,
  rank: number,
  forClient: boolean,
): JourneyStep[] {
  const delivered = shipment?.status === 'DELIVERED' || rank >= 6
  const dispatched = shipment || rank >= 5
    ? step('dispatched', 'Dispatched', 'done', shipment ? `ETA ${formatDate(shipment.eta)}` : undefined, 'journey-dispatch')
    : ready
      ? step('dispatched', 'Dispatched', 'active', forClient ? 'factoryHub is booking the shipment' : 'Logistics to book the shipment', 'journey-dispatch')
      : step('dispatched', 'Dispatched', 'todo', undefined, 'journey-dispatch')
  const last = delivered
    ? step('delivered', 'Delivered', 'done', shipment?.deliveredAt ? formatDate(shipment.deliveredAt) : undefined, 'journey-dispatch')
    : shipment
      ? step(
          'delivered',
          'Delivered',
          shipment.status === 'READY_FOR_COLLECTION' && forClient ? 'waiting' : 'active',
          shipment.status === 'READY_FOR_COLLECTION'
            ? forClient
              ? 'Ready for you to collect'
              : 'Ready for the client to collect'
            : `${shipment.statusName}, ETA ${formatDate(shipment.eta)}`,
          'journey-dispatch',
        )
      : step('delivered', 'Delivered', 'todo', undefined, 'journey-dispatch')
  return [dispatched, last]
}

function cancelled(steps: JourneyStep[], status: string): JourneyStep[] {
  if (status !== 'CANCELLED') return steps
  const first = steps.findIndex((s) => s.state !== 'done')
  return steps.map((s, i) => (i === first ? { ...s, state: 'problem', detail: 'Order cancelled' } : i > first ? { ...s, state: 'todo', detail: undefined } : s))
}

// ---- Back office --------------------------------------------------------------------------------------------

export type StaffJourneyInput = {
  order: Pick<Schemas['OrderDetail'], 'status' | 'createdAt' | 'confirmedAt' | 'acceptedAt'> & {
    vendorPos: Pick<Schemas['VendorPoView'], 'poNumber' | 'acknowledgedAt' | 'queryText' | 'answerText'>[]
  }
  quality?: Pick<Schemas['StaffQuality'], 'qap' | 'inspections' | 'ncrs' | 'pack' | 'holdPointsCleared'>
  production?: Pick<Schemas['PoProduction'], 'poNumber' | 'stages'>[]
  payments?: Position
  dispatch?: Pick<Schemas['StaffDispatch'], 'ready' | 'clearance' | 'shipment'>
}

export function staffJourney({ order, quality, production, payments, dispatch }: StaffJourneyInput): JourneyStep[] {
  const rank = rankOf(order.status)
  const steps: JourneyStep[] = []
  steps.push(step('po', 'PO received', 'done', formatDate(order.createdAt), 'journey-po'))
  steps.push(
    rank >= 1 || order.confirmedAt
      ? step('confirmed', 'Confirmed', 'done', order.confirmedAt ? formatDate(order.confirmedAt) : undefined, 'journey-po')
      : order.status === 'PO_RETURNED'
        ? step('confirmed', 'Confirmed', 'waiting', 'PO returned to the client for correction', 'journey-po')
        : step('confirmed', 'Confirmed', 'active', 'Sales to check and confirm the PO', 'journey-po'),
  )
  steps.push(
    rank >= 2 || order.acceptedAt
      ? step('accepted', 'Accepted', 'done', order.acceptedAt ? formatDate(order.acceptedAt) : undefined, 'journey-po')
      : step('accepted', 'Accepted', rank === 1 ? 'active' : 'todo', rank === 1 ? 'Operations to accept the order' : undefined, 'journey-po'),
  )
  steps.push(
    rank >= 3 || order.vendorPos.length > 0
      ? step('vendorPos', 'Vendor POs', 'done', order.vendorPos.map((po) => po.poNumber).join(', '), 'journey-vendor-pos')
      : step('vendorPos', 'Vendor POs', rank === 2 ? 'active' : 'todo', rank === 2 ? 'Operations to issue the vendor POs' : undefined, 'journey-vendor-pos'),
  )
  const unacknowledged = order.vendorPos.filter((po) => !po.acknowledgedAt)
  const openQuery = unacknowledged.find((po) => po.queryText && !po.answerText)
  steps.push(
    rank < 3
      ? step('acknowledged', 'Vendor accepted', 'todo', undefined, 'journey-vendor-pos')
      : unacknowledged.length === 0
        ? step('acknowledged', 'Vendor accepted', 'done', 'Every vendor PO acknowledged', 'journey-vendor-pos')
        : openQuery
          ? step('acknowledged', 'Vendor accepted', 'problem', `${openQuery.poNumber}: vendor query to answer`, 'journey-vendor-pos')
          : step('acknowledged', 'Vendor accepted', 'waiting', `Waiting for ${unacknowledged.map((po) => po.poNumber).join(', ')}`, 'journey-vendor-pos'),
  )
  steps.push(qapStep(quality?.qap, rank, false))
  steps.push(productionStep(production, rank))
  steps.push(staffInspectionStep(quality, rank))
  steps.push(packStep(quality?.pack, quality?.holdPointsCleared ?? false, rank, false))
  steps.push(paymentStep(payments, rank, false))
  steps.push(
    dispatch?.clearance || rank >= 5
      ? step('clearance', 'Client clearance', 'done', dispatch?.clearance ? formatDate(dispatch.clearance.clearedAt) : undefined, 'journey-dispatch')
      : step('clearance', 'Client clearance', rank >= 3 ? 'waiting' : 'todo', rank >= 3 ? 'The client has not cleared dispatch' : undefined, 'journey-dispatch'),
  )
  steps.push(...shipmentSteps(dispatch?.shipment, dispatch?.ready ?? false, rank, false))
  return cancelled(steps, order.status)
}

function productionStep(production: StaffJourneyInput['production'], rank: number): JourneyStep {
  const label = 'Production'
  if (rank >= 5) return step('production', label, 'done', undefined, 'journey-production')
  if (rank < 3 || !production || production.length === 0) return step('production', label, 'todo', undefined, 'journey-production')
  const open = production.filter((po) => po.stages.some((stage) => !stage.done))
  if (open.length === 0) return step('production', label, 'done', 'Every stage reported', 'journey-production')
  const late = open.some((po) => po.stages.some((stage) => stage.late))
  const detail = open
    .map((po) => {
      const reached = [...po.stages].reverse().find((stage) => stage.done)
      return `${po.poNumber}: ${reached ? reached.name : 'not started'}`
    })
    .join(' · ')
  return step('production', label, late ? 'problem' : 'active', late ? `${detail} (late)` : detail, 'journey-production')
}

function staffInspectionStep(quality: StaffJourneyInput['quality'], rank: number): JourneyStep {
  const label = 'Inspection'
  if (rank >= 5 || quality?.holdPointsCleared) return step('inspection', label, 'done', 'Every hold point cleared', 'journey-quality')
  if (!quality) return step('inspection', label, 'todo', undefined, 'journey-quality')
  const ncr = quality.ncrs.find((found) => found.status !== 'CLOSED')
  if (ncr) {
    const what =
      ncr.status === 'AWAITING_CLIENT'
        ? 'waiting for the client’s concession'
        : ncr.status === 'AWAITING_REINSPECTION'
          ? 're-inspection to do'
          : 'choose a disposition'
    return step('inspection', label, ncr.status === 'AWAITING_CLIENT' ? 'waiting' : 'problem', `${ncr.ncrNumber}: ${what}`, 'journey-quality')
  }
  const open = quality.inspections.find((found) => found.status === 'REQUESTED' || found.status === 'SCHEDULED')
  if (open) {
    return step(
      'inspection',
      label,
      'active',
      `${open.holdPointLabel} inspection ${open.status === 'SCHEDULED' && open.scheduledOn ? `on ${formatDate(open.scheduledOn)}` : 'to schedule'}`,
      'journey-quality',
    )
  }
  return step('inspection', label, 'todo', undefined, 'journey-quality')
}

// ---- Client ----------------------------------------------------------------------------------------------------

export type ClientJourneyInput = {
  order: { status: string; createdAt: string; confirmedAt?: string; returnedNote?: string }
  quality?: Pick<Schemas['ClientQuality'], 'qap' | 'inspections' | 'concessions' | 'pack' | 'holdPointsCleared'>
  tracking?: Pick<Schemas['ClientTracking'], 'started' | 'currentStageName' | 'stages'>
  payments?: Position
  dispatch?: Pick<Schemas['ClientDispatch'], 'gate' | 'clearance' | 'mayClear' | 'shipment'>
}

export function clientJourney({ order, quality, tracking, payments, dispatch }: ClientJourneyInput): JourneyStep[] {
  const rank = rankOf(order.status)
  const steps: JourneyStep[] = []
  steps.push(step('po', 'PO placed', 'done', formatDate(order.createdAt), 'journey-po'))
  steps.push(
    rank >= 1
      ? step('confirmed', 'Confirmed', 'done', order.confirmedAt ? formatDate(order.confirmedAt) : undefined, 'journey-po')
      : order.status === 'PO_RETURNED'
        ? step('confirmed', 'Confirmed', 'waiting', 'Correct and resend your PO', 'journey-po')
        : step('confirmed', 'Confirmed', 'active', 'factoryHub is checking your PO', 'journey-po'),
  )
  steps.push(qapStep(quality?.qap, rank, true))
  let production: JourneyStep
  if (rank >= 5 || (tracking && tracking.stages.length > 0 && tracking.stages.every((stage) => stage.doneOn))) {
    production = step('production', 'Production', 'done', undefined, 'journey-production')
  } else if (rank >= 3) {
    production = step('production', 'Production', 'active', tracking?.started && tracking.currentStageName ? `Now: ${tracking.currentStageName}` : 'Starting', 'journey-production')
  } else {
    production = step('production', 'Production', rank >= 1 ? 'active' : 'todo', rank >= 1 ? 'Being planned' : undefined, 'journey-production')
  }
  steps.push(production)
  steps.push(clientInspectionStep(quality, rank))
  steps.push(packStep(quality?.pack, quality?.holdPointsCleared ?? false, rank, true))
  steps.push(paymentStep(payments, rank, true))
  steps.push(
    dispatch?.clearance || rank >= 5
      ? step('clearance', 'Your clearance', 'done', dispatch?.clearance ? formatDate(dispatch.clearance.clearedAt) : undefined, 'journey-dispatch')
      : dispatch?.mayClear
        ? step('clearance', 'Your clearance', 'waiting', 'Clear the order for dispatch when you are ready', 'journey-dispatch')
        : step('clearance', 'Your clearance', 'todo', undefined, 'journey-dispatch'),
  )
  const ready = (dispatch?.gate.length ?? 0) > 0 && dispatch!.gate.every((item) => item.passed)
  steps.push(...shipmentSteps(dispatch?.shipment, ready, rank, true))
  return cancelled(steps, order.status)
}

function clientInspectionStep(quality: ClientJourneyInput['quality'], rank: number): JourneyStep {
  const label = 'Inspection'
  if (rank >= 5 || quality?.holdPointsCleared) return step('inspection', label, 'done', 'Passed', 'journey-quality')
  if (!quality) return step('inspection', label, 'todo', undefined, 'journey-quality')
  const concession = quality.concessions.find((found) => found.status === 'AWAITING_CLIENT')
  if (concession) return step('inspection', label, 'waiting', `Your decision on ${concession.ncrNumber}`, 'journey-quality')
  const open = quality.inspections.find((found) => found.status === 'REQUESTED' || found.status === 'SCHEDULED')
  if (open) return step('inspection', label, 'active', `${open.holdPointLabel} inspection under way`, 'journey-quality')
  const latest = new Map<string, string>()
  quality.inspections.forEach((found) => latest.set(found.holdPoint, found.status))
  if ([...latest.values()].includes('FAILED')) {
    return step('inspection', label, 'problem', 'A failed inspection is being corrected', 'journey-quality')
  }
  return step('inspection', label, 'todo', undefined, 'journey-quality')
}
