import { useMutation } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router'
import { Button } from '../components/ui/Button'
import { Field, FormError } from '../components/ui/Field'
import { api, errorCode, errorMessage, unwrap, type Schemas } from '../lib/api/client'
import { portalFor } from './roles'
import { useSession } from './session'
import { sessionFromResponse } from './sessionFromResponse'

type Step = Schemas['SignInStep']
type SessionResponse = Schemas['SessionResponse']

const channelLabel = { EMAIL: 'email', MOBILE: 'SMS' } as const

/**
 * The step after the password or the sign-up form: a code by email or SMS (the user may switch,
 * D-03), an authenticator code, or authenticator set-up for staff roles that require it (NFR-02).
 * Ends by starting the session and opening the user's portal.
 */
export function SecondStep({ initial, onRestart }: { initial: Step; onRestart: () => void }) {
  const [step, setStep] = useState(initial)
  const [recoveryCodes, setRecoveryCodes] = useState<string[] | null>(null)
  const [pending, setPending] = useState<SessionResponse | null>(null)
  const { signIn } = useSession()
  const navigate = useNavigate()

  const finish = (response: SessionResponse) => {
    signIn(sessionFromResponse(response))
    navigate(`/${portalFor(response.user.roles) ?? ''}`, { replace: true })
  }

  const onSession = (response: SessionResponse) => {
    if (response.recoveryCodes.length > 0) {
      setPending(response)
      setRecoveryCodes(response.recoveryCodes)
    } else {
      finish(response)
    }
  }

  if (recoveryCodes && pending) {
    return <RecoveryCodes codes={recoveryCodes} onDone={() => finish(pending)} />
  }
  if (step.step === 'NONE') return <NoCodeStep step={step} onSession={onSession} onRestart={onRestart} />
  if (step.step === 'OTP') return <OtpStep step={step} onStep={setStep} onSession={onSession} onRestart={onRestart} />
  if (step.step === 'TOTP_ENROLMENT') return <TotpEnrolmentStep step={step} onSession={onSession} onRestart={onRestart} />
  return <TotpStep step={step} onSession={onSession} onRestart={onRestart} />
}

interface StepProps {
  step: Step
  onSession: (response: SessionResponse) => void
  onRestart: () => void
}

/** Second factor switched off in this environment (D-75): the password step is enough, so start the session. */
function NoCodeStep({ step, onSession, onRestart }: StepProps) {
  const started = useRef(false)
  const start = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/auth/continue', { body: { challengeId: step.challengeId } })),
    onSuccess: onSession,
  })
  useEffect(() => {
    if (started.current) return
    started.current = true
    start.mutate()
  }, [start])
  if (start.isError) {
    return (
      <div className="flex flex-col gap-4">
        <FormError message={errorMessage(start.error)} />
        <Button variant="secondary" onClick={onRestart}>
          Start again
        </Button>
      </div>
    )
  }
  return <p className="text-sm text-muted">Signing you in…</p>
}

function OtpStep({ step, onStep, onSession, onRestart }: StepProps & { onStep: (step: Step) => void }) {
  const [code, setCode] = useState('')
  const verify = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/auth/otp/verify', { body: { challengeId: step.challengeId, code } })),
    onSuccess: onSession,
  })
  const send = useMutation({
    mutationFn: async (channel: 'EMAIL' | 'MOBILE') =>
      unwrap(await api.POST('/api/v1/auth/otp/send', { body: { challengeId: step.challengeId, channel } })),
    onSuccess: (next) => {
      setCode('')
      verify.reset()
      onStep(next)
    },
  })
  const other = step.availableChannels.find((channel) => channel !== step.channel)
  const expired = ['SIGN_IN_EXPIRED', 'CODE_LOCKED'].includes(errorCode(verify.error) ?? errorCode(send.error) ?? '')

  return (
    <form
      className="space-y-4"
      onSubmit={(event) => {
        event.preventDefault()
        verify.mutate()
      }}
    >
      <p className="text-sm text-body">
        We sent a 6-digit code by {channelLabel[step.channel ?? 'EMAIL']} to <strong>{step.destination}</strong>.
      </p>
      <Field
        label="Code"
        inputMode="numeric"
        autoComplete="one-time-code"
        maxLength={6}
        value={code}
        onChange={(event) => setCode(event.target.value.replace(/\D/g, ''))}
        autoFocus
      />
      <FormError message={verify.error ? errorMessage(verify.error) : send.error ? errorMessage(send.error) : null} />
      <Button type="submit" className="w-full" disabled={code.length !== 6 || verify.isPending}>
        Continue
      </Button>
      <div className="flex flex-wrap gap-2">
        <Button type="button" variant="secondary" disabled={send.isPending} onClick={() => send.mutate(step.channel ?? 'EMAIL')}>
          Send a new code
        </Button>
        {other && (
          <Button type="button" variant="secondary" disabled={send.isPending} onClick={() => send.mutate(other)}>
            Send by {channelLabel[other]} instead
          </Button>
        )}
        {expired && (
          <Button type="button" variant="secondary" onClick={onRestart}>
            Start again
          </Button>
        )}
      </div>
    </form>
  )
}

