import { useQuery } from '@tanstack/react-query'
import { api, unwrap, type Schemas } from './api/client'
import type { Tone } from './statuses'

export type Account = Schemas['AccountView']
export type AgreementView = Schemas['AgreementView']
export type Process = Schemas['NeedsProfileView']['processes'][number]

export const PROCESSES: { value: Process; label: string }[] = [
  { value: 'CNC', label: 'CNC machining' },
  { value: 'VMC', label: 'VMC' },
  { value: 'TURNING', label: 'Turning' },
  { value: 'HEAVY_FABRICATION', label: 'Heavy fabrication' },
  { value: 'CUTTING', label: 'Cutting' },
  { value: 'TOOLING', label: 'Tooling' },
  { value: 'OTHER', label: 'Other' },
]

export function processLabel(value: Process): string {
  return PROCESSES.find((process) => process.value === value)?.label ?? value
}

export const PAYMENT_TERMS: { value: 'ADVANCE' | 'MILESTONE'; label: string; description: string }[] = [
  {
    value: 'ADVANCE',
    label: 'Advance payment',
    description: 'Pay the order value before production starts.',
  },
  {
    value: 'MILESTONE',
    label: 'Milestone payments',
    description: 'Pay in parts as the order reaches agreed stages (for example on order, before dispatch).',
  },
]

export function paymentTermsLabel(value?: string | null): string {
  return PAYMENT_TERMS.find((terms) => terms.value === value)?.label ?? 'Not chosen yet'
}

export function agreementStatus(agreement: AgreementView): { label: string; tone: Tone } {
  switch (agreement.status) {
    case 'SENT':
      return { label: 'Waiting for signature', tone: 'warning' }
    case 'SIGNED':
      return { label: 'Signed, being checked', tone: 'info' }
    case 'VERIFIED':
      return agreement.inForce ? { label: 'In force', tone: 'success' } : { label: 'Verified', tone: 'teal' }
    case 'REJECTED':
      return { label: 'Signed copy not accepted', tone: 'danger' }
    case 'SUPERSEDED':
      return { label: 'Replaced by renewal', tone: 'neutral' }
    case 'EXPIRED':
      return { label: 'Expired', tone: 'danger' }
  }
}

/** Agreements worth showing: the current revision of each kind plus the one still in force during a renewal. */
export function visibleAgreements(agreements: AgreementView[]): AgreementView[] {
  return agreements.filter((agreement) => agreement.current || agreement.inForce)
}

export const ACCOUNT_KEY = ['my-account']

/** The signed-in customer's account (ST-08.5). */
export function useMyAccount() {
  return useQuery({
    queryKey: ACCOUNT_KEY,
    queryFn: async () => unwrap(await api.GET('/api/v1/customers/me/account')),
  })
}
