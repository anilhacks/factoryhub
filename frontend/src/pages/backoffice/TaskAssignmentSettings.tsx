import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { patternOf } from '../../lib/taskAssignment'

type Rule = Schemas['RuleView']
type Staff = Schemas['AssignableStaffView']

const KEY = ['settings', 'task-assignment-rules']

/** Rules that assign new tasks by record number (D-73). */
export function TaskAssignmentSettings() {
  const queryClient = useQueryClient()
  const rules = useQuery({ queryKey: KEY, queryFn: async () => unwrap(await api.GET('/api/v1/settings/task-assignment-rules')) })
  const staff = useQuery({
    queryKey: ['tasks', 'assignable-staff'],
    queryFn: async () => unwrap(await api.GET('/api/v1/tasks/assignable-staff')),
  })
  const formats = useQuery({
    queryKey: ['settings', 'number-formats'],
    queryFn: async () => unwrap(await api.GET('/api/v1/settings/number-formats')),
  })
  const [editing, setEditing] = useState<Rule | 'new' | null>(null)
  const remove = useMutation({
    mutationFn: async (id: string) => unwrap(await api.DELETE('/api/v1/settings/task-assignment-rules/{id}', { params: { path: { id } } })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: KEY }),
  })

  if (rules.isPending || staff.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (rules.isError) return <FormError message={errorMessage(rules.error)} />
  if (staff.isError) return <FormError message={errorMessage(staff.error)} />

  const suggestions = [...new Set((formats.data ?? []).map((format) => patternOf(format.example)))]

  return (
    <div className="flex flex-col gap-4">
      <div className="card flex flex-col gap-2">
        <h2 className="section-title">Task assignment</h2>
        <p className="text-sm text-body">
          When a task opens on a record whose number matches a rule, it goes to one of the rule’s people: the one with the fewest open tasks
          whose roles cover the task. A record keeps the same person from task to task while they are on the rule. If several rules match,
          the most specific wins (LEAD-ENQ-* before LEAD-*). Tasks with no matching rule stay open for anyone to take. Rules apply to new tasks;
          assign existing ones on the Tasks page.
        </p>
        <p className="text-xs text-muted">
          A customer’s number changes from LEAD-SGN- to EFG-CLT- when the account is activated, so add a rule for each if you want both covered.
          Vendor applicants get a number only on activation. RFQ tasks also carry the eFactory Ref No. once drawings are anonymised.
        </p>
      </div>

      <FormError message={remove.error ? errorMessage(remove.error) : null} />
      <div className="table-wrap">
        {rules.data.length === 0 ? (
          <p className="p-5 text-sm text-muted">No rules yet. Every task waits for someone to take it.</p>
        ) : (
          <table className="data-table min-w-[760px]">
            <thead>
              <tr>
                <th scope="col">Record number</th>
                <th scope="col">Assign to</th>
                <th scope="col">Status</th>
                <th scope="col">
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {rules.data.map((rule) => (
                <tr key={rule.id}>
                  <td>
                    <div className="font-mono font-semibold">{rule.pattern}</div>
                    {rule.description && <div className="text-xs text-muted">{rule.description}</div>}
                  </td>
                  <td>
                    <div className="flex flex-wrap gap-1">
                      {rule.assignees.map((person) => (
                        <StatusChip
                          key={person.userId}
                          label={person.active ? person.displayName : `${person.displayName} (inactive)`}
                          tone={person.active ? 'neutral' : 'danger'}
                        />
                      ))}
                    </div>
                  </td>
                  <td>{rule.active ? <StatusChip label="Active" tone="success" /> : <StatusChip label="Off" tone="neutral" />}</td>
                  <td>
                    <div className="flex justify-end gap-2">
                      <Button variant="secondary" className="h-8 min-h-8 px-3" onClick={() => setEditing(rule)}>
                        Edit
                      </Button>
                      <Button
                        variant="secondary"
                        className="h-8 min-h-8 px-3"
                        disabled={remove.isPending}
                        onClick={() => {
                          if (window.confirm(`Delete the rule for ${rule.pattern}? Tasks already assigned keep their person.`)) remove.mutate(rule.id)
                        }}
                      >
                        Delete
                      </Button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {editing ? (
        <RuleForm
          key={editing === 'new' ? 'new' : editing.id}
          rule={editing === 'new' ? null : editing}
          staff={staff.data}
          suggestions={suggestions}
          onDone={() => setEditing(null)}
        />
      ) : (
        <div>
          <Button variant="dark" className="h-9 min-h-9" onClick={() => setEditing('new')}>
            Add rule
          </Button>
        </div>
      )}
    </div>
  )
}

function RuleForm({
  rule,
  staff,
  suggestions,
  onDone,
}: {
  rule: Rule | null
  staff: Staff[]
  suggestions: string[]
  onDone: () => void
}) {
  const queryClient = useQueryClient()
  const [pattern, setPattern] = useState(rule?.pattern ?? '')
  const [description, setDescription] = useState(rule?.description ?? '')
  const [active, setActive] = useState(rule?.active ?? true)
  const [assignees, setAssignees] = useState<string[]>(rule?.assignees.map((person) => person.userId) ?? [])
  const [filter, setFilter] = useState('')
  const save = useMutation({
    mutationFn: async () => {
      const body = { pattern: pattern.trim(), description: description.trim() || undefined, active, assignees }
      return rule
        ? unwrap(await api.PUT('/api/v1/settings/task-assignment-rules/{id}', { params: { path: { id: rule.id } }, body }))
        : unwrap(await api.POST('/api/v1/settings/task-assignment-rules', { body }))
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: KEY })
      onDone()
    },
  })
  const toggle = (userId: string) =>
    setAssignees((current) => (current.includes(userId) ? current.filter((id) => id !== userId) : [...current, userId]))
  const shown = staff.filter((member) => member.displayName.toLowerCase().includes(filter.trim().toLowerCase()))
  // People on the rule who are no longer active staff stay listed so they can be removed.
  const gone = (rule?.assignees ?? []).filter((person) => assignees.includes(person.userId) && !staff.some((member) => member.userId === person.userId))

  return (
    <form
      className="card flex max-w-3xl flex-col gap-4"
      onSubmit={(event) => {
        event.preventDefault()
        save.mutate()
      }}
    >
      <h3 className="section-title">{rule ? `Edit rule ${rule.pattern}` : 'New rule'}</h3>
      <div className="grid gap-3 md:grid-cols-2">
        <label className="block text-[13px] font-semibold text-label">
          Record number
          <input
            className={`${inputClass} font-mono uppercase`}
            placeholder="LEAD-ENQ-*"
            value={pattern}
            maxLength={60}
            onChange={(event) => setPattern(event.target.value.toUpperCase())}
          />
          <span className="mt-1 block text-xs font-normal text-muted">Use * for the varying part.</span>
        </label>
        <label className="block text-[13px] font-semibold text-label">
          Note (optional)
          <input className={inputClass} placeholder="Sales enquiries" value={description} maxLength={200} onChange={(event) => setDescription(event.target.value)} />
        </label>
      </div>
      {suggestions.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
          Numbers in use:
          {suggestions.map((suggestion) => (
            <button
              key={suggestion}
              type="button"
              className="rounded-md border border-line-strong bg-white px-2 py-0.5 font-mono text-ink hover:bg-page"
              onClick={() => setPattern(suggestion)}
            >
              {suggestion}
            </button>
          ))}
        </div>
      )}

      <fieldset className="flex flex-col gap-2">
        <legend className="text-[13px] font-semibold text-label">Assign to ({assignees.length} chosen)</legend>
        <input className={inputClass} placeholder="Find staff…" value={filter} onChange={(event) => setFilter(event.target.value)} aria-label="Find staff" />
        <div className="grid max-h-64 gap-1 overflow-y-auto rounded-lg border border-line p-2 sm:grid-cols-2">
          {gone.map((person) => (
            <label key={person.userId} className="flex items-center gap-2 text-sm text-[#8E1F1F]">
              <input type="checkbox" checked onChange={() => toggle(person.userId)} />
              {person.displayName} (no longer active)
            </label>
          ))}
          {shown.map((member) => (
            <label key={member.userId} className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={assignees.includes(member.userId)} onChange={() => toggle(member.userId)} />
              {member.displayName}
            </label>
          ))}
          {shown.length === 0 && <p className="text-sm text-muted">No staff match.</p>}
        </div>
        <p className="text-xs text-muted">Each task goes only to the chosen people whose roles cover it, so one rule can name people from several teams.</p>
      </fieldset>

      <label className="flex items-center gap-2 text-sm">
        <input type="checkbox" checked={active} onChange={(event) => setActive(event.target.checked)} />
        Active
      </label>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={save.isPending || !pattern.trim() || assignees.length === 0}>
          Save rule
        </Button>
        <Button type="button" variant="secondary" className="h-9 min-h-9" onClick={onDone}>
          Cancel
        </Button>
      </div>
    </form>
  )
}
