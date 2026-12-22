import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation } from '@tanstack/react-query'
import { useForm, type FieldErrors, type UseFormRegister } from 'react-hook-form'
import { z } from 'zod'
import { gstinSchema, mobileSchema, otpChannelSchema, passwordSchema } from '../../auth/validation'
import { Button } from '../../components/ui/Button'
import { Field, FormError } from '../../components/ui/Field'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'

type Step = Schemas['SignInStep']
type LinkDetails = Schemas['LinkDetails']

const passwordFields = {
  password: passwordSchema,
  confirm: z.string(),
}
const samePassword = (v: { password: string; confirm: string }) => v.password === v.confirm
const mismatch = { path: ['confirm'], message: 'The passwords do not match' }

const customerSchema = z
  .object({
    companyName: z.string().trim().min(2, 'Enter the company name'),
    contactName: z.string().trim().min(2, 'Enter your name'),
    mobile: mobileSchema,
    location: z.string().trim().min(2, 'Enter the city or location'),
    primaryIndustry: z.string().trim().min(2, 'Enter your main industry'),
    otpChannel: otpChannelSchema,
    ...passwordFields,
  })
  .refine(samePassword, mismatch)
type CustomerValues = z.infer<typeof customerSchema>

const vendorSchema = z
  .object({
    companyName: z.string().trim().min(2, 'Enter the company name'),
    contactName: z.string().trim().min(2, 'Enter your name'),
    mobile: mobileSchema,
    gstin: gstinSchema,
    factoryLocation: z.string().trim().min(2, 'Enter the factory location'),
    otpChannel: otpChannelSchema,
    ...passwordFields,
  })
  .refine(samePassword, mismatch)
type VendorValues = z.infer<typeof vendorSchema>

const staffSchema = z
  .object({ mobile: z.union([z.literal(''), mobileSchema]), ...passwordFields })
  .refine(samePassword, mismatch)
type StaffValues = z.infer<typeof staffSchema>

const memberSchema = z
  .object({ mobile: z.union([z.literal(''), mobileSchema]), otpChannel: otpChannelSchema, ...passwordFields })
  .refine(samePassword, mismatch)
  .refine((v) => v.otpChannel === 'EMAIL' || v.mobile !== '', {
    path: ['mobile'],
    message: 'Enter your mobile to get codes by SMS',
  })
type MemberValues = z.infer<typeof memberSchema>

interface FormProps {
  token: string
  details: LinkDetails
  onStep: (step: Step) => void
}

export function CustomerSignUpForm({ token, details, onStep }: FormProps) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<CustomerValues>({
    resolver: zodResolver(customerSchema),
    defaultValues: {
      companyName: details.prefill?.companyName ?? '',
      contactName: details.prefill?.contactName ?? '',
      mobile: details.prefill?.mobile ?? '',
      otpChannel: 'EMAIL',
    },
  })
  const signUp = useMutation({
    mutationFn: async ({ confirm: _confirm, ...values }: CustomerValues) =>
      unwrap(await api.POST('/api/v1/auth/signup/customer', { body: { token, ...values } })),
    onSuccess: (result) => onStep(result.nextStep),
  })
  return (
    <form className="space-y-4" onSubmit={handleSubmit((values) => signUp.mutate(values))} noValidate>
      <EmailLine email={details.email} />
      <Field label="Company name" autoComplete="organization" error={errors.companyName?.message} {...register('companyName')} />
      <Field label="Your name" autoComplete="name" error={errors.contactName?.message} {...register('contactName')} />
      <Field label="Mobile" type="tel" autoComplete="tel" error={errors.mobile?.message} {...register('mobile')} />
      <Field label="City / location" error={errors.location?.message} {...register('location')} />
      <Field
        label="Main industry"
        placeholder="for example Automotive, Oil and gas"
        error={errors.primaryIndustry?.message}
        {...register('primaryIndustry')}
      />
      <PasswordFields register={register} errors={errors} />
      <OtpChannelChoice register={register} />
      <FormError message={signUp.error ? errorMessage(signUp.error) : null} />
      <Button type="submit" className="w-full" disabled={signUp.isPending}>
        Register
      </Button>
    </form>
  )
}

export function VendorSignUpForm({ token, details, onStep }: FormProps) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<VendorValues>({
    resolver: zodResolver(vendorSchema),
    defaultValues: {
      companyName: details.prefill?.companyName ?? '',
      contactName: details.prefill?.contactName ?? '',
      mobile: details.prefill?.mobile ?? '',
      gstin: details.prefill?.gstin ?? '',
      otpChannel: 'EMAIL',
    },
  })
  const signUp = useMutation({
    mutationFn: async ({ confirm: _confirm, ...values }: VendorValues) =>
      unwrap(await api.POST('/api/v1/auth/signup/vendor', { body: { token, ...values } })),
    onSuccess: (result) => onStep(result.nextStep),
  })
  return (
    <form className="space-y-4" onSubmit={handleSubmit((values) => signUp.mutate(values))} noValidate>
      <EmailLine email={details.email} />
      <Field label="Company name" autoComplete="organization" error={errors.companyName?.message} {...register('companyName')} />
      <Field label="Your name" autoComplete="name" error={errors.contactName?.message} {...register('contactName')} />
      <Field label="Mobile" type="tel" autoComplete="tel" error={errors.mobile?.message} {...register('mobile')} />
      <Field label="GSTIN" className="uppercase" error={errors.gstin?.message} {...register('gstin')} />
      <Field label="Factory location" error={errors.factoryLocation?.message} {...register('factoryLocation')} />
      <PasswordFields register={register} errors={errors} />
      <OtpChannelChoice register={register} />
      <FormError message={signUp.error ? errorMessage(signUp.error) : null} />
      <Button type="submit" className="w-full" disabled={signUp.isPending}>
        Register
      </Button>
    </form>
  )
}

