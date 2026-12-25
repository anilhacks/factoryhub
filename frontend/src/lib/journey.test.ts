import { describe, expect, it } from 'vitest'
import { clientJourney, staffJourney, type ClientJourneyInput, type StaffJourneyInput } from './journey'

const states = (steps: { key: string; state: string }[]) => Object.fromEntries(steps.map((s) => [s.key, s.state]))

const position = (status: string, outstanding: number, dispatchAllowed = false) => ({
  total: 1000,
  received: 1000 - outstanding,
  outstanding,
  status,
  statusName: status,
  dispatchAllowed,
})

describe('staff order journey', () => {
  const order: StaffJourneyInput['order'] = {
    status: 'IN_PRODUCTION',
    createdAt: '2026-12-25T08:00:00Z',
    confirmedAt: '2026-12-25T09:00:00Z',
    acceptedAt: '2026-12-25T09:30:00Z',
    vendorPos: [{ poNumber: 'VPO-000001', acknowledgedAt: '2026-12-25T10:00:00Z' }],
  }

  it('a new PO waits for Sales and nothing else has started', () => {
    const steps = staffJourney({ order: { status: 'PO_RECEIVED', createdAt: order.createdAt, vendorPos: [] } })
    expect(steps).toHaveLength(13)
    expect(states(steps)).toMatchObject({ po: 'done', confirmed: 'active', accepted: 'todo', delivered: 'todo' })
  })

  it('an open NCR waiting for the client shows on the inspection step', () => {
    const steps = staffJourney({
      order,
      quality: {
        qap: { id: 'q', status: 'APPROVED', revision: 0, holdPoints: [], ctqs: [] },
        inspections: [],
        ncrs: [{ ncrNumber: 'NCR-000001', status: 'AWAITING_CLIENT' } as never],
        holdPointsCleared: false,
      },
      payments: position('PAID', 0, true),
    })
    const inspection = steps.find((s) => s.key === 'inspection')!
    expect(inspection.state).toBe('waiting')
    expect(inspection.detail).toBe('NCR-000001: waiting for the client’s concession')
    expect(states(steps)).toMatchObject({ qap: 'done', payment: 'done', qc: 'todo', clearance: 'waiting', dispatched: 'todo' })
  })

  it('once delivered every step is done', () => {
    const steps = staffJourney({ order: { ...order, status: 'DELIVERED' } })
    expect(steps.every((s) => s.state === 'done')).toBe(true)
  })

  it('a cancelled order marks the first open step', () => {
    const steps = staffJourney({ order: { status: 'CANCELLED', createdAt: order.createdAt, confirmedAt: order.confirmedAt, vendorPos: [] } })
    expect(states(steps)).toMatchObject({ confirmed: 'done', accepted: 'problem', vendorPos: 'todo' })
  })
})

describe('client order journey', () => {
  it('asks the client to decide a concession, clear dispatch and pay, never naming a vendor', () => {
    const input: ClientJourneyInput = {
      order: { status: 'IN_PRODUCTION', createdAt: '2026-12-25T08:00:00Z', confirmedAt: '2026-12-25T09:00:00Z' },
      quality: {
        qap: { id: 'q', status: 'APPROVED', revision: 0, holdPoints: [], ctqs: [] },
        inspections: [{ holdPoint: 'FINAL', holdPointLabel: 'Final', attempt: 1, status: 'FAILED', location: 'HUB', measurements: [] }],
        concessions: [{ id: 'n', ncrNumber: 'NCR-000001', holdPointLabel: 'Final', description: 'x', reason: 'Within function', status: 'AWAITING_CLIENT' }],
        holdPointsCleared: false,
      },
      payments: position('AWAITING_PAYMENT', 500),
      dispatch: { gate: [], mayClear: true },
    }
    const steps = clientJourney(input)
    expect(steps).toHaveLength(10)
    expect(states(steps)).toMatchObject({ inspection: 'waiting', payment: 'waiting', clearance: 'waiting', qc: 'todo' })
    expect(JSON.stringify(steps)).not.toMatch(/VPO|vendor/i)
  })
})
