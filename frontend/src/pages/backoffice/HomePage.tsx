import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { ListCard, ListRow, StatTile } from '../../components/ui/Dashboard'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, unwrap } from '../../lib/api/client'
import { ACTIVE_ORDER_STATUSES, ORDER_STATUSES, orderStatusTone, todayInIndia } from '../../lib/orders'
import { ACTIVE_QUOTATION_STATES, ACTIVE_RFQ_STATUSES, QUOTATION_FILTERS, QUOTATION_STATES, RFQ_STATUSES, rfqStatusTone } from '../../lib/rfqs'
import { formatDate, type Tone } from '../../lib/statuses'

/**
 * The back-office home (ST-26.5, phase 1 part): headline KPIs (open tasks, open RFQs, active orders, inspections
 * today, dispatch on hold), counts of enquiries, quotations and orders by status, the onboarding pipeline of
 * customers and vendors, and the production stages due. Each block comes from the module's own list, so a person
 * sees only what their roles allow; blocks they may not see are left out.
 */
export function BackOfficeHomePage() {
  const tasks = useQuery({
    queryKey: ['tasks', 'open'],
    queryFn: async () => unwrap(await api.GET('/api/v1/tasks', { params: { query: { view: 'open' } } })),
    retry: false,
  })
  const rfqs = useQuery({ queryKey: ['rfqs', 'home'], queryFn: async () => unwrap(await api.GET('/api/v1/rfqs')), retry: false })
  const quotations = useQuery({
    queryKey: ['quotations', 'home'],
    queryFn: async () => unwrap(await api.GET('/api/v1/quotations')),
    retry: false,
  })
  const orders = useQuery({ queryKey: ['orders', 'home'], queryFn: async () => unwrap(await api.GET('/api/v1/orders')), retry: false })
  const due = useQuery({
    queryKey: ['production-due'],
    queryFn: async () => unwrap(await api.GET('/api/v1/production/due', { params: { query: { days: 7 } } })),
    retry: false,
  })
  const inspections = useQuery({
    queryKey: ['inspections', 'home'],
    queryFn: async () => unwrap(await api.GET('/api/v1/inspections', { params: { query: { all: false } } })),
    retry: false,
  })
  const dispatches = useQuery({ queryKey: ['dispatches', 'home'], queryFn: async () => unwrap(await api.GET('/api/v1/dispatches')), retry: false })
  const customers = useQuery({
    queryKey: ['customers', 'home'],
    queryFn: async () => unwrap(await api.GET('/api/v1/customers')),
    retry: false,
  })
  const vendors = useQuery({ queryKey: ['vendors', 'home'], queryFn: async () => unwrap(await api.GET('/api/v1/vendors')), retry: false })

  const openTasks = tasks.data ?? []
  const overdue = openTasks.filter((task) => task.overdue).length
  const stages = due.data ?? []
  const openRfqs = (rfqs.data ?? []).filter((rfq) => ACTIVE_RFQ_STATUSES.includes(rfq.status))
  const awaitingQuotes = openRfqs.filter((rfq) => rfq.status === 'SENT_TO_VENDORS').length
  const activeOrders = (orders.data ?? []).filter((order) => ACTIVE_ORDER_STATUSES.includes(order.status))
  const lateOrders = new Set(stages.filter((stage) => stage.late).map((stage) => stage.orderId)).size
  const today = todayInIndia()
  const inspectionsToday = (inspections.data ?? []).filter((row) => row.status === 'SCHEDULED' && row.scheduledOn === today)
  const atHub = inspectionsToday.filter((row) => row.location === 'HUB').length
  // Held: with the vendors, not yet booked, and some dispatch gate (quality, payment, clearance) still open.
  const onHold = (dispatches.data ?? []).filter((row) => row.orderStatus === 'IN_PRODUCTION' && !row.shipmentStatus && !row.ready)
  const heldFor = (word: string) => onHold.filter((row) => row.waitingFor.some((item) => item.toLowerCase().includes(word))).length
  const holdReasons = [
    { count: heldFor('payment'), label: 'payment pending' },
    { count: heldFor('inspection'), label: 'quality pending' },
    { count: heldFor('clearance'), label: 'client clearance pending' },
  ]
    .filter((reason) => reason.count > 0)
    .map((reason) => `${reason.count} ${reason.label}`)
  const readyToBook = (dispatches.data ?? []).filter((row) => row.ready && !row.shipmentStatus).length

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Dashboard</h1>
        <p className="page-sub">Your open tasks and where the work stands. Counts link to the filtered lists.</p>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
        {tasks.data && (
          <StatTile
            label="Open tasks"
            value={openTasks.length}
            to="/backoffice/tasks"
            hint={overdue ? `${overdue} overdue` : 'none overdue'}
            alert={overdue > 0}
          />
        )}
        {rfqs.data && (
          <StatTile label="Open RFQs" value={openRfqs.length} to="/backoffice/leads" hint={`${awaitingQuotes} awaiting vendor quotes`} />
        )}
        {orders.data && (
          <StatTile
            label="Active orders"
            value={activeOrders.length}
            to="/backoffice/orders"
            hint={due.data ? `${lateOrders} late on a stage` : undefined}
          />
        )}
        {inspections.data && (
          <StatTile
            label="Inspections today"
            value={inspectionsToday.length}
            to="/backoffice/inspections"
            hint={`${atHub} at the factoryHub Hub`}
          />
        )}
        {dispatches.data && (
          <StatTile
            label="Dispatch on hold"
            value={onHold.length}
            to="/backoffice/dispatch"
            hint={[...holdReasons, ...(readyToBook ? [`${readyToBook} ready to book`] : [])].join(' · ') || 'nothing held'}
            warn
          />
        )}
      </div>

      <div className="grid gap-6 lg:grid-cols-2 xl:grid-cols-4">
        {rfqs.data && (
          <CountCard
            title="Enquiries"
            more={{ to: '/backoffice/leads', label: 'Leads & RFQs' }}
            rows={ACTIVE_RFQ_STATUSES.map((status) => ({
              label: RFQ_STATUSES.find((option) => option.value === status)?.label ?? status,
              count: rfqs.data.filter((rfq) => rfq.status === status).length,
              to: `/backoffice/leads?status=${status}`,
              tone: rfqStatusTone(status),
            }))}
          />
        )}
        {quotations.data && (
          <CountCard
            title="Quotations"
            more={{ to: '/backoffice/quotations', label: 'Quotations' }}
            rows={[
              ...ACTIVE_QUOTATION_STATES.map((status) => ({
                label: QUOTATION_FILTERS.find((option) => option.value === status)?.label ?? status,
                count: quotations.data.filter((quotation) => quotation.status === status && !quotation.expired).length,
                to: `/backoffice/quotations?status=${status}`,
                tone: QUOTATION_STATES[status] ?? ('neutral' as Tone),
              })),
              {
                label: 'Expired',
                count: quotations.data.filter((quotation) => quotation.expired).length,
                to: '/backoffice/quotations?status=EXPIRED',
                tone: 'danger' as Tone,
              },
            ]}
          />
        )}
        {orders.data && (
          <CountCard
            title="Orders"
            more={{ to: '/backoffice/orders', label: 'Orders' }}
            rows={ACTIVE_ORDER_STATUSES.map((status) => ({
              label: ORDER_STATUSES.find((option) => option.value === status)?.label ?? status,
              count: orders.data.filter((order) => order.status === status).length,
              to: `/backoffice/orders?status=${status}`,
              tone: orderStatusTone(status),
            }))}
          />
        )}
        {(customers.data || vendors.data) && (
          <OnboardingCard
            groups={[
              ...(customers.data
                ? [
                    {
                      title: 'Customers',
                      rows: [
                        { label: 'KYC submitted', status: 'KYC_SUBMITTED' },
                        { label: 'Agreements pending', status: 'AGREEMENTS_PENDING' },
                        { label: 'Active verified partner', status: 'ACTIVE_VERIFIED_PARTNER' },
                      ].map((row) => ({
                        ...row,
                        count: customers.data.filter((customer) => customer.status === row.status).length,
                        to: `/backoffice/customers?status=${row.status}`,
                      })),
                    },
                  ]
                : []),
              ...(vendors.data
                ? [
                    {
                      title: 'Vendors',
                      rows: [
                        { label: 'Desk screening', status: 'APPLIED' },
                        { label: 'Technical audit', status: 'TECHNICAL_AUDIT' },
                        { label: 'Approved active vendor', status: 'APPROVED_ACTIVE_VENDOR' },
                      ].map((row) => ({
                        ...row,
                        count: vendors.data.filter((vendor) => vendor.status === row.status).length,
                        to: `/backoffice/vendors?status=${row.status}`,
                      })),
                    },
                  ]
                : []),
            ]}
          />
        )}
      </div>

      {due.data && (
        <ListCard title="Production stages due in 7 days or late" empty="Nothing due." count={stages.length}>
          {stages.slice(0, 10).map((stage) => (
            <ListRow
              key={stage.poNumber}
              to={`/backoffice/orders/${stage.orderId}`}
              title={`${stage.orderNumber ?? 'Order'} · ${stage.poNumber} · ${stage.stageName}`}
              sub={`${stage.vendorName} · planned ${formatDate(stage.plannedDate)}`}
              right={<StatusChip label={stage.late ? 'Late' : 'Due soon'} tone={stage.late ? 'danger' : 'info'} />}
            />
          ))}
        </ListCard>
      )}
    </section>
  )
}

