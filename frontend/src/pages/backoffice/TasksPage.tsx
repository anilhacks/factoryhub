import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { useSession } from '../../auth/session'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { formatDateTime } from '../../lib/statuses'

const VIEWS = [
  { value: 'open', label: 'Open' },
  { value: 'mine', label: 'Mine' },
  { value: 'done', label: 'Done (30 days)' },
] as const
type View = (typeof VIEWS)[number]['value']
type Staff = Schemas['AssignableStaffView']

/** Roles holding task:assign (roles.yml): they assign tasks and keep the auto-assignment rules (D-73). */
const TASK_ASSIGNERS = ['FACTORY_HUB_SUPER_ADMIN', 'FACTORY_HUB_ADMIN']
const HOW: Record<string, string> = { RULE: 'Auto-assigned', ASSIGNED: 'Assigned by an admin' }

/** Work waiting for my roles (ST-02.3): take a task so others know you are on it; it closes when the record moves on. */
export function TasksPage() {
  const queryClient = useQueryClient()
  const [view, setView] = useState<View>('open')
  const { session } = useSession()
  const mayAssign = (session?.roles ?? []).some((role) => TASK_ASSIGNERS.includes(role))
  const staff = useQuery({
    queryKey: ['tasks', 'assignable-staff'],
    enabled: mayAssign,
    queryFn: async () => unwrap(await api.GET('/api/v1/tasks/assignable-staff')),
  })
  const assign = useMutation({
    mutationFn: async ({ id, userId }: { id: string; userId: string | null }) =>
      unwrap(await api.POST('/api/v1/tasks/{id}/assign', { params: { path: { id } }, body: { userId: userId ?? undefined } })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['tasks'] }),
  })
  const tasks = useQuery({
    queryKey: ['tasks', view],
    queryFn: async () => unwrap(await api.GET('/api/v1/tasks', { params: { query: { view } } })),
  })
  const change = useMutation({
    mutationFn: async ({ id, take }: { id: string; take: boolean }) =>
      take
        ? unwrap(await api.POST('/api/v1/tasks/{id}/take', { params: { path: { id } } }))
        : unwrap(await api.POST('/api/v1/tasks/{id}/release', { params: { path: { id } } })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['tasks'] }),
  })

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Tasks</h1>
        <p className="page-sub">
          Reviews waiting for your roles. Overdue tasks are escalated to admins.
          {mayAssign && ' You can assign any open task to someone whose roles cover it; rules in Settings → Task assignment do it automatically.'}
        </p>
      </div>
      <div role="tablist" aria-label="Task view" className="flex gap-2">
        {VIEWS.map((option) => (
          <button
            key={option.value}
            type="button"
            role="tab"
            aria-selected={view === option.value}
            className={`min-h-touch rounded-lg border px-4 text-sm font-semibold ${
              view === option.value ? 'border-ink bg-ink text-white' : 'border-line-strong bg-white text-body'
            }`}
            onClick={() => setView(option.value)}
          >
            {option.label}
          </button>
        ))}
      </div>
      <FormError message={change.error ? errorMessage(change.error) : assign.error ? errorMessage(assign.error) : null} />
      <div className="table-wrap">
        {tasks.isPending && <p className="p-5 text-sm text-muted">Loading tasks…</p>}
        {tasks.isError && (
          <div className="p-5">
            <FormError message={errorMessage(tasks.error)} />
          </div>
        )}
        {tasks.data && tasks.data.length === 0 && <p className="p-5 text-sm text-muted">Nothing here.</p>}
        {tasks.data && tasks.data.length > 0 && (
          <table className="data-table min-w-[880px]">
            <thead>
              <tr>
                <th scope="col">Task</th>
                <th scope="col">Record</th>
                <th scope="col">Due</th>
                <th scope="col">With</th>
                <th scope="col">
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {tasks.data.map((task) => (
                <tr key={task.id}>
                  <td>
                    <div className="font-semibold">{task.title}</div>
                    {task.outcome && <div className="text-xs text-muted">{task.outcome}</div>}
                  </td>
                  <td>
                    {task.link ? (
                      <Link className="text-ink underline-offset-2 hover:underline" to={task.link}>
                        {task.recordLabel}
                      </Link>
                    ) : (
                      task.recordLabel
                    )}
                  </td>
                  <td>
                    <div className="flex flex-wrap items-center gap-2">
                      {formatDateTime(task.status === 'OPEN' ? task.dueAt : task.closedAt)}
                      {task.overdue && <StatusChip label="Overdue" tone="danger" />}
                      {task.escalatedAt && <StatusChip label="Escalated" tone="orange" />}
                    </div>
                  </td>
                  <td>
                    {mayAssign && task.status === 'OPEN' && staff.data ? (
                      <AssigneePicker task={task} staff={staff.data} disabled={assign.isPending} onAssign={(userId) => assign.mutate({ id: task.id, userId })} />
                    ) : (
                      (task.assigneeName ?? <span className="text-muted">Nobody yet</span>)
                    )}
                    {task.assignedHow && HOW[task.assignedHow] && <div className="text-xs text-muted">{HOW[task.assignedHow]}</div>}
                  </td>
                  <td>
                    {task.status === 'OPEN' && (
                      <div className="flex justify-end">
                        {view === 'mine' ? (
                          <Button
                            variant="secondary"
                            className="h-8 min-h-8 px-3"
                            disabled={change.isPending}
                            onClick={() => change.mutate({ id: task.id, take: false })}
                          >
                            Release
                          </Button>
                        ) : (
                          !task.assigneeId && (
                            <Button
                              variant="secondary"
                              className="h-8 min-h-8 px-3"
                              disabled={change.isPending}
                              onClick={() => change.mutate({ id: task.id, take: true })}
                            >
                              Take
                            </Button>
                          )
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

/** Staff whose roles grant the task's permission; anyone else would not even see the task. */
function AssigneePicker({
  task,
  staff,
  disabled,
  onAssign,
}: {
  task: Schemas['TaskView']
  staff: Staff[]
  disabled: boolean
  onAssign: (userId: string | null) => void
}) {
  const eligible = staff.filter((member) => member.permissions.includes(task.permission))
  const current = task.assigneeId ?? ''
  const missing = task.assigneeId && !eligible.some((member) => member.userId === task.assigneeId)
  return (
    <select
      aria-label={`Assign ${task.title} – ${task.recordLabel}`}
      className={`${inputClass} h-8 min-h-8 w-[200px] py-0 text-sm`}
      value={current}
      disabled={disabled}
      onChange={(event) => onAssign(event.target.value || null)}
    >
      <option value="">Nobody yet</option>
      {missing && <option value={current}>{task.assigneeName ?? 'Unknown user'}</option>}
      {eligible.map((member) => (
        <option key={member.userId} value={member.userId}>
          {member.displayName}
        </option>
      ))}
    </select>
  )
}
