import { inputClass } from '../../components/ui/Field'
import {
  levelName,
  OTHER,
  selectionComplete,
  type PartSelectionInput,
  type SelectionField,
  type SelectionOption,
} from '../../lib/partSelections'

/**
 * One row of dropdowns per configured field: level 1 first, the next level appearing once a choice has one, and
 * "Other (specify)" with a text box where the field allows it.
 */
export function PartSelectionFields({
  fields,
  value,
  onChange,
}: {
  fields: SelectionField[]
  value: PartSelectionInput[]
  onChange: (value: PartSelectionInput[]) => void
}) {
  const update = (key: string, next: PartSelectionInput | null) => {
    const rest = value.filter((item) => item.key !== key)
    onChange(next && next.codes.length > 0 ? [...rest, next] : rest)
  }
  return (
    <div className="flex flex-col gap-3">
      {fields.map((field) => {
        const selection = value.find((item) => item.key === field.key)
        const codes = selection?.codes ?? []
        // The option lists shown: level 1, then the children of each chosen option.
        const levels: SelectionOption[][] = [field.options]
        for (const code of codes) {
          if (code === OTHER) break
          const option = levels[levels.length - 1].find((candidate) => candidate.code === code)
          if (!option || option.children.length === 0) break
          levels.push(option.children)
        }
        const other = codes[codes.length - 1] === OTHER
        return (
          <fieldset key={field.key} className="flex flex-col gap-1">
            <legend className="text-[13px] font-semibold text-label">
              {field.label}
              {field.required ? '' : <span className="font-normal text-muted"> (optional)</span>}
            </legend>
            <div className="flex flex-wrap items-end gap-3">
              {levels.map((options, index) => (
                <label key={index} className="block text-xs text-muted">
                  {levelName(field, index)}
                  <select
                    aria-label={`${field.label}: ${levelName(field, index)}`}
                    className={`${inputClass} w-48`}
                    value={codes[index] ?? ''}
                    onChange={(event) => {
                      const code = event.target.value
                      const next = code ? [...codes.slice(0, index), code] : codes.slice(0, index)
                      update(field.key, { key: field.key, codes: next, otherText: code === OTHER ? selection?.otherText : undefined })
                    }}
                  >
                    <option value="">Choose…</option>
                    {options.map((option) => (
                      <option key={option.code} value={option.code}>
                        {option.label}
                      </option>
                    ))}
                    {field.allowOther && <option value={OTHER}>Other (specify)</option>}
                  </select>
                </label>
              ))}
              {other && (
                <label className="block text-xs text-muted">
                  Specify
                  <input
                    aria-label={`${field.label}: specify`}
                    className={`${inputClass} w-56`}
                    maxLength={200}
                    value={selection?.otherText ?? ''}
                    onChange={(event) => update(field.key, { key: field.key, codes, otherText: event.target.value })}
                  />
                </label>
              )}
            </div>
            {codes.length > 0 && !selectionComplete(field, selection) && (
              <p className="text-xs text-muted">
                {other ? 'Say what it is.' : `Choose down to ${levelName(field, levels.length - 1)}.`}
              </p>
            )}
          </fieldset>
        )
      })}
    </div>
  )
}
