import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { Link } from 'react-router'
import { z } from 'zod'
import { Button } from '../../components/ui/Button'
import { Field, FormError } from '../../components/ui/Field'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { AuthLayout } from './AuthLayout'

const schema = z.object({ email: z.string().trim().email('Enter your email address') })
type FormValues = z.infer<typeof schema>

export function ForgotPasswordPage() {
  const {
    register,
    handleSubmit,
    getValues,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })
  const request = useMutation({
    mutationFn: async (values: FormValues) => {
      const result = await api.POST('/api/v1/auth/password-reset', { body: values })
      if (!result.response.ok) unwrap(result)
    },
  })

  if (request.isSuccess) {
    return (
      <AuthLayout title="Check your email">
        <p className="text-sm text-body">
          If <strong>{getValues('email')}</strong> has an factoryHub account, we have sent a link to choose a new password.
          It works for 1 hour.
        </p>
        <Link className="text-sm font-semibold text-ink underline" to="/sign-in">
          Back to sign-in
        </Link>
      </AuthLayout>
    )
  }

  return (
    <AuthLayout title="Forgot password">
      <form className="space-y-4" onSubmit={handleSubmit((values) => request.mutate(values))} noValidate>
        <Field label="Email" type="email" autoComplete="username" error={errors.email?.message} {...register('email')} />
        <FormError message={request.error ? errorMessage(request.error) : null} />
        <Button type="submit" className="w-full" disabled={request.isPending}>
          Email me a link
        </Button>
      </form>
    </AuthLayout>
  )
}
