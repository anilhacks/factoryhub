import { forwardRef, type InputHTMLAttributes, type ReactNode } from 'react'

export const inputClass =
  'mt-1.5 block h-[42px] w-full rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body focus:border-ink focus:outline-2 focus:outline-ink/20 disabled:cursor-not-allowed disabled:bg-page disabled:text-muted'

/** A labelled input with its validation message. Pass register() props through. */
export const Field = forwardRef<
  HTMLInputElement,
  InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string; hint?: ReactNode }
>(function Field({ label, error, hint, className = '', ...input }, ref) {
  return (
    <label className="block text-[13px] font-semibold text-label">
      <span>{label}</span>
      <input
        ref={ref}
        className={`${inputClass} ${error ? 'border-[#8E1F1F]' : ''} ${className}`}
        aria-invalid={error ? true : undefined}
        {...input}
      />
      {hint && !error && <span className="mt-1 block text-xs font-normal text-muted">{hint}</span>}
      {error && <span className="mt-1 block text-xs font-medium text-[#8E1F1F]">{error}</span>}
    </label>
  )
})

export function FormError({ message }: { message?: string | null }) {
  if (!message) return null
  return (
    <p role="alert" className="rounded-lg border border-[#F3C9C9] bg-[#FBE4E4] px-3 py-2 text-sm text-[#8E1F1F]">
      {message}
    </p>
  )
}

/** Confirmation or information line after an action. */
export function Notice({ message }: { message?: string | null }) {
  if (!message) return null
  return (
    <p role="status" className="rounded-lg border border-ink/20 bg-cream px-3 py-2 text-sm text-ink">
      {message}
    </p>
  )
}

/** Radio or checkbox shown as a 44px tile. */
export const choiceClass =
  'flex min-h-touch cursor-pointer items-center gap-2 rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body has-[:checked]:border-ink has-[:checked]:bg-cream'

/** A read-only identifier (Customer ID, Vendor ID) laid out like a field, with a note until it is issued. */
export function IdField({ label, value, pending }: { label: string; value?: string | null; pending?: string }) {
  return (
    <div className="block text-[13px] font-semibold text-label">
      <span>{label}</span>
      <p className="mt-1.5 flex h-[42px] items-center rounded-lg border border-line bg-page px-3 font-mono text-sm font-normal text-body">
        {value ?? <span className="font-sans text-muted">{pending ?? 'Not issued yet'}</span>}
      </p>
    </div>
  )
}
