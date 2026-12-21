import type { ReactNode } from 'react'
import { LogoLockup, LogoMark, Wordmark } from '../../components/brand/Logo'

const POINTS = [
  'Qualified vendors, quality checked at every hold point.',
  'Your drawings go to vendors by factoryHub Ref No. only.',
  'One place for RFQs, orders, inspections and dispatch.',
]

function CheckIcon() {
  return (
    <span className="flex size-5 flex-none items-center justify-center rounded-full bg-cream" aria-hidden="true">
      <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="#02343F" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round">
        <path d="M5 12.5l4.5 4.5L19 7.5" />
      </svg>
    </span>
  )
}

/**
 * Sign-in, registration and password pages: a teal brand panel beside the form on wide screens
 * (colours and type from the UI mock), the form alone on phones.
 */
export function AuthLayout({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  return (
    <div className="flex min-h-screen">
      <aside className="hidden w-[500px] flex-none flex-col justify-between bg-ink p-10 text-white lg:flex">
        <LogoLockup width={170} />
        <div>
          <h2 className="font-display leading-tight font-bold">
            <span className="block whitespace-nowrap text-[30px]">Managed manufacturing</span>
            <span className="mt-1 block whitespace-nowrap text-xl text-on-ink-muted">from drawing to delivery</span>
          </h2>
          <ul className="mt-8 space-y-3 text-sm">
            {POINTS.map((point) => (
              <li key={point} className="flex items-center gap-2.5 whitespace-nowrap">
                <CheckIcon />
                {point}
              </li>
            ))}
          </ul>
        </div>
        <div className="rounded-[10px] bg-ink-soft p-3.5 text-xs leading-relaxed">
          Customers and vendors never see each other&apos;s identity.
        </div>
      </aside>
      <main className="flex flex-1 items-start justify-center px-4 py-10 lg:items-center">
        <div className="w-full max-w-[440px]">
          <div className="mb-6 flex items-center gap-2.5 lg:hidden">
            <LogoMark size={40} tile />
            <Wordmark className="text-xl text-ink" />
          </div>
          <h1 className="page-title">{title}</h1>
          {subtitle && <div className="page-sub">{subtitle}</div>}
          <div className="card mt-6 space-y-4 p-6">{children}</div>
        </div>
      </main>
    </div>
  )
}
