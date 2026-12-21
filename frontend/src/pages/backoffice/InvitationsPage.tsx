import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { gstinSchema, mobileSchema } from '../../auth/validation'
import { Button } from '../../components/ui/Button'
import { Field, FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'

type Invitation = Schemas['InvitationView']

const statusTone = {
  SENT: 'info',
  OPENED: 'teal',
  REGISTERED: 'success',
  CANCELLED: 'neutral',
  EXPIRED: 'warning',
} as const

const statusLabel = {
  SENT: 'Sent',
  OPENED: 'Opened',
  REGISTERED: 'Registered',
  CANCELLED: 'Cancelled',
  EXPIRED: 'Expired',
} as const

const schema = z.object({
  audience: z.enum(['CUSTOMER', 'VENDOR']),
  companyName: z.string().trim().min(2, 'Enter the company name'),
  contactName: z.string().trim().min(2, 'Enter the contact name'),
  email: z.string().trim().email('Enter an email address'),
  mobile: z.union([z.literal(''), mobileSchema]),
  gstin: z.union([z.literal(''), gstinSchema]),
})
type FormValues = z.infer<typeof schema>

/** Invite customers and vendors to register (ST-01.7, FR-CO-01a, FR-VO-01a). */
export function InvitationsPage() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const invitations = useQuery({
    queryKey: ['invitations'],
    queryFn: async () => unwrap(await api.GET('/api/v1/invitations')),
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['invitations'] })

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { audience: 'CUSTOMER', mobile: '', gstin: '' },
  })
  const create = useMutation({
    mutationFn: async (values: FormValues) =>
      unwrap(
        await api.POST('/api/v1/invitations', {
          body: { ...values, mobile: values.mobile || undefined, gstin: values.gstin || undefined },
        }),
      ),
    onSuccess: (invitation) => {
      setNotice(
        `Invitation sent to ${invitation.email}.` +
          (invitation.possibleDuplicate ? ` Possible duplicate: ${invitation.possibleDuplicate}.` : ''),
      )
      reset()
      void refresh()
    },
  })
  const action = useMutation({
    mutationFn: async ({ id, kind }: { id: string; kind: 'resend' | 'cancel' }) =>
      unwrap(
        kind === 'resend'
          ? await api.POST('/api/v1/invitations/{id}/resend', { params: { path: { id } } })
          : await api.POST('/api/v1/invitations/{id}/cancel', { params: { path: { id } } }),
      ),
    onSuccess: (invitation, { kind }) => {
      setNotice(kind === 'resend' ? `New link sent to ${invitation.email}.` : `Invitation to ${invitation.email} cancelled.`)
      void refresh()
    },
  })

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Invitations</h1>
        <p className="page-sub">Invite customers and vendors to register. The link works once, for 7 days.</p>
      </div>

      <form className="card grid gap-4 md:grid-cols-3" onSubmit={handleSubmit((values) => create.mutate(values))} noValidate>
        <h2 className="section-title md:col-span-3">Send an invitation</h2>
        <label className="block text-[13px] font-semibold text-label">
          <span>Invite a</span>
          <select className={inputClass} {...register('audience')}>
            <option value="CUSTOMER">Customer</option>
            <option value="VENDOR">Vendor</option>
          </select>
        </label>
        <Field label="Company name" error={errors.companyName?.message} {...register('companyName')} />
        <Field label="Contact name" error={errors.contactName?.message} {...register('contactName')} />
        <Field label="Email" type="email" error={errors.email?.message} {...register('email')} />
        <Field label="Mobile (optional)" type="tel" error={errors.mobile?.message} {...register('mobile')} />
        <Field label="GSTIN (optional)" className="uppercase" error={errors.gstin?.message} {...register('gstin')} />
        <div className="space-y-3 md:col-span-3">
          <FormError message={create.error ? errorMessage(create.error) : null} />
          <Button type="submit" disabled={create.isPending}>
            + Send invitation
          </Button>
        </div>
      </form>

      <Notice message={notice} />
      <FormError message={action.error ? errorMessage(action.error) : null} />

      <div className="table-wrap">
        <div className="flex items-center justify-between px-5 py-4">
          <h2 className="section-title">Sent invitations</h2>
        </div>
        {invitations.isPending && <p className="px-5 pb-4 text-sm text-muted">Loading invitations…</p>}
        {invitations.isError && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(invitations.error)} />
          </div>
        )}
        {invitations.data && invitations.data.length === 0 && (
          <p className="px-5 pb-4 text-sm text-muted">No invitations yet.</p>
        )}
        {invitations.data && invitations.data.length > 0 && (
          <table className="data-table min-w-[760px]">
            <thead>
              <tr>
                <th scope="col">Company</th>
                <th scope="col">Contact</th>
                <th scope="col">Type</th>
                <th scope="col">Status</th>
                <th scope="col">Expires</th>
                <th scope="col">
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {invitations.data.map((invitation) => (
                <InvitationRow
                  key={invitation.id}
                  invitation={invitation}
                  busy={action.isPending}
                  onAction={(kind) => action.mutate({ id: invitation.id, kind })}
                />
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}

function InvitationRow({
  invitation,
  busy,
  onAction,
}: {
  invitation: Invitation
  busy: boolean
  onAction: (kind: 'resend' | 'cancel') => void
}) {
  const open = invitation.status === 'SENT' || invitation.status === 'OPENED' || invitation.status === 'EXPIRED'
  return (
    <tr>
      <td className="font-semibold">{invitation.companyName}</td>
      <td>
        {invitation.contactName}
        <div className="text-xs text-muted">{invitation.email}</div>
      </td>
      <td>{invitation.audience === 'VENDOR' ? 'Vendor' : 'Customer'}</td>
      <td>
        <StatusChip label={statusLabel[invitation.status]} tone={statusTone[invitation.status]} />
      </td>
      <td className="whitespace-nowrap">
        {invitation.status === 'REGISTERED' || invitation.status === 'CANCELLED'
          ? '—'
          : new Date(invitation.expiresAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' })}
      </td>
      <td>
        {open && (
          <div className="flex justify-end gap-2">
            <Button variant="secondary" className="min-h-8 h-8 px-3" disabled={busy} onClick={() => onAction('resend')}>
              Resend
            </Button>
            <Button variant="secondary" className="min-h-8 h-8 px-3" disabled={busy} onClick={() => onAction('cancel')}>
              Cancel
            </Button>
          </div>
        )}
      </td>
    </tr>
  )
}
