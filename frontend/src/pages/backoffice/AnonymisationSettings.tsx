import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { choiceClass, FormError, Notice } from '../../components/ui/Field'
import { api, errorMessage, unwrap } from '../../lib/api/client'

const KEY = ['settings', 'anonymisation']

/** Whether every release of anonymised drawings needs a second engineer's check (FR-CF-03, D-41). */
export function AnonymisationSettings() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const settings = useQuery({
    queryKey: KEY,
    queryFn: async () => unwrap(await api.GET('/api/v1/settings/anonymisation')),
  })
  const save = useMutation({
    mutationFn: async (secondCheckRequired: boolean) =>
      unwrap(await api.PUT('/api/v1/settings/anonymisation', { body: { secondCheckRequired } })),
    onSuccess: (data) => {
      queryClient.setQueryData(KEY, data)
      setNotice(data.secondCheckRequired ? 'Second check turned on.' : 'Second check turned off.')
    },
  })

  if (settings.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (settings.isError) return <FormError message={errorMessage(settings.error)} />
  const required = settings.data.secondCheckRequired

  return (
    <div className="card flex max-w-2xl flex-col gap-3">
      <h2 className="section-title">Second check of anonymised drawings</h2>
      <p className="text-sm text-body">
        When on, the engineer who anonymises an RFQ&apos;s drawings cannot release them alone: another engineer checks the copies first.
        Turning it off lets the preparing engineer release on the checklist only. The change is logged.
      </p>
      <div role="radiogroup" aria-label="Second check" className="flex flex-col gap-2 md:flex-row">
        {[
          { value: true, label: 'Required (recommended)' },
          { value: false, label: 'Not required' },
        ].map((option) => (
          <label key={String(option.value)} className={choiceClass}>
            <input
              type="radio"
              name="second-check"
              checked={required === option.value}
              disabled={save.isPending}
              onChange={() => save.mutate(option.value)}
            />
            {option.label}
          </label>
        ))}
      </div>
      <Notice message={notice} />
      <FormError message={save.error ? errorMessage(save.error) : null} />
    </div>
  )
}
