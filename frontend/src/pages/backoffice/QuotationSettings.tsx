import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass, Notice } from '../../components/ui/Field'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'

type Settings = Schemas['QuotationSettingsView']

const KEY = ['settings', 'quotation']

/** Defaults for customer quotations: margin, approval threshold, validity, GST, reminder and terms (D-53 to D-56). */
export function QuotationSettings() {
  const settings = useQuery({ queryKey: KEY, queryFn: async () => unwrap(await api.GET('/api/v1/settings/quotation')) })
  if (settings.isPending) return <p className="text-sm text-muted">Loading…</p>
  if (settings.isError) return <FormError message={errorMessage(settings.error)} />
  return <SettingsForm initial={settings.data} />
}

function SettingsForm({ initial }: { initial: Settings }) {
  const queryClient = useQueryClient()
  const [values, setValues] = useState({
    defaultMarginPercent: String(initial.defaultMarginPercent),
    approvalBelowMarginPercent: String(initial.approvalBelowMarginPercent),
    validityDays: String(initial.validityDays),
    gstPercent: String(initial.gstPercent),
    expiryReminderDays: String(initial.expiryReminderDays),
    paymentTerms: initial.paymentTerms,
    deliveryTerms: initial.deliveryTerms,
  })
  const [notice, setNotice] = useState<string | null>(null)
  const save = useMutation({
    mutationFn: async () =>
      unwrap(
        await api.PUT('/api/v1/settings/quotation', {
          body: {
            defaultMarginPercent: Number(values.defaultMarginPercent),
            approvalBelowMarginPercent: Number(values.approvalBelowMarginPercent),
            validityDays: Number(values.validityDays),
            gstPercent: Number(values.gstPercent),
            expiryReminderDays: Number(values.expiryReminderDays),
            paymentTerms: values.paymentTerms.trim(),
            deliveryTerms: values.deliveryTerms.trim(),
          },
        }),
      ),
    onSuccess: (data) => {
      queryClient.setQueryData(KEY, data)
      setNotice('Saved. New quotations use these values; quotations already started keep theirs.')
    },
  })
  const disabled = !initial.mayEdit
  const set = (key: keyof typeof values) => (event: { target: { value: string } }) => setValues((current) => ({ ...current, [key]: event.target.value }))
  const numbers: { key: keyof typeof values; label: string; step: string }[] = [
    { key: 'defaultMarginPercent', label: 'Default margin %', step: '0.01' },
    { key: 'approvalBelowMarginPercent', label: 'Approval needed below margin %', step: '0.01' },
    { key: 'validityDays', label: 'Validity (days)', step: '1' },
    { key: 'gstPercent', label: 'Default GST %', step: '0.01' },
    { key: 'expiryReminderDays', label: 'Remind the client (days before expiry)', step: '1' },
  ]

  return (
    <div className="card flex max-w-3xl flex-col gap-4">
      <div>
        <h2 className="section-title">Customer quotations</h2>
        <p className="mt-1 text-sm text-body">
          Sales can change the margin and GST per line. A quotation with any line below the approval threshold goes to Management or an admin
          before it is sent. Changes are logged.
        </p>
      </div>
      <div className="grid gap-3 md:grid-cols-3">
        {numbers.map((item) => (
          <label key={item.key} className="block text-[13px] font-semibold text-label">
            {item.label}
            <input type="number" step={item.step} min={0} className={inputClass} disabled={disabled} value={values[item.key]} onChange={set(item.key)} />
          </label>
        ))}
      </div>
      <label className="block text-[13px] font-semibold text-label">
        Payment terms
        <textarea className={`${inputClass} h-16 py-2`} disabled={disabled} value={values.paymentTerms} onChange={set('paymentTerms')} />
      </label>
      <label className="block text-[13px] font-semibold text-label">
        Delivery terms
        <textarea className={`${inputClass} h-16 py-2`} disabled={disabled} value={values.deliveryTerms} onChange={set('deliveryTerms')} />
      </label>
      <Notice message={notice} />
      <FormError message={save.error ? errorMessage(save.error) : null} />
      {initial.mayEdit ? (
        <div>
          <Button variant="dark" className="h-9 min-h-9" disabled={save.isPending} onClick={() => save.mutate()}>
            Save
          </Button>
        </div>
      ) : (
        <p className="text-xs text-muted">You need the masters:manage permission to change these.</p>
      )}
    </div>
  )
}
