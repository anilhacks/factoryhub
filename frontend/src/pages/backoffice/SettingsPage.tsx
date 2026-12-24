import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { AnonymisationSettings } from './AnonymisationSettings'
import { TemplatesSettings } from './TemplatesSettings'

/** One row of a settings list; skill tags have no description and only checklists have "mandatory". */
interface Entry {
  id: string
  code: string
  name: string
  description?: string | null
  mandatory?: boolean
  active: boolean
  sortOrder: number
}
interface EntryInput {
  name: string
  description?: string
  mandatory: boolean
  active: boolean
  sortOrder: number
}
interface ListApi {
  list: () => Promise<Entry[]>
  create: (input: EntryInput) => Promise<Entry>
  update: (id: string, input: EntryInput) => Promise<Entry>
}

const kycRequirements: ListApi = {
  list: async () => unwrap(await api.GET('/api/v1/settings/kyc-requirements')),
  create: async (body) => unwrap(await api.POST('/api/v1/settings/kyc-requirements', { body })),
  update: async (id, body) => unwrap(await api.PUT('/api/v1/settings/kyc-requirements/{id}', { params: { path: { id } }, body })),
}
const vendorDocuments: ListApi = {
  list: async () => unwrap(await api.GET('/api/v1/settings/vendor-document-requirements')),
  create: async (body) => unwrap(await api.POST('/api/v1/settings/vendor-document-requirements', { body })),
  update: async (entryId, body) =>
    unwrap(await api.PUT('/api/v1/settings/vendor-document-requirements/{entryId}', { params: { path: { entryId } }, body })),
}
const skillTags: ListApi = {
  list: async () => unwrap(await api.GET('/api/v1/settings/skill-tags')),
  create: async (body) => unwrap(await api.POST('/api/v1/settings/skill-tags', { body })),
  update: async (entryId, body) =>
    unwrap(await api.PUT('/api/v1/settings/skill-tags/{entryId}', { params: { path: { entryId } }, body })),
}
const tiers: ListApi = {
  list: async () => unwrap(await api.GET('/api/v1/settings/tiers')),
  create: async (body) => unwrap(await api.POST('/api/v1/settings/tiers', { body })),
  update: async (entryId, body) => unwrap(await api.PUT('/api/v1/settings/tiers/{entryId}', { params: { path: { entryId } }, body })),
}

function auditChecklist(kind: 'INFRASTRUCTURE' | 'QMS'): ListApi {
  const path = { params: { path: { kind } } }
  return {
    list: async () => unwrap(await api.GET('/api/v1/settings/audit-checklists/{kind}', path)),
    create: async (body) => unwrap(await api.POST('/api/v1/settings/audit-checklists/{kind}', { ...path, body })),
    update: async (entryId, body) =>
      unwrap(await api.PUT('/api/v1/settings/audit-checklists/{kind}/{entryId}', { params: { path: { kind, entryId } }, body })),
  }
}
const infrastructureChecklist = auditChecklist('INFRASTRUCTURE')
const qmsChecklist = auditChecklist('QMS')

const TABS = [
  { key: 'kyc', label: 'Customer KYC checklist' },
  { key: 'vendor-docs', label: 'Vendor documents' },
  { key: 'skills', label: 'Skill tags' },
  { key: 'tiers', label: 'Machining tiers' },
  { key: 'infrastructure', label: 'Infrastructure checklist' },
  { key: 'qms', label: 'QMS checklist' },
  { key: 'templates', label: 'Document templates' },
  { key: 'anonymisation', label: 'Anonymisation' },
  { key: 'workflows', label: 'Workflows' },
] as const
type Tab = (typeof TABS)[number]['key']