function CountCard({
  title,
  more,
  rows,
}: {
  title: string
  more: { to: string; label: string }
  rows: { label: string; count: number; to: string; tone: Tone }[]
}) {
  return (
    <div className="card flex flex-col gap-3">
      <div className="flex items-center justify-between gap-2">
        <h2 className="section-title">{title}</h2>
        <Link to={more.to} className="link-button text-sm">
          {more.label}
        </Link>
      </div>
      <ul className="flex flex-col gap-1.5 text-sm">
        {rows.map((row) => (
          <li key={row.label}>
            <Link to={row.to} className="flex items-center justify-between gap-2 rounded-md px-2 py-1 hover:bg-page">
              <span>{row.label}</span>
              <StatusChip label={String(row.count)} tone={row.count > 0 ? row.tone : 'neutral'} />
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}

/** Where customers and vendors stand in onboarding: the steps waiting on factoryHub, and how many are live. */
function OnboardingCard({ groups }: { groups: { title: string; rows: { label: string; count: number; to: string }[] }[] }) {
  return (
    <div className="card flex flex-col gap-4">
      <h2 className="section-title">Onboarding</h2>
      {groups.map((group) => (
        <div key={group.title} className="flex flex-col gap-1">
          <h3 className="text-[13px] font-semibold text-head">{group.title}</h3>
          <ul className="flex flex-col divide-y divide-line text-sm">
            {group.rows.map((row) => (
              <li key={row.label}>
                <Link to={row.to} className="flex items-center justify-between gap-2 rounded-md px-1 py-1.5 hover:bg-page">
                  <span>{row.label}</span>
                  <span className="font-semibold tabular-nums">{row.count}</span>
                </Link>
              </li>
            ))}
          </ul>
        </div>
      ))}
    </div>
  )
}
