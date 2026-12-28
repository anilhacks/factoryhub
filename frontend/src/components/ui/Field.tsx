import { forwardRef, useState, type InputHTMLAttributes, type ReactNode } from 'react'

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

const EYE = 'M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6'
const EYE_OFF = 'M3 3l18 18M10.6 5.1A10 10 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-3.2 4.1M6.6 6.6C3.7 8.4 2 12 2 12s3.5 7 10 7c1.9 0 3.5-.5 4.9-1.3M9.9 9.9a3 3 0 0 0 4.2 4.2'

/** A password input with an eye button that shows or hides what was typed. Pass register() props through. */
export const PasswordField = forwardRef<
  HTMLInputElement,
  Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> & { label: string; error?: string; hint?: ReactNode }
>(function PasswordField({ label, error, hint, className = '', ...input }, ref) {
  const [visible, setVisible] = useState(false)
  return (
    <div className="block text-[13px] font-semibold text-label">
      <label htmlFor={input.id ?? input.name}>{label}</label>
      <div className="relative">
        <input
          ref={ref}
          id={input.id ?? input.name}
          type={visible ? 'text' : 'password'}
          className={`${inputClass} pr-11 ${error ? 'border-[#8E1F1F]' : ''} ${className}`}
          aria-invalid={error ? true : undefined}
          {...input}
        />
        <button
          type="button"
          onClick={() => setVisible((v) => !v)}
          aria-label={visible ? 'Hide password' : 'Show password'}
          aria-pressed={visible}
          title={visible ? 'Hide password' : 'Show password'}
          className="absolute inset-y-0 right-0 mt-1.5 flex w-11 items-center justify-center rounded-r-lg text-muted hover:text-ink focus-visible:outline-2 focus-visible:outline-ink/40"
        >
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d={visible ? EYE_OFF : EYE} />
          </svg>
        </button>
      </div>
      {hint && !error && <span className="mt-1 block text-xs font-normal text-muted">{hint}</span>}
      {error && <span className="mt-1 block text-xs font-medium text-[#8E1F1F]">{error}</span>}
    </div>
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
