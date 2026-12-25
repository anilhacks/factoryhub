import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm, useWatch } from 'react-hook-form'
import { useNavigate } from 'react-router'
import { z } from 'zod'
import { portalFor } from '../auth/roles'
import { useSession } from '../auth/session'
import { Button } from '../components/ui/Button'
import { inputClass } from '../components/ui/Field'
import { AuthLayout } from './auth/AuthLayout'
import { api, ApiError, unwrap } from '../lib/api/client'

// Roles offered for developer sign-in (local only). Real sign-in is /sign-in.
const DEV_ROLES = [
  'CUSTOMER_SUPER_ADMIN',
  'CUSTOMER_ADMIN',
  'VENDOR_SUPER_ADMIN',
  'VENDOR_ADMIN',
  'FACTORY_HUB_SUPER_ADMIN',
  'FACTORY_HUB_ADMIN',
  'FACTORY_HUB_SALES',
  'FACTORY_HUB_ENGINEER',
  'FACTORY_HUB_VENDOR_MANAGER',
  'FACTORY_HUB_AUDITOR',
  'FACTORY_HUB_OPERATIONS',
  'FACTORY_HUB_QUALITY',
  'FACTORY_HUB_LOGISTICS',
  'FACTORY_HUB_FINANCE',
  'FACTORY_HUB_MANAGEMENT',
] as const

const schema = z
  .object({
    role: z.enum(DEV_ROLES),
    tenantId: z.string().trim().optional(),
  })
  .refine((v) => v.role.startsWith('FACTORY_HUB_') || (v.tenantId ?? '').length > 0, {
    path: ['tenantId'],
    message: 'Customer and vendor users need a customer or vendor ID',
  })
type FormValues = z.infer<typeof schema>

/**
 * Developer sign-in, available only while the API runs with the local profile. It asks the API
 * for a short-lived token with any role, to try screens without creating accounts. Never in production builds.
 */
export function DevSignInPage() {
  const { signIn } = useSession()
  const navigate = useNavigate()
  const {
    register,
    handleSubmit,
    control,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { role: 'FACTORY_HUB_SUPER_ADMIN', tenantId: '' },
  })

  const mutation = useMutation({
    mutationFn: async (values: FormValues) =>
      unwrap(
        await api.POST('/api/v1/auth/dev-token', {
          body: { roles: [values.role], tenantId: values.tenantId || undefined },
        }),
      ),
    onSuccess: (token) => {
      signIn({ accessToken: token.accessToken, roles: token.roles, tenantId: token.tenantId })
      navigate(`/${portalFor(token.roles)}`)
    },
  })

  const isStaff = useWatch({ control, name: 'role' }).startsWith('FACTORY_HUB_')

  return (
    <AuthLayout title="Developer sign-in" subtitle={<span className="text-[#7A5600]">Local profile only. Never in production.</span>}>
      <form className="space-y-4" onSubmit={handleSubmit((v) => mutation.mutate(v))}>
        <label className="block text-[13px] font-semibold text-label">
          <span className="font-medium">Role</span>
          <select className={inputClass} {...register('role')}>
            {DEV_ROLES.map((role) => (
              <option key={role} value={role}>
                {role}
              </option>
            ))}
          </select>
        </label>
        {!isStaff && (
          <label className="block text-[13px] font-semibold text-label">
            <span className="font-medium">Customer or vendor ID</span>
            <input
              className={inputClass}
              placeholder="for example EFG-CLT-0031"
              {...register('tenantId')}
            />
            {errors.tenantId && <span className="mt-1 block text-[#8E1F1F]">{errors.tenantId.message}</span>}
          </label>
        )}
        {mutation.error && (
          <p className="text-sm text-[#8E1F1F]">
            {mutation.error instanceof ApiError ? mutation.error.message : 'Sign-in failed. Is the API running?'}
          </p>
        )}
        <Button type="submit" className="w-full" disabled={mutation.isPending}>
          Sign in
        </Button>
      </form>
    </AuthLayout>
  )
}
