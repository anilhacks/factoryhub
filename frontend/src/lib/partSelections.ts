import { useQuery } from '@tanstack/react-query'
import { api, unwrap, type Schemas } from './api/client'

/** The configured part selections of RFQs (material, process …; FR-CO-10A, D-67). */
export type SelectionField = Schemas['PartChoiceFieldView']
export type SelectionOption = Schemas['PartChoiceOptionView']
export type PartSelectionInput = Schemas['PartChoiceInput']

export const OTHER = 'OTHER'

/** The configured part selections (material, process …; D-67), read once and kept for the session. */
export function usePartSelectionFields() {
  return useQuery({
    queryKey: ['rfq-part-selections'],
    queryFn: async () => unwrap(await api.GET('/api/v1/rfqs/part-selections')),
    staleTime: Infinity,
  })
}

export function levelName(field: SelectionField, index: number) {
  return field.levels[index] ?? `${field.label} level ${index + 1}`
}

/** A field's choice is complete when it reaches a last level, or Other with text. */
export function selectionComplete(field: SelectionField, selection: PartSelectionInput | undefined) {
  if (!selection || selection.codes.length === 0) return false
  let level: SelectionOption[] = field.options
  for (const code of selection.codes) {
    if (code === OTHER) return Boolean(selection.otherText?.trim())
    const option = level.find((candidate) => candidate.code === code)
    if (!option) return false
    level = option.children
  }
  return level.length === 0
}

