import type { ButtonHTMLAttributes } from 'react'

/**
 * Buttons from the UI mock: primary is cream with a teal outline (main action on a screen),
 * secondary is white, dark is solid teal (selected or emphasised).
 */
type Variant = 'primary' | 'secondary' | 'dark'

const styles: Record<Variant, string> = {
  primary: 'bg-cream border-ink text-ink hover:bg-[#e8e4b8]',
  secondary: 'bg-white border-line-strong text-ink hover:bg-page',
  dark: 'bg-ink border-ink text-white hover:bg-ink-hover',
}

export function Button({
  variant = 'primary',
  className = '',
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return (
    <button
      className={`inline-flex min-h-touch cursor-pointer items-center justify-center whitespace-nowrap rounded-lg border px-4 text-[13px] font-semibold disabled:cursor-not-allowed disabled:opacity-50 ${styles[variant]} ${className}`}
      {...props}
    />
  )
}