export function StaffSetUpForm({ token, email, onStep }: { token: string; email: string; onStep: (step: Step) => void }) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<StaffValues>({ resolver: zodResolver(staffSchema), defaultValues: { mobile: '' } })
  const setUp = useMutation({
    mutationFn: async (values: StaffValues) =>
      unwrap(
        await api.POST('/api/v1/auth/signup/staff', {
          body: { token, password: values.password, mobile: values.mobile || undefined },
        }),
      ),
    onSuccess: onStep,
  })
  return (
    <form className="space-y-4" onSubmit={handleSubmit((values) => setUp.mutate(values))} noValidate>
      <EmailLine email={email} />
      <Field label="Mobile (optional)" type="tel" autoComplete="tel" error={errors.mobile?.message} {...register('mobile')} />
      <PasswordFields register={register} errors={errors} />
      <FormError message={setUp.error ? errorMessage(setUp.error) : null} />
      <Button type="submit" className="w-full" disabled={setUp.isPending}>
        Set password
      </Button>
    </form>
  )
}

/** A user invited by their company's admin (ST-01.4) sets a password and chooses where codes go. */
export function MemberSignUpForm({ token, email, onStep }: { token: string; email: string; onStep: (step: Step) => void }) {
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<MemberValues>({ resolver: zodResolver(memberSchema), defaultValues: { mobile: '', otpChannel: 'EMAIL' } })
  const signUp = useMutation({
    mutationFn: async (values: MemberValues) =>
      unwrap(
        await api.POST('/api/v1/auth/signup/member', {
          body: { token, password: values.password, mobile: values.mobile || undefined, otpChannel: values.otpChannel },
        }),
      ),
    onSuccess: onStep,
  })
  return (
    <form className="space-y-4" onSubmit={handleSubmit((values) => signUp.mutate(values))} noValidate>
      <EmailLine email={email} />
      <Field label="Mobile" type="tel" autoComplete="tel" hint="Needed if you want codes by SMS." error={errors.mobile?.message} {...register('mobile')} />
      <OtpChannelChoice register={register} />
      <PasswordFields register={register} errors={errors} />
      <FormError message={signUp.error ? errorMessage(signUp.error) : null} />
      <Button type="submit" className="w-full" disabled={signUp.isPending}>
        Set password
      </Button>
    </form>
  )
}

function EmailLine({ email }: { email: string }) {
  return (
    <p className="text-sm text-body">
      Email: <strong>{email}</strong>
    </p>
  )
}

interface PasswordValues {
  password: string
  confirm: string
}

function PasswordFields<T extends PasswordValues>({
  register,
  errors,
}: {
  register: UseFormRegister<T>
  errors: FieldErrors<T>
}) {
  const reg = register as unknown as UseFormRegister<PasswordValues>
  const errs = errors as FieldErrors<PasswordValues>
  return (
    <>
      <Field
        label="Password"
        type="password"
        autoComplete="new-password"
        hint="At least 12 characters. A few unrelated words work well."
        error={errs.password?.message}
        {...reg('password')}
      />
      <Field
        label="Repeat password"
        type="password"
        autoComplete="new-password"
        error={errs.confirm?.message}
        {...reg('confirm')}
      />
    </>
  )
}

/** The user chooses where verification and sign-in codes go (D-03). */
function OtpChannelChoice<T extends { otpChannel: 'EMAIL' | 'MOBILE' }>({ register }: { register: UseFormRegister<T> }) {
  const reg = register as unknown as UseFormRegister<{ otpChannel: 'EMAIL' | 'MOBILE' }>
  return (
    <fieldset className="space-y-2 text-sm">
      <legend className="font-medium">Send my verification code by</legend>
      <div className="flex flex-wrap gap-2">
        <label className="flex min-h-touch cursor-pointer items-center gap-2 rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body has-[:checked]:border-ink has-[:checked]:bg-cream">
          <input type="radio" value="EMAIL" {...reg('otpChannel')} /> Email
        </label>
        <label className="flex min-h-touch cursor-pointer items-center gap-2 rounded-lg border border-line-strong bg-white px-3 text-sm font-normal text-body has-[:checked]:border-ink has-[:checked]:bg-cream">
          <input type="radio" value="MOBILE" {...reg('otpChannel')} /> SMS to my mobile
        </label>
      </div>
    </fieldset>
  )
}
