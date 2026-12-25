import type { ReactNode } from 'react'
import { Link } from 'react-router'

/**
 * A count that links to the list behind it (ST-26.1, ST-26.2). `alert` turns it red when above zero (something is
 * wrong); `warn` colours only the number amber (something is held and needs following up).
 */
export function StatTile({
  label,
  value,
  to,
  hint,
  alert,
  warn,
}: {
  label: string
  value: number
  to: string
  hint?: string
  alert?: boolean
  warn?: boolean
}) {
  const tone = value > 0 && alert ? 'text-[#8E1F1F]' : value > 0 && warn ? 'text-[#B4530F]' : 'text-ink'
  return (
    <Link
      to={to}
      className={`card flex flex-col gap-1 transition-colors hover:border-ink ${alert && value > 0 ? 'border-[#F1C9C9] bg-[#FBE4E4]/40' : ''}`}
    >
      <span className="text-[13px] font-semibold text-label">{label}</span>
      <span className={`font-display text-3xl font-semibold ${tone}`}>{value}</span>
      {hint && <span className="text-xs text-muted">{hint}</span>}
    </Link>
  )
}

/** A short list with a heading, an empty message and an optional "see all" link. */
export function ListCard({
  title,
  empty,
  more,
  children,
  count,
}: {
  title: string
  empty: string
  more?: { to: string; label: string }
  children: ReactNode
  count: number
}) {
  return (
    <div className="card flex flex-col gap-3">
      <div className="flex items-center justify-between gap-2">
        <h2 className="section-title">{title}</h2>
        {more && (
          <Link to={more.to} className="link-button text-sm">
            {more.label}
          </Link>
        )}
      </div>
      {count === 0 ? <p className="text-sm text-muted">{empty}</p> : <ul className="flex flex-col divide-y divide-line">{children}</ul>}
    </div>
  )
}

/** One row of a ListCard: a link on the left, detail and a chip on the right. */
export function ListRow({ to, title, sub, right }: { to: string; title: string; sub?: string; right?: ReactNode }) {
  return (
    <li className="flex flex-wrap items-center justify-between gap-2 py-2.5 text-sm first:pt-0 last:pb-0">
      <div className="min-w-0">
        <Link to={to} className="font-semibold text-ink underline-offset-2 hover:underline">
          {title}
        </Link>
        {sub && <div className="text-xs text-muted">{sub}</div>}
      </div>
      {right}
    </li>
  )
}
