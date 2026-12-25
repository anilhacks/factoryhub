import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { ListCard, ListRow } from '../../components/ui/Dashboard'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, unwrap } from '../../lib/api/client'
import { ACTIVE_ORDER_STATUSES, ORDER_STATUSES, orderStatusTone } from '../../lib/orders'
import { ACTIVE_QUOTATION_STATES, ACTIVE_RFQ_STATUSES, QUOTATION_FILTERS, QUOTATION_STATES, RFQ_STATUSES, rfqStatusTone } from '../../lib/rfqs'
import { formatDate, formatDateTime, type Tone } from '../../lib/statuses'

/**
 * The back-office home (ST-26.5, phase 1 part): my open tasks, then counts of enquiries, quotations and orders by
 * status and the production stages due. Each block comes from the module's own list, so a person sees only what
 * their roles allow; blocks they may not see are left out.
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

  const openTasks = [...(tasks.data ?? [])].sort((a, b) => Number(b.overdue) - Number(a.overdue) || a.dueAt.localeCompare(b.dueAt))
  const overdue = openTasks.filter((task) => task.overdue).length
  const stages = due.data ?? []

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Dashboard</h1>
        <p className="page-sub">Your open tasks and where the work stands. Counts link to the filtered lists.</p>
      </div>

      <ListCard
        title={`Open tasks${openTasks.length ? ` (${openTasks.length}${overdue ? `, ${overdue} overdue` : ''})` : ''}`}
        empty="No open tasks for your roles."
        count={openTasks.length}
        more={{ to: '/backoffice/tasks', label: 'All tasks' }}
      >
        {openTasks.slice(0, 8).map((task) => (
          <ListRow
            key={task.id}
            to={task.link ?? '/backoffice/tasks'}
            title={task.title}
            sub={`${task.recordLabel} · due ${formatDateTime(task.dueAt)}${task.assigneeName ? ` · ${task.assigneeName}` : ''}`}
            right={<StatusChip label={task.overdue ? 'Overdue' : 'Open'} tone={task.overdue ? 'danger' : 'info'} />}
          />
        ))}
      </ListCard>

      <div className="grid gap-6 lg:grid-cols-3">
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
