// Role codes from the static catalogue (backend/src/main/resources/roles.yml, requirements section 2).
// The backend is the authority; the front end uses these only to pick a portal and hide menus.

export const Audience = {
  FactoryHub: 'FACTORY_HUB',
  Customer: 'CUSTOMER',
  Vendor: 'VENDOR',
  External: 'EXTERNAL',
} as const
export type Audience = (typeof Audience)[keyof typeof Audience]

export type Portal = 'customer' | 'vendor' | 'backoffice'

/** Audience of a role code, from its prefix. Unknown codes return undefined. */
export function audienceOf(roleCode: string): Audience | undefined {
  if (roleCode.startsWith('FACTORY_HUB_')) return Audience.FactoryHub
  if (roleCode.startsWith('CUSTOMER_')) return Audience.Customer
  if (roleCode.startsWith('VENDOR_')) return Audience.Vendor
  if (roleCode === 'TPIA_INSPECTOR' || roleCode === 'LOGISTICS_PARTNER') return Audience.External
  return undefined
}

/**
 * The portal a user lands in. Customer and vendor users hold roles of one audience only;
 * factoryHub staff and external partners (assigned jobs only) use the back office.
 */
export function portalFor(roles: readonly string[]): Portal | undefined {
  const audiences = new Set(roles.map(audienceOf))
  if (audiences.has(Audience.Customer)) return 'customer'
  if (audiences.has(Audience.Vendor)) return 'vendor'
  if (audiences.has(Audience.FactoryHub) || audiences.has(Audience.External)) return 'backoffice'
  return undefined
}
