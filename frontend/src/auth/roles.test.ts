import { describe, expect, it } from 'vitest'
import { audienceOf, portalFor } from './roles'

describe('portalFor', () => {
  it('sends customer roles to the customer portal', () => {
    expect(portalFor(['CUSTOMER_SUPER_ADMIN'])).toBe('customer')
  })

  it('sends vendor roles to the vendor portal', () => {
    expect(portalFor(['VENDOR_ADMIN'])).toBe('vendor')
  })

  it('sends factoryHub staff and external partners to the back office', () => {
    expect(portalFor(['FACTORY_HUB_ADMIN', 'FACTORY_HUB_FINANCE'])).toBe('backoffice')
    expect(portalFor(['TPIA_INSPECTOR'])).toBe('backoffice')
  })

  it('gives no portal for unknown roles', () => {
    expect(portalFor(['SOMETHING_ELSE'])).toBeUndefined()
    expect(audienceOf('SOMETHING_ELSE')).toBeUndefined()
  })
})
