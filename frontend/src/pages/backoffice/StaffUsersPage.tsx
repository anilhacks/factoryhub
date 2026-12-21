import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { mobileSchema } from '../../auth/validation'
import { Button } from '../../components/ui/Button'
import { choiceClass, Field, FormError, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'

type StaffUser = Schemas['StaffUserView']
type Role = Schemas['RoleView']

const statusTone = {
  INVITED: 'info',
  PENDING_VERIFICATION: 'warning',
  ACTIVE: 'success',
  DEACTIVATED: 'neutral',
} as const

const statusLabel = {
  INVITED: 'Invited',
  PENDING_VERIFICATION: 'Verifying',
  ACTIVE: 'Active',
  DEACTIVATED: 'Deactivated',
} as const

const schema = z.object({
  displayName: z.string().trim().min(2, 'Enter the name'),
  email: z.string().trim().email('Enter an email address'),
  mobile: z.union([z.literal(''), mobileSchema]),
  roles: z.array(z.string()).min(1, 'Choose at least one role'),
})
type FormValues = z.infer<typeof schema>

/** factoryHub staff accounts (ST-01.8): create, change roles, deactivate. */
export function StaffUsersPage() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const [editing, setEditing] = useState<string | null>(null)
  const users = useQuery({
    queryKey: ['staff-users'],
    queryFn: async () => unwrap(await api.GET('/api/v1/staff-users')),
  })
  const roles = useQuery({
    queryKey: ['roles'],
    queryFn: async () => unwrap(await api.GET('/api/v1/roles')),
  })
  const staffRoles = (roles.data ?? []).filter((role) => role.audience === 'FACTORY_HUB' && role.grantable)
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['staff-users'] })

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { mobile: '', roles: [] } })
  const create = useMutation({
    mutationFn: async (values: FormValues) =>
      unwrap(await api.POST('/api/v1/staff-users', { body: { ...values, mobile: values.mobile || undefined } })),
    onSuccess: (user) => {
      setNotice(`Account created. ${user.email} has been sent a link to set a password.`)
      reset()
      void refresh()
    },
  })
  const action = useMutation({
    mutationFn: async ({ id, kind }: { id: string; kind: 'deactivate' | 'reactivate' | 'resend-link' }) => {
      const options = { params: { path: { id } } }
      if (kind === 'deactivate') return unwrap(await api.POST('/api/v1/staff-users/{id}/deactivate', options))
      if (kind === 'reactivate') return unwrap(await api.POST('/api/v1/staff-users/{id}/reactivate', options))
      return unwrap(await api.POST('/api/v1/staff-users/{id}/resend-link', options))
    },
    onSuccess: (user, { kind }) => {
      setNotice(
        kind === 'resend-link' ? `New set-up link sent to ${user.email}.` : `${user.displayName} is now ${user.status.toLowerCase()}.`,
      )
      void refresh()
    },
  })

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="page-title">Staff users</h1>
        <p className="page-sub">
          New users get an emailed link to set a password. Admin and finance roles must use an authenticator app.
        </p>
      </div>

      <form className="card grid gap-4 md:grid-cols-3" onSubmit={handleSubmit((values) => create.mutate(values))} noValidate>
        <h2 className="section-title md:col-span-3">Add a staff user</h2>
        <Field label="Name" error={errors.displayName?.message} {...register('displayName')} />
        <Field label="Email" type="email" error={errors.email?.message} {...register('email')} />
        <Field label="Mobile (optional)" type="tel" error={errors.mobile?.message} {...register('mobile')} />
        <fieldset className="md:col-span-3">
          <legend className="text-[13px] font-semibold text-label">Roles</legend>
          <div className="mt-1.5 flex flex-wrap gap-2">
            {staffRoles.map((role) => (
              <label key={role.code} className={choiceClass}>
                <input type="checkbox" value={role.code} {...register('roles')} /> {role.name}
              </label>
            ))}
          </div>
          {errors.roles && <span className="mt-1 block text-xs font-medium text-[#8E1F1F]">{errors.roles.message}</span>}
        </fieldset>
        <div className="space-y-3 md:col-span-3">
          <FormError message={create.error ? errorMessage(create.error) : null} />
          <Button type="submit" disabled={create.isPending}>
            + Create account
          </Button>
        </div>
      </form>

      <Notice message={notice} />
      <FormError message={action.error ? errorMessage(action.error) : null} />

      {editing && users.data && (
        <RoleEditor
          key={editing}
          user={users.data.find((user) => user.id === editing)!}
          roles={staffRoles}
          onDone={(message) => {
            setEditing(null)
            if (message) setNotice(message)
            void refresh()
          }}
        />
      )}

      <div className="table-wrap">
        <div className="flex items-center justify-between px-5 py-4">
          <h2 className="section-title">factoryHub staff</h2>
        </div>
        {users.isPending && <p className="px-5 pb-4 text-sm text-muted">Loading users…</p>}
        {users.isError && (
          <div className="px-5 pb-4">
            <FormError message={errorMessage(users.error)} />
          </div>
        )}
        {users.data && (
          <table className="data-table min-w-[820px]">
            <thead>
              <tr>
                <th scope="col">Name</th>
                <th scope="col">Roles</th>
                <th scope="col">Status</th>
                <th scope="col">
                  <span className="sr-only">Actions</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {users.data.map((user) => (
                <tr key={user.id}>
                  <td>
                    <div className="font-semibold">{user.displayName}</div>
                    <div className="text-xs text-muted">{user.email}</div>
                  </td>
                  <td className="text-xs">{user.roles.map(roleName).join(', ')}</td>
                  <td>
                    <div className="flex flex-wrap gap-1">
                      <StatusChip label={statusLabel[user.status]} tone={statusTone[user.status]} />
                      {user.twoFactorEnabled && <StatusChip label="2-step on" tone="teal" />}
                    </div>
                  </td>
                  <td>
                    <div className="flex justify-end gap-2">
                      <Button variant="secondary" className="h-8 min-h-8 px-3" onClick={() => setEditing(user.id)}>
                        Roles
                      </Button>
                      {user.status === 'INVITED' && (
                        <Button
                          variant="secondary"
                          className="h-8 min-h-8 px-3"
                          disabled={action.isPending}
                          onClick={() => action.mutate({ id: user.id, kind: 'resend-link' })}
                        >
                          Resend link
                        </Button>
                      )}
                      {user.status === 'DEACTIVATED' ? (
                        <Button
                          variant="secondary"
                          className="h-8 min-h-8 px-3"
                          disabled={action.isPending}
                          onClick={() => action.mutate({ id: user.id, kind: 'reactivate' })}
                        >
                          Reactivate
                        </Button>
                      ) : (
                        <Button
                          variant="secondary"
                          className="h-8 min-h-8 px-3"
                          disabled={action.isPending}
                          onClick={() => action.mutate({ id: user.id, kind: 'deactivate' })}
                        >
                          Deactivate
                        </Button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </section>
  )

  function roleName(code: string): string {
    return roles.data?.find((role) => role.code === code)?.name ?? code
  }
}

function RoleEditor({ user, roles, onDone }: { user: StaffUser; roles: Role[]; onDone: (message?: string) => void }) {
  const [selected, setSelected] = useState<string[]>(user.roles)
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/staff-users/{id}/roles', { params: { path: { id: user.id } }, body: { roles: selected } }),
      ),
    onSuccess: () => onDone(`Roles of ${user.displayName} changed. Their open sessions have ended.`),
  })
  const toggle = (code: string) =>
    setSelected((current) => (current.includes(code) ? current.filter((c) => c !== code) : [...current, code]))
  return (
    <div className="card space-y-3">
      <h2 className="section-title">Roles of {user.displayName}</h2>
      <div className="flex flex-wrap gap-2 text-sm">
        {roles.map((role) => (
          <label key={role.code} className="flex min-h-touch cursor-pointer items-center gap-2 rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body has-[:checked]:border-ink has-[:checked]:bg-cream">
            <input type="checkbox" checked={selected.includes(role.code)} onChange={() => toggle(role.code)} /> {role.name}
          </label>
        ))}
      </div>
      <FormError message={save.error ? errorMessage(save.error) : null} />
      <div className="flex gap-2">
        <Button disabled={selected.length === 0 || save.isPending} onClick={() => save.mutate()}>
          Save roles
        </Button>
        <Button variant="secondary" onClick={() => onDone()}>
          Cancel
        </Button>
      </div>
    </div>
  )
}
