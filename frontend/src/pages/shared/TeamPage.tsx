import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { mobileSchema } from '../../auth/validation'
import { Button } from '../../components/ui/Button'
import { Field, FormError, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'

type Member = Schemas['TeamMemberView']

const statusTone = { INVITED: 'info', PENDING_VERIFICATION: 'warning', ACTIVE: 'success', DEACTIVATED: 'neutral' } as const
const statusLabel = { INVITED: 'Invited', PENDING_VERIFICATION: 'Verifying', ACTIVE: 'Active', DEACTIVATED: 'Deactivated' } as const

const schema = z.object({
  displayName: z.string().trim().min(2, 'Enter the name'),
  email: z.string().trim().email('Enter an email address'),
  mobile: z.union([z.literal(''), mobileSchema]),
  role: z.string().min(1, 'Choose a role'),
})
type FormValues = z.infer<typeof schema>

/** Customer and vendor admins add, change and deactivate users of their own company (ST-01.4). */
export function TeamPage() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const members = useQuery({ queryKey: ['team'], queryFn: async () => unwrap(await api.GET('/api/v1/team')) })
  const roles = useQuery({ queryKey: ['team-roles'], queryFn: async () => unwrap(await api.GET('/api/v1/team/roles')) })
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['team'] })

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { mobile: '', role: '' } })
  const invite = useMutation({
    mutationFn: async (values: FormValues) =>
      unwrap(await api.POST('/api/v1/team', { body: { ...values, mobile: values.mobile || undefined } })),
    onSuccess: (member) => {
      setNotice(`${member.email} has been sent a link to set a password.`)
      reset()
      void refresh()
    },
  })
  const action = useMutation({
    mutationFn: async ({ member, kind, role }: { member: Member; kind: 'deactivate' | 'reactivate' | 'resend-link' | 'role'; role?: string }) => {
      const options = { params: { path: { id: member.id } } }
      if (kind === 'role') return unwrap(await api.PUT('/api/v1/team/{id}/role', { ...options, body: { role: role! } }))
      if (kind === 'deactivate') return unwrap(await api.POST('/api/v1/team/{id}/deactivate', options))
      if (kind === 'reactivate') return unwrap(await api.POST('/api/v1/team/{id}/reactivate', options))
      return unwrap(await api.POST('/api/v1/team/{id}/resend-link', options))
    },
    onSuccess: (member, { kind }) => {
      setNotice(
        kind === 'resend-link'
          ? `New set-up link sent to ${member.email}.`
          : kind === 'role'
            ? `${member.displayName} is now ${member.roleName ?? member.role}. Their open sessions have ended.`
            : `${member.displayName} is now ${statusLabel[member.status].toLowerCase()}.`,
      )
      void refresh()
    },
  })
  const assignable = roles.data ?? []

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Team</h1>
        <p className="page-sub">People from your company who use factoryHub. New users get an emailed link to set a password.</p>
      </div>

      {assignable.length > 0 && (
        <form className="card grid gap-4 md:grid-cols-4" onSubmit={handleSubmit((values) => invite.mutate(values))} noValidate>
          <h2 className="section-title md:col-span-4">Add a user</h2>
          <Field label="Name" error={errors.displayName?.message} {...register('displayName')} />
          <Field label="Email" type="email" error={errors.email?.message} {...register('email')} />
          <Field label="Mobile (optional)" type="tel" error={errors.mobile?.message} {...register('mobile')} />
          <label className="block text-[13px] font-semibold text-label">
            Role
            <select className={inputClass} {...register('role')}>
              <option value="">Choose…</option>
              {assignable.map((role) => (
                <option key={role.code} value={role.code}>
                  {role.name}
                </option>
              ))}
            </select>
            {errors.role && <span className="mt-1 block text-xs font-medium text-[#8E1F1F]">{errors.role.message}</span>}
          </label>
          <div className="space-y-3 md:col-span-4">
            <FormError message={invite.error ? errorMessage(invite.error) : null} />
            <Button type="submit" disabled={invite.isPending}>
              + Send invitation
            </Button>
          </div>
        </form>
      )}

      <Notice message={notice} />
      <FormError message={action.error ? errorMessage(action.error) : null} />

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Users</h2>
        </div>
        {members.isPending && <p className="px-5 pb-4 text-sm text-muted">Loading users…</p>}
        {members.isError && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(members.error)} />
          </div>
        )}
        {members.data && (
          <table className="data-table min-w-[760px]">
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Role</th>
                <th scope="col">Status</th>
                <th scope="col">
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {members.data.map((member) => {
                const canEdit = assignable.some((role) => role.code === member.role)
                return (
                  <tr key={member.id}>
                    <td>
                      <div className="font-semibold">{member.displayName}</div>
                      <div className="text-xs text-muted">{member.email}</div>
                    </td>
                    <td>
                      {canEdit ? (
                        <select
                          aria-label={`Role of ${member.displayName}`}
                          className={`${inputClass} mt-0 h-9 min-h-9 w-auto`}
                          value={member.role ?? ''}
                          disabled={action.isPending}
                          onChange={(event) => action.mutate({ member, kind: 'role', role: event.target.value })}
                        >
                          {assignable.map((role) => (
                            <option key={role.code} value={role.code}>
                              {role.name}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <span className="text-sm">{member.roleName ?? member.role}</span>
                      )}
                    </td>
                    <td>
                      <StatusChip label={statusLabel[member.status]} tone={statusTone[member.status]} />
                    </td>
                    <td>
                      {canEdit && (
                        <div className="flex justify-end gap-2">
                          {member.status === 'INVITED' && (
                            <Button
                              variant="secondary"
                              className="h-8 min-h-8 px-3"
                              disabled={action.isPending}
                              onClick={() => action.mutate({ member, kind: 'resend-link' })}
                            >
                              Resend link
                            </Button>
                          )}
                          <Button
                            variant="secondary"
                            className="h-8 min-h-8 px-3"
                            disabled={action.isPending}
                            onClick={() =>
                              action.mutate({ member, kind: member.status === 'DEACTIVATED' ? 'reactivate' : 'deactivate' })
                            }
                          >
                            {member.status === 'DEACTIVATED' ? 'Reactivate' : 'Deactivate'}
                          </Button>
                        </div>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )
}
