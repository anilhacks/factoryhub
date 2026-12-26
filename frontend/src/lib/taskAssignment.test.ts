import { describe, expect, it } from 'vitest'
import { patternOf } from './taskAssignment'

describe('patternOf', () => {
  it('turns a number example into its rule pattern', () => {
    expect(patternOf('LEAD-ENQ-000001')).toBe('LEAD-ENQ-*')
    expect(patternOf('EFG-REF-2026-00004')).toBe('EFG-REF-*')
    expect(patternOf('ORD-000001')).toBe('ORD-*')
  })
})
