import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { downloadFile } from '../../lib/upload'
import { formatDateTime } from '../../lib/statuses'

type Detail = Schemas['TemplateDetail']

/**
 * Document templates (ST-03.4, D-32): plain text with {{field}} merge fields, saved as numbered versions.
 * Agreements already generated keep the version they were made from.
 */
export function TemplatesSettings() {
  const templates = useQuery({
    queryKey: ['templates'],
    queryFn: async () => unwrap(await api.GET('/api/v1/settings/templates')),
  })
  const [code, setCode] = useState<string | null>(null)
  if (templates.isPending) return <p className="text-sm text-muted">Loading templates…</p>
  if (templates.isError) return <FormError message={errorMessage(templates.error)} />
  const selected = code ?? templates.data[0]?.code ?? null

  return (
    <div className="grid gap-6 lg:grid-cols-[260px_1fr]">
      <nav aria-label="Templates" className="card flex flex-col gap-1 self-start p-2">
        {templates.data.map((template) => (
          <button
            key={template.code}
            type="button"
            aria-current={template.code === selected ? 'true' : undefined}
            className={`rounded-lg px-3 py-2 text-left text-sm ${
              template.code === selected ? 'bg-cream font-semibold text-ink' : 'text-body hover:bg-page'
            }`}
            onClick={() => setCode(template.code)}
          >
            {template.name}
            <span className="block text-xs text-muted">version {template.currentVersion}</span>
          </button>
        ))}
      </nav>
      {selected && <TemplateEditor key={selected} code={selected} />}
    </div>
  )
}

function TemplateEditor({ code }: { code: string }) {
  const queryClient = useQueryClient()
  const [version, setVersion] = useState<number | null>(null)
  const [body, setBody] = useState<string | null>(null)
  const [note, setNote] = useState('')
  const [notice, setNotice] = useState<string | null>(null)
  const detail = useQuery({
    queryKey: ['template', code, version],
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/settings/templates/{code}', {
          params: { path: { code }, query: version ? { version } : {} },
        }),
      ),
  })
  const save = useMutation({
    mutationFn: async (text: string) =>
      unwrap(await api.PUT('/api/v1/settings/templates/{code}', { params: { path: { code } }, body: { body: text, changeNote: note || undefined } })),
    onSuccess: (data: Detail) => {
      queryClient.setQueryData(['template', code, null], data)
      void queryClient.invalidateQueries({ queryKey: ['templates'] })
      setVersion(null)
      setBody(null)
      setNote('')
      setNotice(`Saved as version ${data.currentVersion}. New agreements use it from now on.`)
    },
  })
  const preview = useMutation({
    mutationFn: async (text: string) => {
      const file = unwrap(await api.POST('/api/v1/settings/templates/{code}/preview', { params: { path: { code } }, body: { body: text } }))
      await downloadFile(file.id)
    },
  })

  if (detail.isPending) return <p className="text-sm text-muted">Loading template…</p>
  if (detail.isError) return <FormError message={errorMessage(detail.error)} />
  const data = detail.data
  const viewingOld = data.shownVersion !== data.currentVersion
  const text = body ?? data.body
  const changed = body !== null && body !== data.body

  return (
    <div className="flex flex-col gap-6">
      <div className="card flex flex-col gap-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="section-title">{data.name}</h2>
            {data.description && <p className="mt-1 text-xs text-muted">{data.description}</p>}
          </div>
          <span className="text-xs text-muted">
            {viewingOld ? `Showing version ${data.shownVersion} (current is ${data.currentVersion})` : `Version ${data.currentVersion}`}
          </span>
        </div>
        <Notice message={notice} />
        <label className="block text-[13px] font-semibold text-label">
          Text
          <span className="block text-xs font-normal text-muted">
            One paragraph per line. Start a line with “# ” for the title, “## ” for a heading, “- ” for a bullet.
          </span>
          <textarea
            className={`${inputClass} h-[420px] py-2 font-mono text-[13px] leading-5`}
            value={text}
            spellCheck
            onChange={(event) => setBody(event.target.value)}
          />
        </label>
        <div>
          <div className="text-[13px] font-semibold text-label">Merge fields</div>
          <div className="mt-1.5 flex flex-wrap gap-1.5">
            {data.mergeFields.map((field) => (
              <button
                key={field}
                type="button"
                className="rounded-md border border-line-strong bg-page px-2 py-1 font-mono text-xs text-ink hover:bg-cream"
                title="Copy to clipboard"
                onClick={() => void navigator.clipboard?.writeText(`{{${field}}}`)}
              >
                {`{{${field}}}`}
              </button>
            ))}
          </div>
        </div>
        <label className="block text-[13px] font-semibold text-label">
          What changed
          <input className={inputClass} value={note} maxLength={300} onChange={(event) => setNote(event.target.value)} />
        </label>
        <FormError message={save.error ? errorMessage(save.error) : preview.error ? errorMessage(preview.error) : null} />
        <div className="flex flex-wrap gap-2">
          <Button disabled={save.isPending || (!changed && !viewingOld)} onClick={() => save.mutate(text)}>
            {viewingOld && !changed ? `Restore version ${data.shownVersion}` : 'Save as new version'}
          </Button>
          <Button variant="secondary" disabled={preview.isPending} onClick={() => preview.mutate(text)}>
            {preview.isPending ? 'Preparing PDF…' : 'Preview PDF'}
          </Button>
          {changed && (
            <Button variant="secondary" onClick={() => setBody(null)}>
              Discard changes
            </Button>
          )}
        </div>
      </div>

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Versions</h2>
        </div>
        <table className="data-table min-w-[640px]">
          <thead>
            <tr>
              <th scope="col">Version</th>
              <th scope="col">What changed</th>
              <th scope="col">Saved</th>
              <th scope="col">
                <span className="sr-only">Open</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {data.versions.map((entry) => (
              <tr key={entry.version}>
                <td className="font-semibold">
                  {entry.version}
                  {entry.version === data.currentVersion && <span className="ml-1 text-xs font-normal text-muted">(current)</span>}
                </td>
                <td>{entry.changeNote || '—'}</td>
                <td className="text-sm">
                  {formatDateTime(entry.createdAt)}
                  {entry.createdByName ? ` · ${entry.createdByName}` : ''}
                </td>
                <td className="text-right">
                  {entry.version !== data.shownVersion && (
                    <button
                      type="button"
                      className="link-button"
                      onClick={() => {
                        setBody(null)
                        setVersion(entry.version === data.currentVersion ? null : entry.version)
                      }}
                    >
                      Show
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
