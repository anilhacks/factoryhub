import { useEffect, useState } from 'react'
import { inputClass } from './Field'

/** How long typing must pause before the list is searched. */
const DEBOUNCE_MS = 300

type SearchBoxProps = {
  /** The search in force, as kept in the page address. */
  value: string
  onSearch: (text: string) => void
  label: string
  placeholder: string
  className?: string
}

/**
 * Free-text search over a back-office list (FR-SR-01). Searches once typing pauses; Escape clears.
 */
export function SearchBox({ value, onSearch, label, placeholder, className = '' }: SearchBoxProps) {
  const [text, setText] = useState(value)
  useEffect(() => {
    if (text.trim() === value) return
    const timer = setTimeout(() => onSearch(text.trim()), DEBOUNCE_MS)
    return () => clearTimeout(timer)
  }, [text, value, onSearch])

  return (
    <label className={`block text-[13px] font-semibold text-label ${className}`}>
      {label}
      <input
        type="search"
        role="searchbox"
        className={inputClass}
        value={text}
        placeholder={placeholder}
        maxLength={100}
        autoComplete="off"
        spellCheck={false}
        onChange={(event) => setText(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === 'Escape' && text) {
            event.preventDefault()
            setText('')
            onSearch('')
          }
        }}
      />
    </label>
  )
}