/** Lists admins maintain without a release (D-24, D-26), and the status machines for reference. */
export function SettingsPage() {
  const [tab, setTab] = useState<Tab>('kyc')
  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Settings</h1>
        <p className="page-sub">Checklists, lists and document templates used in onboarding. Retired entries stay on records that already use them.</p>
      </div>
      <div role="tablist" aria-label="Settings" className="flex flex-wrap gap-2">
        {TABS.map((option) => (
          <button
            key={option.key}
            type="button"
            role="tab"
            aria-selected={tab === option.key}
            className={`min-h-touch rounded-lg border px-4 text-sm font-semibold ${
              tab === option.key ? 'border-ink bg-ink text-white' : 'border-line-strong bg-white text-body'
            }`}
            onClick={() => setTab(option.key)}
          >
            {option.label}
          </button>
        ))}
      </div>
      {tab === 'kyc' && (
        <EntryList key="kyc" queryKey="kyc-requirements" source={kycRequirements} withMandatory withDescription
          hint="What customers upload for KYC. Changes apply to KYC not yet submitted." />
      )}
      {tab === 'vendor-docs' && (
        <EntryList key="vendor-docs" queryKey="vendor-document-requirements" source={vendorDocuments} withMandatory withDescription
          hint="What the vendor application asks for." />
      )}
      {tab === 'skills' && (
        <EntryList key="skills" queryKey="skill-tags" source={skillTags} hint="Core skills given to vendors at desk screening (FR-CO-04)." />
      )}
      {tab === 'tiers' && (
        <EntryList key="tiers" queryKey="tiers" source={tiers} withDescription
          hint="Machining tiers are still an open decision (O-09). Add them here once agreed." />
      )}
      {tab === 'infrastructure' && (
        <EntryList key="infrastructure" queryKey="audit-checklist-infrastructure" source={infrastructureChecklist} withDescription
          hint="Scored 0 to 5 on the site visit; the vendor passes at 60% of the maximum (D-35)." />
      )}
      {tab === 'qms' && (
        <EntryList key="qms" queryKey="audit-checklist-qms" source={qmsChecklist} withDescription
          hint="Scored 0 to 5 on the technical audit; the vendor passes at 60% of the maximum (D-35)." />
      )}
      {tab === 'templates' && <TemplatesSettings />}
      {tab === 'anonymisation' && <AnonymisationSettings />}
      {tab === 'workflows' && <Workflows />}
    </section>
  )
}

