import { useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { useSession } from '../../auth/session'
import { LogoMark, Wordmark } from '../brand/Logo'
import { Button } from '../ui/Button'
import { Icon, type IconName } from './icons'

export interface NavItem {
  to: string
  label: string
  icon: IconName
  /** Shown only to users holding one of these roles; everyone in the portal when absent. */
  roles?: string[]
}

/** "FACTORY_HUB_SUPER_ADMIN" -> "Super admin" for the header. */
function roleLabel(code: string | undefined): string {
  if (!code) return ''
  const words = code.replace(/^(FACTORY_HUB|CUSTOMER|VENDOR)_/, '').toLowerCase().replace(/_/g, ' ')
  return words.charAt(0).toUpperCase() + words.slice(1)
}

function initials(name: string | undefined): string {
  const parts = (name ?? '').trim().split(/\s+/).filter(Boolean)
  return ((parts[0]?.[0] ?? '') + (parts[1]?.[0] ?? '')).toUpperCase() || 'FH'
}

/**
 * Shared shell for the three portals, following the UI mock: teal sidebar with the factoryHub mark,
 * portal name, menu and a reminder note; white top bar with the signed-in user. On phones the
 * menu folds behind a button.
 */
export function PortalLayout({ portalName, nav, sideNote }: { portalName: string; nav: NavItem[]; sideNote: string }) {
  const { session, signOut } = useSession()
  const [menuOpen, setMenuOpen] = useState(false)
  const items = nav.filter((item) => !item.roles || item.roles.some((role) => session?.roles.includes(role)))
  const name = session?.displayName ?? session?.email ?? ''

  return (
    <div className="flex min-h-screen flex-col md:flex-row">
      <aside className="flex flex-col gap-5 bg-ink px-3.5 py-4 md:w-[248px] md:flex-none md:py-5">
        <div className="flex items-center justify-between gap-2.5 px-1.5">
          <div className="flex items-center gap-2.5">
            <LogoMark size={46} />
            <div>
              <Wordmark className="block text-lg text-white" />
              <div className="text-[11px] tracking-[0.04em] text-on-ink-muted">{portalName}</div>
            </div>
          </div>
          <button
            type="button"
            className="flex h-11 items-center rounded-lg border border-white/30 px-3 text-sm text-white md:hidden"
            aria-expanded={menuOpen}
            aria-controls="main-nav"
            onClick={() => setMenuOpen((open) => !open)}
          >
            Menu
          </button>
        </div>
        <nav id="main-nav" aria-label="Main" className={`${menuOpen ? 'flex' : 'hidden'} flex-col gap-0.5 md:flex`}>
          {items.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end
              onClick={() => setMenuOpen(false)}
              className={({ isActive }) =>
                `flex min-h-touch items-center gap-3 rounded-lg px-3.5 text-sm no-underline ${
                  isActive ? 'bg-cream font-semibold text-ink hover:text-ink' : 'text-white hover:bg-ink-soft hover:text-white'
                }`
              }
            >
              <Icon name={item.icon} />
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="mt-auto hidden rounded-[10px] bg-ink-soft p-3.5 text-xs leading-relaxed text-white md:block">
          {sideNote}
        </div>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex flex-wrap items-center justify-end gap-3.5 border-b border-line bg-white px-4 py-3 md:px-8">
          <div className="flex items-center gap-2.5">
            <div className="flex size-10 items-center justify-center rounded-full bg-ink text-sm font-semibold text-white">
              {initials(name)}
            </div>
            <div className="text-[13px] leading-tight">
              <div className="font-semibold">{name}</div>
              <div className="text-muted">{roleLabel(session?.roles[0])}</div>
            </div>
          </div>
          <Button variant="secondary" onClick={() => void signOut()}>
            Sign out
          </Button>
        </header>
        <main className="w-full max-w-[1240px] px-4 pb-12 pt-7 md:px-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
