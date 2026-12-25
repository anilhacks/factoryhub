import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useFieldArray, useForm } from 'react-hook-form'
import { z } from 'zod'
import { FileLink, FileUpload } from '../../components/files/FileUpload'
import { Button } from '../../components/ui/Button'
import { Field, FormError, IdField, inputClass, Notice } from '../../components/ui/Field'
import { StatusChip } from '../../components/ui/StatusChip'
import { api, errorMessage, unwrap, type Schemas } from '../../lib/api/client'
import { customerStatusTone, documentStatus, formatSize } from '../../lib/statuses'
import { MissingList } from '../shared/MissingList'

type Kyc = Schemas['KycView']

const optional = (schema: z.ZodString) => z.union([z.literal(''), schema])
const schema = z.object({
  legalName: z.string().trim().max(200),
  gstin: optional(z.string().trim().toUpperCase().regex(/^[0-9]{2}[A-Z0-9]{13}$/, 'A GSTIN has 15 characters')),
  pan: optional(z.string().trim().toUpperCase().regex(/^[A-Z]{5}[0-9]{4}[A-Z]$/, 'A PAN looks like ABCDE1234F')),
  cin: z.string().trim().max(30),
  addresses: z.array(
    z.object({
      kind: z.enum(['REGISTERED', 'OFFICE', 'FACTORY']),
      addressLine: z.string().trim().min(5, 'Enter the address'),
      city: z.string().trim().min(2, 'Enter the city'),
      state: z.string().trim().min(2, 'Enter the state'),
      pincode: z.string().trim().regex(/^[1-9][0-9]{5}$/, 'Six-digit PIN code'),
    }),
  ),
  bankAccountName: z.string().trim().max(200),
  bankAccountNumber: optional(z.string().trim().regex(/^[0-9 ]{6,20}$/, 'Digits only')),
  bankIfsc: optional(z.string().trim().toUpperCase().regex(/^[A-Z]{4}0[A-Z0-9]{6}$/, 'An IFSC looks like HDFC0001234')),
  bankName: z.string().trim().max(120),
})
type FormValues = z.infer<typeof schema>