function EntryList({
  queryKey,
  source,
  withMandatory = false,
  withDescription = false,
  hint,
}: {
  queryKey: string
  source: ListApi
  withMandatory?: boolean
  withDescription?: boolean
  hint: string
}) {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState<string | 'new' | null>(null)
  const entries = useQuery({ queryKey: ['settings', queryKey], queryFn: source.list })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['settings', queryKey] })
  const toggle = useMutation({
    mutationFn: (entry: Entry) => source.update(entry.id, toInput(entry, { active: !entry.active })),
    onSuccess: refresh,
  })
  const current = entries.data?.find((entry) => entry.id === editing)
  const nextOrder = Math.max(0, ...(entries.data ?? []).map((entry) => entry.sortOrder)) + 10

  return (
    <div className="table-wrap">
      <div className="flex flex-wrap items-center justify-between gap-2 px-5 py-4">
        <p className="text-sm text-muted">{hint}</p>
        <Button variant="dark" className="h-9 min-h-9" onClick={() => setEditing('new')}>
          + Add
        </Button>
      </div>
      {editing && (
        <div className="px-5 pb-4">
          <EntryForm
            key={editing}
            initial={current}
            nextOrder={nextOrder}
            withMandatory={withMandatory}
            withDescription={withDescription}
            save={(input) => (current ? source.update(current.id, input) : source.create(input))}
            onDone={() => {
              setEditing(null)
              void refresh()
            }}
          />
        </div>
      )}
      {entries.isPending && <p className="px-5 pb-5 text-sm text-muted">Loading…</p>}
      {entries.isError && (
        <div className="px-5 pb-5">
          <FormError message={errorMessage(entries.error)} />
        </div>
      )}
      {entries.data && entries.data.length === 0 && <p className="px-5 pb-5 text-sm text-muted">Nothing set up yet.</p>}
      {entries.data && entries.data.length > 0 && (
        <table className="data-table min-w-[720px]">
          <thead>
            <tr>
              <th scope="col">Order</th>
              <th scope="col">Name</th>
              {withMandatory && <th scope="col">Required</th>}
              <th scope="col">Status</th>
              <th scope="col">
                <span className="sr-only">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {entries.data.map((entry) => (
              <tr key={entry.id}>
                <td className="text-xs text-muted">{entry.sortOrder}</td>
                <td>
                  <div className="font-semibold">{entry.name}</div>
                  <div className="text-xs text-muted">
                    <span className="font-mono">{entry.code}</span>
                    {entry.description && ` · ${entry.description}`}
                  </div>
                </td>
                {withMandatory && <td>{entry.mandatory ? 'Mandatory' : 'Optional'}</td>}
                <td>
                  <StatusChip label={entry.active ? 'In use' : 'Retired'} tone={entry.active ? 'success' : 'neutral'} />
                </td>
                <td>
                  <div className="flex justify-end gap-3">
                    <button type="button" className="link-button" onClick={() => setEditing(entry.id)}>
                      Edit
                    </button>
                    <button type="button" className="link-button" disabled={toggle.isPending} onClick={() => toggle.mutate(entry)}>
                      {entry.active ? 'Retire' : 'Bring back'}
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {toggle.error && (
        <div className="px-5 pb-4">
          <FormError message={errorMessage(toggle.error)} />
        </div>
      )}
    </div>
  )
}

function toInput(entry: Entry, change: Partial<EntryInput> = {}): EntryInput {
  return {
    name: entry.name,
    description: entry.description ?? undefined,
    mandatory: entry.mandatory ?? false,
    active: entry.active,
    sortOrder: entry.sortOrder,
    ...change,
  }
}

function EntryForm({
  initial,
  nextOrder,
  withMandatory,
  withDescription,
  save,
  onDone,
}: {
  initial?: Entry
  nextOrder: number
  withMandatory: boolean
  withDescription: boolean
  save: (input: EntryInput) => Promise<Entry>
  onDone: () => void
}) {
  const [name, setName] = useState(initial?.name ?? '')
  const [description, setDescription] = useState(initial?.description ?? '')
  const [mandatory, setMandatory] = useState(initial?.mandatory ?? true)
  const [sortOrder, setSortOrder] = useState(initial?.sortOrder ?? nextOrder)
  const submit = useMutation({
    mutationFn: () =>
      save({
        name: name.trim(),
        description: description.trim() || undefined,
        mandatory: withMandatory && mandatory,
        active: initial?.active ?? true,
        sortOrder,
      }),
    onSuccess: onDone,
  })
  return (
    <form
      className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4"
      onSubmit={(event) => {
        event.preventDefault()
        submit.mutate()
      }}
    >
      <div className="grid gap-3 md:grid-cols-[1fr_2fr_100px]">
        <label className="block text-[13px] font-semibold text-label">
          Name
          <input className={inputClass} value={name} required minLength={2} onChange={(event) => setName(event.target.value)} />
        </label>
        {withDescription ? (
          <label className="block text-[13px] font-semibold text-label">
            Description
            <input className={inputClass} value={description} onChange={(event) => setDescription(event.target.value)} />
          </label>
        ) : (
          <span />
        )}
        <label className="block text-[13px] font-semibold text-label">
          Order
          <input
            className={inputClass}
            type="number"
            value={sortOrder}
            onChange={(event) => setSortOrder(Number.parseInt(event.target.value, 10) || 0)}
          />
        </label>
      </div>
      {withMandatory && (
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={mandatory} onChange={(event) => setMandatory(event.target.checked)} /> Mandatory
        </label>
      )}
      <FormError message={submit.error ? errorMessage(submit.error) : null} />
      <div className="flex gap-2">
        <Button type="submit" variant="dark" className="h-9 min-h-9" disabled={submit.isPending || name.trim().length < 2}>
          Save
        </Button>
        <Button type="button" variant="secondary" className="h-9 min-h-9" onClick={onDone}>
          Cancel
        </Button>
      </div>
    </form>
  )
}

function Workflows() {
  const workflows = useQuery({ queryKey: ['workflows'], queryFn: async () => unwrap(await api.GET('/api/v1/workflows')) })
  if (workflows.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (workflows.isError) return <FormError message={errorMessage(workflows.error)} />
  return (
    <div className="flex flex-col gap-6">
      <p className="text-sm text-muted">Read-only. Status machines are defined in workflows.yml and change with a release.</p>
      {workflows.data.map((workflow) => {
        const statusName = (code: string) => workflow.statuses.find((status) => status.code === code)?.name ?? code
        return (
          <div key={workflow.code} className="table-wrap">
            <div className="px-5 py-4">
              <h2 className="section-title">{workflow.name}</h2>
              <div className="mt-2 flex flex-wrap gap-1">
                {workflow.statuses.map((status) => (
                  <StatusChip key={status.code} label={status.name} />
                ))}
              </div>
            </div>
            <table className="data-table min-w-[900px]">
              <thead>
                <tr>
                  <th scope="col">Action</th>
                  <th scope="col">From → to</th>
                  <th scope="col">By</th>
                  <th scope="col">Checks</th>
                  <th scope="col">Opens task</th>
                </tr>
              </thead>
              <tbody>
                {workflow.actions.map((action) => (
                  <tr key={action.code}>
                    <td>
                      <div className="font-semibold">{action.name}</div>
                      {action.reasonRequired && <div className="text-xs text-muted">Reason required</div>}
                    </td>
                    <td className="text-xs">
                      {action.from.map(statusName).join(', ')} → <strong>{statusName(action.to)}</strong>
                    </td>
                    <td className="text-xs">
                      {action.by.toLowerCase()}
                      {action.permission && <div className="font-mono text-muted">{action.permission}</div>}
                    </td>
                    <td className="font-mono text-xs">{action.gates.join(', ') || '—'}</td>
                    <td className="text-xs">
                      {action.opensTask ? (
                        <>
                          {action.opensTask.title}
                          <div className="text-muted">
                            due in {action.opensTask.dueInHours} h · escalates to {action.opensTask.escalateTo.join(', ')}
                          </div>
                        </>
                      ) : (
                        '—'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      })}
    </div>
  )
}
