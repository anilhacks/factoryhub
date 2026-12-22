/** What is still missing before a submission or a decision; nothing shown when the list is empty. */
export function MissingList({ items, title = 'Still needed' }: { items: readonly string[]; title?: string }) {
  if (items.length === 0) {
    return <p className="text-sm text-[#22602D]">Everything needed is in place.</p>
  }
  return (
    <div className="rounded-lg border border-[#F1DFA6] bg-[#FFF4D6] px-4 py-3">
      <p className="text-[13px] font-semibold text-[#7A5600]">{title}</p>
      <ul className="mt-1 list-disc pl-5 text-sm text-[#5C4300]">
        {items.map((item) => (
          <li key={item}>{item}</li>
        ))}
      </ul>
    </div>
  )
}