function TotpStep({ step, onSession, onRestart }: StepProps) {
  const [code, setCode] = useState('')
  const verify = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/auth/totp/verify', { body: { challengeId: step.challengeId, code } })),
    onSuccess: onSession,
  })
  return (
    <form
      className="space-y-4"
      onSubmit={(event) => {
        event.preventDefault()
        verify.mutate()
      }}
    >
      <Field
        label="Authenticator code"
        hint="Or enter one of your recovery codes."
        autoComplete="one-time-code"
        value={code}
        onChange={(event) => setCode(event.target.value)}
        autoFocus
      />
      <FormError message={verify.error ? errorMessage(verify.error) : null} />
      <Button type="submit" className="w-full" disabled={code.trim().length < 6 || verify.isPending}>
        Continue
      </Button>
      {errorCode(verify.error) === 'SIGN_IN_EXPIRED' && (
        <Button type="button" variant="secondary" onClick={onRestart}>
          Start again
        </Button>
      )}
    </form>
  )
}

function TotpEnrolmentStep({ step, onSession, onRestart }: StepProps) {
  const [code, setCode] = useState('')
  const enrol = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/auth/totp/enrol', { body: { challengeId: step.challengeId } })),
  })
  const verify = useMutation({
    mutationFn: async () =>
      unwrap(await api.POST('/api/v1/auth/totp/verify', { body: { challengeId: step.challengeId, code } })),
    onSuccess: onSession,
  })

  if (!enrol.data) {
    return (
      <div className="space-y-4">
        <p className="text-sm text-body">
          Your role needs two-step sign-in. Set up an authenticator app (Google Authenticator, Microsoft Authenticator or
          similar) on your phone.
        </p>
        <FormError message={enrol.error ? errorMessage(enrol.error) : null} />
        <Button className="w-full" onClick={() => enrol.mutate()} disabled={enrol.isPending}>
          Set up authenticator
        </Button>
        {errorCode(enrol.error) === 'SIGN_IN_EXPIRED' && (
          <Button variant="secondary" onClick={onRestart}>
            Start again
          </Button>
        )}
      </div>
    )
  }

  return (
    <form
      className="space-y-4"
      onSubmit={(event) => {
        event.preventDefault()
        verify.mutate()
      }}
    >
      <ol className="list-decimal space-y-2 pl-5 text-sm text-body">
        <li>
          In the app, add an account and choose to enter a setup key. On a phone you can{' '}
          <a className="font-semibold text-ink underline" href={enrol.data.otpauthUri}>
            open the app directly
          </a>
          .
        </li>
        <li>
          Key: <code className="break-all rounded bg-line-soft px-1 py-0.5 text-sm">{enrol.data.secret}</code> (time
          based)
        </li>
        <li>Enter the 6-digit code the app shows.</li>
      </ol>
      <Field
        label="Code from the app"
        inputMode="numeric"
        autoComplete="one-time-code"
        maxLength={6}
        value={code}
        onChange={(event) => setCode(event.target.value.replace(/\D/g, ''))}
      />
      <FormError message={verify.error ? errorMessage(verify.error) : null} />
      <Button type="submit" className="w-full" disabled={code.length !== 6 || verify.isPending}>
        Turn on and continue
      </Button>
    </form>
  )
}

function RecoveryCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  return (
    <div className="space-y-4">
      <p className="text-sm text-body">
        Save these recovery codes somewhere safe. Each works once if you lose your phone. They will not be shown again.
      </p>
      <ul className="grid grid-cols-2 gap-2 font-mono text-sm">
        {codes.map((code) => (
          <li key={code} className="rounded bg-line-soft px-2 py-1 text-center">
            {code}
          </li>
        ))}
      </ul>
      <Button className="w-full" onClick={onDone}>
        I have saved them
      </Button>
    </div>
  )
}