/** Customer KYC (ST-06.3): company details, the document checklist, and submission for review. */
export function KycPage() {
  const queryClient = useQueryClient()
  const [notice, setNotice] = useState<string | null>(null)
  const kyc = useQuery({ queryKey: ['my-kyc'], queryFn: async () => unwrap(await api.GET('/api/v1/customers/me/kyc')) })
  const update = (data: Kyc) => queryClient.setQueryData(['my-kyc'], data)

  const submit = useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/customers/me/kyc/submit')),
    onSuccess: (data) => {
      update(data)
      setNotice('Submitted. factoryHub will check your documents and let you know by email.')
    },
  })

  if (kyc.isPending) return <p className="text-sm text-muted">Loading your KYC…</p>
  if (kyc.isError) return <FormError message={errorMessage(kyc.error)} />
  const data = kyc.data

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="page-title">Company KYC</h1>
          <p className="page-sub">
            {data.companyName} · Lead {data.leadNumber}. factoryHub verifies these details before your first RFQ.
          </p>
        </div>
        <StatusChip label={data.statusName} tone={customerStatusTone(data.status)} />
      </div>

      {data.status === 'KYC_REJECTED' && data.rejectionReason && (
        <div className="card border-[#F3C9C9] bg-[#FBE4E4]/40">
          <h2 className="section-title text-[#8E1F1F]">Please correct the following</h2>
          <p className="mt-2 whitespace-pre-line text-sm text-body">{data.rejectionReason}</p>
          <p className="mt-2 text-xs text-muted">Approved documents stay as they are; upload new files only where asked.</p>
        </div>
      )}
      {data.status === 'KYC_SUBMITTED' && (
        <Notice message="Your KYC is with factoryHub for review. You will hear from us by email." />
      )}
      {data.status === 'KYC_VERIFIED' && <Notice message="Your KYC is verified." />}
      <Notice message={notice} />

      <ProfileForm key={`${data.status}-${data.submittedAt ?? ''}`} data={data} onSaved={update} />

      <div className="table-wrap">
        <div className="px-5 py-4">
          <h2 className="section-title">Documents</h2>
          <p className="mt-1 text-xs text-muted">PDF, JPG or PNG, up to 20 MB each.</p>
        </div>
        <table className="data-table min-w-[720px]">
          <thead>
            <tr>
              <th scope="col">Document</th>
              <th scope="col">File</th>
              <th scope="col">Status</th>
              <th scope="col">
                <span className="sr-only">Upload</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {data.checklist.map((item) => {
              const status = item.document ? documentStatus(item.document.status) : null
              return (
                <tr key={item.code}>
                  <td>
                    <div className="font-semibold">
                      {item.name}
                      {!item.mandatory && <span className="ml-1 text-xs font-normal text-muted">(optional)</span>}
                    </div>
                    {item.description && <div className="text-xs text-muted">{item.description}</div>}
                  </td>
                  <td className="max-w-[240px]">
                    {item.document ? (
                      <>
                        <FileLink fileId={item.document.fileId} fileName={item.document.fileName} />
                        <div className="text-xs text-muted">{formatSize(item.document.sizeBytes)}</div>
                      </>
                    ) : (
                      <span className="text-xs text-muted">Not uploaded</span>
                    )}
                  </td>
                  <td>
                    {status ? <StatusChip label={status.label} tone={status.tone} /> : <StatusChip label="Missing" tone="warning" />}
                    {item.document?.reason && <div className="mt-1 text-xs text-[#8E1F1F]">{item.document.reason}</div>}
                  </td>
                  <td className="text-right">
                    {item.canUpload && (
                      <FileUpload
                        purpose="CUSTOMER_KYC"
                        label={item.document ? 'Replace' : 'Upload'}
                        onUploaded={async (file) =>
                          update(
                            unwrap(
                              await api.PUT('/api/v1/customers/me/kyc/documents/{code}', {
                                params: { path: { code: item.code } },
                                body: { fileId: file.id },
                              }),
                            ),
                          )
                        }
                      />
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      {data.editable && (
        <div className="card flex flex-col gap-3">
          <h2 className="section-title">Submit for verification</h2>
          <MissingList items={data.missing} />
          <FormError message={submit.error ? errorMessage(submit.error) : null} />
          <Button className="self-start" disabled={data.missing.length > 0 || submit.isPending} onClick={() => submit.mutate()}>
            Submit KYC
          </Button>
        </div>
      )}
    </section>
  )
}

function ProfileForm({ data, onSaved }: { data: Kyc; onSaved: (data: Kyc) => void }) {
  const [saved, setSaved] = useState(false)
  const {
    register,
    control,
    handleSubmit,
    formState: { errors, isDirty },
    reset,
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      legalName: data.legalName ?? '',
      gstin: data.gstin ?? '',
      pan: data.pan ?? '',
      cin: data.cin ?? '',
      addresses: data.addresses.length > 0 ? data.addresses : [{ kind: 'REGISTERED', addressLine: '', city: '', state: '', pincode: '' }],
      bankAccountName: data.bankAccountName ?? '',
      bankAccountNumber: data.bankAccountNumber ?? '',
      bankIfsc: data.bankIfsc ?? '',
      bankName: data.bankName ?? '',
    },
  })
  const addresses = useFieldArray({ control, name: 'addresses' })
  const save = useMutation({
    mutationFn: async (values: FormValues) => unwrap(await api.PUT('/api/v1/customers/me/kyc/profile', { body: values })),
    onSuccess: (result, values) => {
      onSaved(result)
      reset(values)
      setSaved(true)
    },
  })
  const readOnly = !data.editable

  return (
    <form
      className="card flex flex-col gap-5"
      onSubmit={handleSubmit((values) => {
        setSaved(false)
        save.mutate(values)
      })}
      noValidate
    >
      <fieldset disabled={readOnly} className="grid gap-4 md:grid-cols-2">
        <legend className="section-title mb-3">Company and tax details</legend>
        <IdField label="Customer ID" value={data.customerNumber} pending="Given when your account is activated" />
        <IdField label="Lead Number" value={data.leadNumber} />
        <Field label="Legal company name (as on GST certificate)" error={errors.legalName?.message} {...register('legalName')} />
        <Field label="GSTIN" maxLength={15} className="uppercase" error={errors.gstin?.message} {...register('gstin')} />
        <Field label="PAN" maxLength={10} className="uppercase" error={errors.pan?.message} {...register('pan')} />
        <Field label="CIN (if a company)" className="uppercase" error={errors.cin?.message} {...register('cin')} />
      </fieldset>

      <fieldset disabled={readOnly} className="flex flex-col gap-3">
        <legend className="section-title mb-3">Addresses</legend>
        {addresses.fields.map((field, index) => (
          <div key={field.id} className="grid gap-3 rounded-lg border border-line p-3 md:grid-cols-[180px_2fr_1fr_1fr_110px_auto]">
            <label className="block text-[13px] font-semibold text-label">
              Type
              <select className={inputClass} {...register(`addresses.${index}.kind`)}>
                <option value="REGISTERED">Registered office</option>
                <option value="OFFICE">Office</option>
                <option value="FACTORY">Factory</option>
              </select>
            </label>
            <Field label="Address" error={errors.addresses?.[index]?.addressLine?.message} {...register(`addresses.${index}.addressLine`)} />
            <Field label="City" error={errors.addresses?.[index]?.city?.message} {...register(`addresses.${index}.city`)} />
            <Field label="State" error={errors.addresses?.[index]?.state?.message} {...register(`addresses.${index}.state`)} />
            <Field label="PIN code" inputMode="numeric" maxLength={6} error={errors.addresses?.[index]?.pincode?.message} {...register(`addresses.${index}.pincode`)} />
            {!readOnly && addresses.fields.length > 1 && (
              <button type="button" className="link-button self-end pb-3" onClick={() => addresses.remove(index)}>
                Remove
              </button>
            )}
          </div>
        ))}
        {!readOnly && (
          <button
            type="button"
            className="link-button self-start"
            onClick={() => addresses.append({ kind: 'FACTORY', addressLine: '', city: '', state: '', pincode: '' })}
          >
            + Add another address
          </button>
        )}
      </fieldset>

      <fieldset disabled={readOnly} className="grid gap-4 md:grid-cols-2">
        <legend className="section-title mb-3">Bank account</legend>
        <Field label="Account name" error={errors.bankAccountName?.message} {...register('bankAccountName')} />
        <Field label="Account number" inputMode="numeric" error={errors.bankAccountNumber?.message} {...register('bankAccountNumber')} />
        <Field label="IFSC" maxLength={11} className="uppercase" error={errors.bankIfsc?.message} {...register('bankIfsc')} />
        <Field label="Bank name" error={errors.bankName?.message} {...register('bankName')} />
      </fieldset>

      {!readOnly && (
        <div className="flex flex-wrap items-center gap-3">
          <Button type="submit" variant="dark" disabled={save.isPending}>
            Save details
          </Button>
          {saved && !isDirty && <span className="text-sm text-[#22602D]">Saved</span>}
          <FormError message={save.error ? errorMessage(save.error) : null} />
        </div>
      )}
    </form>
  )
}
