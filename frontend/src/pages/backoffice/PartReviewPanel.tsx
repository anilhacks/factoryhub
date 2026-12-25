import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { FEASIBILITY, type RfqDetail, type RfqPart } from '../../lib/rfqs'
import { formatDateTime } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'

type ReviewInput = Schemas['PartReviewInput']

/**
 * The engineer's review of each part (ST-16.1): feasibility, DFM notes, the skills a vendor needs and the
 * description vendors read instead of the customer's part name, number and notes. Staff only.
 */
export function PartReviewPanel({ rfq, onChange }: { rfq: RfqDetail; onChange: (detail: RfqDetail) => void }) {
  const [editing, setEditing] = useState<string | null>(null)
  const skills = useQuery({
    queryKey: ['rfq-skill-tags'],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/skill-tags')),
    staleTime: 5 * 60_000,
  })
  const parts = rfq.parts.filter((part) => !part.removed)
  const skillName = (code: string) => skills.data?.find((skill) => skill.code === code)?.name ?? code

  return (
    <div className="card flex flex-col gap-4">
      <div>
        <h2 className="section-title">Engineering review</h2>
        <p className="mt-1 text-xs text-muted">
          Feasibility and DFM notes per part, for factoryHub only. Vendors see the description you write here, never the client&apos;s part
          name, number or notes. Parts marked not feasible are not sent to vendors.
        </p>
      </div>
      {rfq.reviewMissing.length > 0 && <MissingList title="Before vendors can be invited" items={rfq.reviewMissing} />}
      {parts.map((part) =>
        editing === part.id ? (
          <ReviewForm
            key={part.id}
            rfq={rfq}
            part={part}
            skills={skills.data ?? []}
            onDone={(detail) => {
              onChange(detail)
              setEditing(null)
            }}
            onCancel={() => setEditing(null)}
          />
        ) : (
          <div key={part.id} className="flex flex-wrap items-start justify-between gap-3 rounded-lg border border-line p-4">
            <div className="min-w-0 flex-1">
              <p className="text-sm font-semibold">
                {part.label} {part.current.name} <span className="font-normal text-muted">rev {part.current.revision}</span>
              </p>
              {part.review ? (
                <div className="mt-1 flex flex-col gap-1 text-sm">
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusChip label={FEASIBILITY[part.review.feasibility]?.label ?? part.review.feasibility} tone={FEASIBILITY[part.review.feasibility]?.tone ?? 'neutral'} />
                    {!part.review.current && <StatusChip label={`Reviewed rev ${part.review.revision}: review again`} tone="warning" />}
                  </div>
                  {part.review.vendorDescription && (
                    <p>
                      <span className="text-muted">For vendors:</span> {part.review.vendorDescription}
                    </p>
                  )}
                  {part.review.requiredSkills.length > 0 && (
                    <p>
                      <span className="text-muted">Skills:</span> {part.review.requiredSkills.map(skillName).join(', ')}
                    </p>
                  )}
                  {part.review.dfmNotes && (
                    <p className="whitespace-pre-wrap">
                      <span className="text-muted">DFM notes:</span> {part.review.dfmNotes}
                    </p>
                  )}
                  <p className="text-xs text-muted">
                    {part.review.reviewedByName ?? 'Reviewed'} · {formatDateTime(part.review.reviewedAt)}
                  </p>
                </div>
              ) : (
                <p className="mt-1 text-sm text-muted">Not reviewed yet.</p>
              )}
            </div>
            {rfq.canReview && (
              <Button variant="secondary" className="h-9 min-h-9" onClick={() => setEditing(part.id)}>
                {part.review ? 'Edit review' : 'Review'}
              </Button>
            )}
          </div>
        ),
      )}
    </div>
  )
}

function ReviewForm({
  rfq,
  part,
  skills,
  onDone,
  onCancel,
}: {
  rfq: RfqDetail
  part: RfqPart
  skills: Schemas['RfqSkillChoice'][]
  onDone: (detail: RfqDetail) => void
  onCancel: () => void
}) {
  const [review, setReview] = useState<ReviewInput>({
    feasibility: part.review?.feasibility ?? 'FEASIBLE',
    dfmNotes: part.review?.dfmNotes ?? '',
    requiredSkills: part.review?.requiredSkills ?? [],
    vendorDescription: part.review?.vendorDescription ?? '',
  })
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/rfqs/{id}/parts/{partId}/review', {
          params: { path: { id: rfq.id, partId: part.id } },
          body: {
            ...review,
            dfmNotes: review.dfmNotes?.trim() || undefined,
            vendorDescription: review.vendorDescription?.trim() || undefined,
          },
        }),
      ),
    onSuccess: onDone,
  })
  const toggle = (code: string) =>
    setReview((current) => ({
      ...current,
      requiredSkills: current.requiredSkills.includes(code)
        ? current.requiredSkills.filter((item) => item !== code)
        : [...current.requiredSkills, code],
    }))
  const quotable = review.feasibility !== 'NOT_FEASIBLE'

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4">
      <p className="text-sm font-semibold">
        Review {part.label} {part.current.name} (revision {part.current.revision})
      </p>
      <label className="block text-[13px] font-semibold text-label">
        Feasibility
        <select
          className={`${inputClass} w-72`}
          value={review.feasibility}
          onChange={(event) => setReview({ ...review, feasibility: event.target.value })}
        >
          {Object.entries(FEASIBILITY).map(([value, meta]) => (
            <option key={value} value={value}>
              {meta.label}
            </option>
          ))}
        </select>
      </label>
      {quotable && (
        <>
          <label className="block text-[13px] font-semibold text-label">
            Description for vendors
            <span className="block text-xs font-normal text-muted">
              What vendors read about the part. Leave out the client&apos;s name, part number and anything else that identifies them.
            </span>
            <textarea
              className={`${inputClass} h-20 py-2`}
              maxLength={2000}
              value={review.vendorDescription ?? ''}
              onChange={(event) => setReview({ ...review, vendorDescription: event.target.value })}
            />
          </label>
          <fieldset>
            <legend className="text-[13px] font-semibold text-label">Skills a vendor needs</legend>
            <div className="mt-1 flex flex-wrap gap-3">
              {skills.map((skill) => (
                <label key={skill.code} className="flex min-h-touch items-center gap-2 text-sm">
                  <input type="checkbox" checked={review.requiredSkills.includes(skill.code)} onChange={() => toggle(skill.code)} />
                  {skill.name}
                </label>
              ))}
            </div>
          </fieldset>
        </>
      )}
      <label className="block text-[13px] font-semibold text-label">
        DFM notes (factoryHub only)
        <textarea
          className={`${inputClass} h-20 py-2`}
          maxLength={4000}
          value={review.dfmNotes ?? ''}
          onChange={(event) => setReview({ ...review, dfmNotes: event.target.value })}
        />
      </label>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button variant="dark" className="h-9 min-h-9" disabled={save.isPending} onClick={() => save.mutate()}>
          Save review
        </Button>
        <Button variant="secondary" className="h-9 min-h-9" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </div>
  )
}
