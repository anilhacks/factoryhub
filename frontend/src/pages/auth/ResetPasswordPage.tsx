import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router'
import { z } from 'zod'
import { useLinkToken } from '../../auth/useLinkToken'
import { passwordSchema } from '../../auth/validation'
import { Button } from '../../components/ui/Button'
import { Field, FormError } from '../../components/ui/Field'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { AuthLayout } from './AuthLayout'

const schema = z
  .object({ password: passwordSchema, confirm: z.string() })
  .refine((v) => v.password === v.confirm, { path: ['confirm'], message: 'The passwords do not match' })
type FormValues = z.infer<typeof schema>

export function ResetPasswordPage() {
  const token = useLinkToken()
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })
  const complete = useMutation({
    mutationFn: async (values: FormValues) => {
      const result = await api.POST('/api/v1/auth/password-reset/complete', {
        body: { token: token ?? '', password: values.password },
      })
      if (!result.response.ok) unwrap(result)
    },
  })

  if (!token) {
    return (
      <AuthLayout title="Link not valid">
        <p className="text-sm text-body">Open the link from your email again, or ask for a new one.</p>
        <Link className="text-sm font-semibold text-ink underline" to="/forgot-password">
          Ask for a new link
        </Link>
      </AuthLayout>
    )
  }
  if (complete.isSuccess) {
    return (
      <AuthLayout title="Password changed">
        <p className="text-sm text-body">You have been signed out everywhere. Sign in with your new password.</p>
        <Link className="text-sm font-semibold text-ink underline" to="/sign-in">
          Sign in
        </Link>
      </AuthLayout>
    )
  }
  return (
    <AuthLayout title="Choose a new password">
      <form className="space-y-4" onSubmit={handleSubmit((values) => complete.mutate(values))} noValidate>
        <Field
          label="New password"
          type="password"
          autoComplete="new-password"
          hint="At least 12 characters. A few unrelated words work well."
          error={errors.password?.message}
          {...register('password')}
        />
        <Field
          label="Repeat new password"
          type="password"
          autoComplete="new-password"
          error={errors.confirm?.message}
          {...register('confirm')}
        />
        <FormError message={complete.error ? errorMessage(complete.error) : null} />
        <Button type="submit" className="w-full" disabled={complete.isPending}>
          Change password
        </Button>
      </form>
    </AuthLayout>
  )
}
