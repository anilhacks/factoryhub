import { useQuery } from '@tanstack/react-query'
import { api, unwrap } from '../../lib/api/client'
import {
  clientJourney,
  rankOf,
  staffJourney,
  type ClientJourneyInput,
  type JourneyStep,
  type StaffJourneyInput,
  type StepState,
} from '../../lib/journey'

const DOT: Record<StepState, string> = {
  done: 'border-[#22602D] bg-[#22602D] text-white',
  active: 'border-[#1D4F80] bg-[#E6F0FA] text-[#1D4F80] ring-4 ring-[#E6F0FA]',
  waiting: 'border-[#B58100] bg-[#FFF4D6] text-[#7A5600] ring-4 ring-[#FFF4D6]',
  problem: 'border-[#8E1F1F] bg-[#FBE4E4] text-[#8E1F1F] ring-4 ring-[#FBE4E4]',
  todo: 'border-line-strong bg-white text-muted',
}

const TEXT: Record<StepState, string> = {
  done: 'text-[#22602D]',
  active: 'text-[#1D4F80]',
  waiting: 'text-[#7A5600]',
  problem: 'text-[#8E1F1F]',
  todo: 'text-muted',
}

const SYMBOL: Partial<Record<StepState, string>> = { done: '✓', problem: '!' }

/**
 * The order's journey from PO to delivery as a row of steps, shown beside the order number: green done, blue in
 * progress, amber waiting for someone, red a problem, grey still to come. A step scrolls to its section; below the
 * row, every open step says what it is waiting for.
 */
export function OrderJourney({ steps, waitingLabel }: { steps: JourneyStep[]; waitingLabel: string }) {
  const done = steps.filter((s) => s.state === 'done').length
  const open = steps.filter((s) => s.state !== 'done' && s.state !== 'todo')
  const go = (section?: string) => {
    if (section) document.getElementById(section)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }
  return (
    <nav aria-label="Order journey" className="min-w-0 flex-1 basis-[640px]">
      <div className="mb-2 flex items-baseline justify-between gap-3 text-xs">
        <span className="font-semibold uppercase tracking-wide text-head">Order journey</span>
        <span className="text-muted">
          {done} of {steps.length} steps done
        </span>
      </div>
      <ol className="flex">
        {steps.map((s, index) => (
          <li key={s.key} className="relative flex min-w-0 flex-1 flex-col items-center">
            {index > 0 && (
              <span
                aria-hidden
                className={`absolute right-1/2 top-[11px] h-0.5 w-full ${steps[index - 1].state === 'done' ? 'bg-[#22602D]' : 'bg-line-strong'}`}
              />
            )}
            <button
              type="button"
              onClick={() => go(s.section)}
              title={s.detail ? `${s.label}: ${s.detail}` : s.label}
              aria-label={`${s.label}: ${stateName(s.state, waitingLabel)}${s.detail ? `. ${s.detail}` : ''}`}
              className="group relative z-10 flex w-full flex-col items-center gap-1 rounded-md px-0.5 focus-visible:outline-2 focus-visible:outline-ink"
            >
              <span className={`flex h-6 w-6 items-center justify-center rounded-full border-2 text-[11px] font-bold ${DOT[s.state]}`}>
                {SYMBOL[s.state] ?? index + 1}
              </span>
              <span className={`text-center text-[11px] leading-tight group-hover:underline ${TEXT[s.state]} ${s.state === 'todo' ? '' : 'font-semibold'}`}>
                {s.label}
              </span>
            </button>
          </li>
        ))}
      </ol>
      {open.length > 0 && (
        <ul className="mt-3 flex flex-col gap-1 text-xs">
          {open.map((s) => (
            <li key={s.key} className="flex items-start gap-2">
              <span aria-hidden className={`mt-1 h-2 w-2 shrink-0 rounded-full border ${DOT[s.state]} ring-0`} />
              <button type="button" className="text-left hover:underline" onClick={() => go(s.section)}>
                <span className={`font-semibold ${TEXT[s.state]}`}>{s.label}</span>
                <span className="text-muted"> · {stateName(s.state, waitingLabel)}</span>
                {s.detail && <span className="text-body"> · {s.detail}</span>}
              </button>
            </li>
          ))}
        </ul>
      )}
    </nav>
  )
}

function stateName(state: StepState, waitingLabel: string): string {
  switch (state) {
    case 'done':
      return 'done'
    case 'active':
      return 'in progress'
    case 'waiting':
      return waitingLabel
    case 'problem':
      return 'needs attention'
    default:
      return 'to come'
  }
}

const FROM_CONFIRMED = 1
const FROM_VENDOR_PO = 3

/** The back-office journey: loads the same queries as the order's sections, so both stay in step. */
export function StaffOrderJourney({ order }: { order: StaffJourneyInput['order'] & { id: string } }) {
  const orderId = order.id
  const rank = rankOf(order.status)
  const live = order.status !== 'CANCELLED'
  const quality = useQuery({
    queryKey: ['order-quality', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/quality', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_CONFIRMED,
  })
  const payments = useQuery({
    queryKey: ['order-payments', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/payments', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_CONFIRMED,
  })
  const production = useQuery({
    queryKey: ['order-production', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/production', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_VENDOR_PO,
  })
  const dispatch = useQuery({
    queryKey: ['order-dispatch', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/orders/{orderId}/dispatch', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_VENDOR_PO,
  })
  const steps = staffJourney({
    order,
    quality: quality.data,
    production: production.data,
    payments: payments.data?.position,
    dispatch: dispatch.data,
  })
  return <OrderJourney steps={steps} waitingLabel="waiting for the client or vendor" />
}

/** The client's journey: the client's own views only, so no vendor, cost or partner appears. */
export function ClientOrderJourney({ order }: { order: ClientJourneyInput['order'] & { id: string } }) {
  const orderId = order.id
  const live = order.status !== 'CANCELLED'
  const rank = rankOf(order.status)
  const quality = useQuery({
    queryKey: ['my-order-quality', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/quality', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_CONFIRMED,
  })
  const payments = useQuery({
    queryKey: ['my-order-payments', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/payments', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_CONFIRMED,
  })
  const tracking = useQuery({
    queryKey: ['my-order-tracking', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/tracking', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_VENDOR_PO,
  })
  const dispatch = useQuery({
    queryKey: ['my-order-dispatch', orderId],
    queryFn: async () => unwrap(await api.GET('/api/v1/my-orders/{orderId}/dispatch', { params: { path: { orderId } } })),
    enabled: live && rank >= FROM_VENDOR_PO,
  })
  const steps = clientJourney({
    order,
    quality: quality.data,
    tracking: tracking.data,
    payments: payments.data?.position,
    dispatch: dispatch.data,
  })
  return <OrderJourney steps={steps} waitingLabel="waiting for you" />
}
