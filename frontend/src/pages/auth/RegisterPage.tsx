import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Link, useNavigate } from 'react-router'
import { z } from 'zod'
import { SecondStep } from '../../auth/SecondStep'
import { useLinkToken } from '../../auth/useLinkToken'
import { Button } from '../../components/ui/Button'
import { Field, FormError } from '../../components/ui/Field'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { AuthLayout } from './AuthLayout'
import { CustomerSignUpForm, MemberSignUpForm, StaffSetUpForm, VendorSignUpForm } from './SignUpForms'

/**
 * Registration by emailed link (FR-CO-01, FR-VO-01, NFR-13). Without a token the page asks for an
 * email and sends a link; with one it shows the sign-up form for that link: customer, vendor
 * (self-registered or invited) or a new staff member.
 */
export function RegisterPage() {
  const token = useLinkToken()
  return token ? <CompleteRegistration token={token} /> : <RequestLink />
}

const requestSchema = z.object({
  audience: z.enum(['CUSTOMER', 'VENDOR']),
  email: z.string().trim().email('Enter your work email address'),
})
type RequestValues = z.infer<typeof requestSchema>

function RequestLink() {
  const {
    register,
    handleSubmit,
    getValues,
    formState: { errors },
  } = useForm<RequestValues>({ resolver: zodResolver(requestSchema), defaultValues: { audience: 'CUSTOMER' } })
  const request = useMutation({
    mutationFn: async (values: RequestValues) => {
      const result = await api.POST('/api/v1/auth/registration-links', { body: values })
      if (!result.response.ok) unwrap(result)
    },
  })

  if (request.isSuccess) {
    return (
      <AuthLayout title="Check your email">
        <p className="text-sm text-body">
          We have sent a registration link to <strong>{getValues('email')}</strong>. It works once and for 24 hours.
        </p>
        <Button variant="secondary" onClick={() => request.reset()}>
          Use a different email
        </Button>
      </AuthLayout>
    )
  }

  return (
    <AuthLayout
      title="Register with factoryHub"
      subtitle={
        <>
          Already registered? <Link className="font-semibold text-ink underline" to="/sign-in">Sign in</Link>
        </>
      }
    >
      <form className="space-y-4" onSubmit={handleSubmit((values) => request.mutate(values))} noValidate>
        <fieldset className="space-y-2 text-sm">
          <legend className="font-medium">I want to</legend>
          <label className="flex min-h-touch cursor-pointer items-center gap-2 rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body has-[:checked]:border-ink has-[:checked]:bg-cream">
            <input type="radio" value="CUSTOMER" {...register('audience')} />
            Get parts manufactured (customer)
          </label>
          <label className="flex min-h-touch cursor-pointer items-center gap-2 rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body has-[:checked]:border-ink has-[:checked]:bg-cream">
            <input type="radio" value="VENDOR" {...register('audience')} />
            Manufacture for factoryHub (vendor)
          </label>
        </fieldset>
        <Field label="Work email" type="email" autoComplete="email" error={errors.email?.message} {...register('email')} />
        <FormError message={request.error ? errorMessage(request.error) : null} />
        <Button type="submit" className="w-full" disabled={request.isPending}>
          Email me a registration link
        </Button>
      </form>
    </AuthLayout>
  )
}

function CompleteRegistration({ token }: { token: string }) {
  const navigate = useNavigate()
  const [nextStep, setNextStep] = useState<Schemas['SignInStep'] | null>(null)
  const link = useQuery({
    queryKey: ['link', token],
    queryFn: async () => unwrap(await api.POST('/api/v1/auth/links/open', { body: { token } })),
    retry: false,
    staleTime: Infinity,
  })

  if (nextStep) {
    return (
      <AuthLayout title="Verify your account">
        <SecondStep initial={nextStep} onRestart={() => navigate('/sign-in')} />
      </AuthLayout>
    )
  }
  if (link.isPending) return <AuthLayout title="Register">Checking your link…</AuthLayout>
  if (link.isError) {
    return (
      <AuthLayout title="Link not valid">
        <FormError message={errorMessage(link.error)} />
        <div className="flex flex-wrap gap-4 text-sm">
          <Link className="font-semibold text-ink underline" to="/register">
            Ask for a new link
          </Link>
          <Link className="font-semibold text-ink underline" to="/sign-in">
            Sign in
          </Link>
        </div>
      </AuthLayout>
    )
  }

  const details = link.data
  if (details.purpose === 'STAFF_INVITATION') {
    return (
      <AuthLayout title={`Welcome, ${details.displayName ?? ''}`} subtitle="Set a password for your factoryHub back office account.">
        <StaffSetUpForm token={token} email={details.email} onStep={setNextStep} />
      </AuthLayout>
    )
  }
  if (details.purpose === 'TEAM_INVITATION') {
    return (
      <AuthLayout
        title={`Welcome, ${details.displayName ?? ''}`}
        subtitle="Your company has added you to factoryHub. Set a password to start."
      >
        <MemberSignUpForm token={token} email={details.email} onStep={setNextStep} />
      </AuthLayout>
    )
  }
  if (details.audience === 'VENDOR') {
    return (
      <AuthLayout title="Register as a vendor" subtitle="Basic company details now; the full application comes next.">
        <VendorSignUpForm token={token} details={details} onStep={setNextStep} />
      </AuthLayout>
    )
  }
  return (
    <AuthLayout title="Register as a customer">
      <CustomerSignUpForm token={token} details={details} onStep={setNextStep} />
    </AuthLayout>
  )
}
