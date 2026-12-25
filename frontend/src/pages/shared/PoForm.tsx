import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { Button } from '../../components/ui/Button'
import { FormError, inputClass } from '../../components/ui/Field'
import { errorMessage, type Schemas } from '../../lib/api/client'
import { formatInr } from '../../lib/rfqs'
import { todayInIndia } from '../../lib/orders'
import { uploadFile } from '../../lib/upload'

type PoInput = Schemas['PoInput']

/**
 * A client's PO against an accepted quotation (ST-19.1): number, date and value, and on the portal the PO file.
 * Sales records POs that came by email without a file.
 */
export function PoForm({
  quotationTotal,
  withFile,
  initial,
  submitLabel,
  hint,
  onSubmit,
  onCancel,
}: {
  quotationTotal?: number
  withFile: boolean
  initial?: Partial<PoInput>
  submitLabel: string
  hint?: string
  onSubmit: (input: PoInput) => Promise<unknown>
  onCancel?: () => void
}) {
  const [poNumber, setPoNumber] = useState(initial?.poNumber ?? '')
  const [poDate, setPoDate] = useState(initial?.poDate ?? todayInIndia())
  const [poValue, setPoValue] = useState(initial?.poValue != null ? String(initial.poValue) : quotationTotal != null ? String(quotationTotal) : '')
  const [note, setNote] = useState(initial?.note ?? '')
  const [file, setFile] = useState<File | null>(null)
  const [progress, setProgress] = useState<string | null>(null)
  const submit = useMutation({
    mutationFn: async () => {
      let poFileId = initial?.poFileId ?? undefined
      if (file) {
        const uploaded = await uploadFile(file, 'CUSTOMER_PO', (step) => setProgress(`${Math.round((step.sent / Math.max(1, step.total)) * 100)}%`))
        poFileId = uploaded.id
      }
      return onSubmit({ poNumber: poNumber.trim(), poDate, poValue: Number(poValue), poFileId, note: note.trim() || undefined })
    },
    onSettled: () => setProgress(null),
  })
  const value = Number(poValue)
  const differs = quotationTotal != null && value > 0 && Math.abs(value - quotationTotal) / quotationTotal > 0.005

  return (
    <form
      className="flex flex-col gap-3 rounded-lg border border-line bg-page p-4"
      onSubmit={(event) => {
        event.preventDefault()
        submit.mutate()
      }}
    >
      {hint && <p className="text-sm text-body">{hint}</p>}
      <div className="grid gap-3 md:grid-cols-3">
        <label className="block text-[13px] font-semibold text-label">
          PO number
          <input className={inputClass} required maxLength={60} value={poNumber} onChange={(event) => setPoNumber(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          PO date
          <input type="date" className={inputClass} required max={todayInIndia()} value={poDate} onChange={(event) => setPoDate(event.target.value)} />
        </label>
        <label className="block text-[13px] font-semibold text-label">
          PO value (INR, incl. GST)
          <input type="number" step="0.01" min={0.01} className={inputClass} required value={poValue} onChange={(event) => setPoValue(event.target.value)} />
        </label>
      </div>
      {differs && (
        <p className="text-sm text-[#8E1F1F]">
          This differs from the quotation total of {formatInr(quotationTotal)}. It will be checked before the order is confirmed.
        </p>
      )}
      {withFile && (
        <label className="block text-[13px] font-semibold text-label">
          PO document (PDF or image, optional)
          <input type="file" accept=".pdf,.jpg,.jpeg,.png" className="mt-1.5 block text-sm" onChange={(event) => setFile(event.target.files?.[0] ?? null)} />
        </label>
      )}
      <label className="block text-[13px] font-semibold text-label">
        Note (optional)
        <textarea className={`${inputClass} h-16 py-2`} value={note} onChange={(event) => setNote(event.target.value)} />
      </label>
      <FormError message={submit.error ? errorMessage(submit.error) : null} />
      <div className="flex flex-wrap items-center gap-2">
        <Button variant="dark" className="h-9 min-h-9" type="submit" disabled={submit.isPending || !poNumber.trim() || !(value > 0)}>
          {submit.isPending ? (progress ? `Uploading ${progress}` : 'Sending…') : submitLabel}
        </Button>
        {onCancel && (
          <Button variant="secondary" className="h-9 min-h-9" type="button" onClick={onCancel}>
            Cancel
          </Button>
        )}
      </div>
    </form>
  )
}
