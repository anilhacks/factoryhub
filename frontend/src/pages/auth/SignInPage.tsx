import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { Link, Navigate } from 'react-router'
import { z } from 'zod'
import { portalFor } from '../../auth/roles'
import { SecondStep } from '../../auth/SecondStep'
import { useSession } from '../../auth/session'
import { Button } from '../../components/ui/Button'
import { Field, FormError } from '../../components/ui/Field'
import { api, errorMessage, unwrap } from '../../lib/api/client'
import { AuthLayout } from './AuthLayout'

const schema = z.object({
  email: z.string().trim().email('Enter your email address'),
  password: z.string().min(1, 'Enter your password'),
})
type FormValues = z.infer<typeof schema>

/** Sign-in (ST-01.2): email and password, then a code or the authenticator. */
export function SignInPage() {
  const { session, restoring } = useSession()
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })
  const login = useMutation({
    mutationFn: async (values: FormValues) => unwrap(await api.POST('/api/v1/auth/login', { body: values })),
  })

  if (!restoring && session) return <Navigate to={`/${portalFor(session.roles) ?? ''}`} replace />

  if (login.data) {
    return (
      <AuthLayout title="Check it's you">
        <SecondStep initial={login.data} onRestart={() => login.reset()} />
      </AuthLayout>
    )
  }

  return (
    <AuthLayout
      title="Sign in"
      subtitle={
        <>
          New to factoryHub? <Link className="font-semibold text-ink underline" to="/register">Register your company</Link>
        </>
      }
    >
      <form className="space-y-4" onSubmit={handleSubmit((values) => login.mutate(values))} noValidate>
        <Field label="Email" type="email" autoComplete="username" error={errors.email?.message} {...register('email')} />
        <Field
          label="Password"
          type="password"
          autoComplete="current-password"
          error={errors.password?.message}
          {...register('password')}
        />
        <FormError message={login.error ? errorMessage(login.error) : null} />
        <Button type="submit" className="w-full" disabled={login.isPending}>
          Sign in
        </Button>
      </form>
      <div className="flex flex-wrap justify-between gap-2 text-sm">
        <Link className="font-semibold text-ink underline" to="/forgot-password">
          Forgot password?
        </Link>
        {import.meta.env.DEV && (
          <Link className="text-[#7A5600] underline" to="/dev-sign-in">
            Developer sign-in
          </Link>
        )}
      </div>
    </AuthLayout>
  )
}
