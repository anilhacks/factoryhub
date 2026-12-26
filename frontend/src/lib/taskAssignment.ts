/** Record number prefix of a number format's example: LEAD-ENQ-000001 → LEAD-ENQ-*, EFG-REF-2026-00004 → EFG-REF-* (D-73). */
export function patternOf(example: string): string {
  return example.replace(/\d.*$/, '*')
}
