// Local test data: 2 customers in every customer status, 2 vendors in every vendor status, the staff users, and
// leads and RFQs in each enquiry status built so far (Lead created to Not quoted).
// Every account gets the password below. Developer machines only: it needs the local profile
// (developer tokens, fake email in the API log) and the local Docker containers.
//
//   node tools/seed-test-data.mjs --log <path to the API log>
//
// Companies are created through the real API (registration link → sign-up → KYC or application →
// back office review → needs profile, team, terms, NDA/MSA, activation; for vendors desk screening, site
// visit, technical audit, rate card, agreements, activation), as far as the workflow is built.
// Statuses after Account Active and vendor Active have no actions yet; those records are moved on in the
// database with a status history row saying so. Safe to re-run: emails that already exist are skipped,
// except records an earlier run moved on directly where the workflow now exists: customers are set back to
// KYC Verified and vendors to Desk Screened (with a history row) and taken through the workflow for real.
import { execFileSync } from 'node:child_process'
import { createHash, randomUUID } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { deflateSync } from 'node:zlib'

const PASSWORD = 'Password123#'
const API = process.env.FACTORYHUB_API ?? 'http://localhost:8080/api/v1'
const LOG = arg('--log') ?? process.env.FACTORYHUB_API_LOG
const PG = 'alpineslate-postgres-1'
const REDIS = 'factoryhub-redis'
const FORCED_NOTE = 'Test data: status set directly; the workflow for this step is not built yet'
const RESET_NOTE = 'Test data: set back to KYC verified to run the account set-up workflow'
const VENDOR_RESET_NOTE = 'Test data: set back to desk screened to run the validation workflow'
// Vendor statuses reached through the validation workflow (site visit to activation), in order.
const VALIDATION = ['SITE_VISIT_SCHEDULED', 'LOCATION_FLAGGED', 'LOCATION_VERIFIED', 'PRE_QUALIFIED', 'TECHNICAL_AUDIT',
  'CAPA_REQUESTED', 'TECHNICALLY_APPROVED', 'COMMERCIALS_AGREED', 'AGREEMENT_ON_HOLD', 'AGREEMENTS_SIGNED', 'ACTIVE',
  'PILOT_ORDER', 'APPROVED_ACTIVE_VENDOR', 'SUSPENDED', 'BLACKLISTED']
const ACCOUNT_STATUSES = ['PROFILED', 'AGREEMENTS_PENDING', 'ACCOUNT_ACTIVE', 'FIRST_ORDER_IN_PROGRESS', 'ACTIVE_VERIFIED_PARTNER',
  'SUSPENDED', 'BLACKLISTED']
if (!LOG) fail('Give the API log file with --log <path> (the fake email writes registration links there)')

const CUSTOMER_STATUSES = ['LEAD', 'KYC_SUBMITTED', 'KYC_REJECTED', 'KYC_VERIFIED', 'PROFILED', 'AGREEMENTS_PENDING',
  'ACCOUNT_ACTIVE', 'FIRST_ORDER_IN_PROGRESS', 'ACTIVE_VERIFIED_PARTNER', 'SUSPENDED', 'BLACKLISTED']
const VENDOR_STATUSES = ['APPLIED', 'DOCUMENTS_INCOMPLETE', 'DESK_SCREENED', 'SITE_VISIT_SCHEDULED', 'LOCATION_VERIFIED',
  'LOCATION_FLAGGED', 'REJECTED', 'PRE_QUALIFIED', 'TECHNICAL_AUDIT', 'CAPA_REQUESTED', 'TECHNICALLY_APPROVED',
  'COMMERCIALS_AGREED', 'AGREEMENTS_SIGNED', 'AGREEMENT_ON_HOLD', 'ACTIVE', 'PILOT_ORDER', 'APPROVED_ACTIVE_VENDOR',
  'SUSPENDED', 'BLACKLISTED']
const STAFF = [
  { email: 'sales@staff.example', name: 'Priya Deshmukh', role: 'FACTORY_HUB_SALES' },
  { email: 'vendor-manager@staff.example', name: 'Rahul Shinde', role: 'FACTORY_HUB_VENDOR_MANAGER' },
  { email: 'management@staff.example', name: 'Kavita Rao', role: 'FACTORY_HUB_MANAGEMENT' },
  { email: 'tech-sales@staff.example', name: 'Arvind Kulkarni', role: 'FACTORY_HUB_TECH_SALES' },
  { email: 'auditor@staff.example', name: 'Sunil Jadhav', role: 'FACTORY_HUB_AUDITOR' },
  { email: 'engineer@staff.example', name: 'Neha Joshi', role: 'FACTORY_HUB_ENGINEER' },
  { email: 'engineer2@staff.example', name: 'Vikram Patil', role: 'FACTORY_HUB_ENGINEER' },
]
// Seeded earlier by hand; they get the common password too.
const EARLIER = ['buyer@precision-pumps.example', 'owner@shree-cnc.example']

const CUSTOMER_NAMES = ['Sahyadri Pumps', 'Deccan Valves', 'Kaveri Hydraulics', 'Narmada Gears', 'Vindhya Motors',
  'Konkan Compressors', 'Malwa Agro Equipment', 'Satpura Turbines', 'Nilgiri Instruments', 'Godavari Castings',
  'Tapi Conveyors']
const VENDOR_NAMES = ['Shiv Precision', 'Om Sai CNC', 'Laxmi Engineering', 'Ganesh Turning', 'Balaji Fabricators',
  'Mahalaxmi Tools', 'Jai Hind Machining', 'Sri Ram Components', 'Durga Forgings', 'Annapurna Engineering',
  'Venkatesh Precision', 'Siddhivinayak Works', 'Bharat Machine Tools', 'Kalpataru Engineering', 'Vishwakarma Industries',
  'Trimurti CNC', 'Sangam Fabrication', 'Navkar Precision', 'Shakti Machining']
const CITIES = [['Pune', 'Maharashtra', '411018'], ['Nashik', 'Maharashtra', '422007'], ['Aurangabad', 'Maharashtra', '431136'],
  ['Kolhapur', 'Maharashtra', '416122'], ['Rajkot', 'Gujarat', '360024'], ['Coimbatore', 'Tamil Nadu', '641021'],
  ['Bengaluru', 'Karnataka', '560058'], ['Faridabad', 'Haryana', '121003'], ['Ludhiana', 'Punjab', '141010']]
const INDUSTRIES = ['Pumps and valves', 'Automotive', 'Agricultural equipment', 'Power generation', 'Material handling']
const BASE36 = '0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ'

let mobileCounter = 0
const admin = await devToken('FACTORY_HUB_SUPER_ADMIN')
const tier = await testTier()
seedStaff()  // before customers: they are assigned a relationship manager and an engineer

for (const [index, status] of CUSTOMER_STATUSES.entries()) {
  for (const n of [1, 2]) await seedCustomer(status, n, index)
}
for (const [index, status] of VENDOR_STATUSES.entries()) {
  for (const n of [1, 2]) await seedVendor(status, n, index)
}
await seedRfqs()
setPasswords()
console.log(`\nDone. Every test account's password is ${PASSWORD}`)

// ---- Leads and RFQs ---------------------------------------------------------------------------------

/**
 * Leads and RFQs through the real API, one or more in each enquiry status built so far. Skipped when any
 * RFQ exists, so a re-run never doubles them.
 */
async function seedRfqs() {
  if (sql('select count(*) from rfq.rfq') !== '0') {
    console.log('rfqs     skipped: the database already has leads or RFQs')
    return
  }
  const sales = await devToken('FACTORY_HUB_SALES')
  const engineer = await devToken('FACTORY_HUB_ENGINEER')
  const checker = await devToken('FACTORY_HUB_ENGINEER')  // a second engineer for the release check
  const customer = (email) => sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const vendor = (status, n) => customer(`${slug(status)}-${n}@vendor.example`)

  // Portal RFQs, from customers whose KYC and NDA/MSA allow RFQs.
  const draft = await portalRfq(customer('account-active-1@customer.example'), 'Pump impeller castings', [
    { name: 'Impeller', customerPartNumber: 'SP-IMP-210', material: 'CF8M', quantity: 300, tolerance: '±0.1 mm' }], false)
  console.log(`rfq      DRAFT                    ${draft.title}`)

  const inReview = await portalRfq(customer('account-active-2@customer.example'), 'Valve bodies, first batch', [
    { name: 'Valve body', customerPartNumber: 'DV-VB-40', material: 'WCB', quantity: 150, tolerance: '±0.05 mm' },
    { name: 'Bonnet', customerPartNumber: 'DV-BN-40', material: 'WCB', quantity: 150, tolerance: '±0.05 mm' }])
  console.log(`rfq      ${inReview.status.padEnd(24)} ${inReview.leadNumber} ${inReview.title}`)

  const queried = await portalRfq(customer('first-order-in-progress-1@customer.example'), 'Gearbox housings, batch of 120', [
    { name: 'Housing', customerPartNumber: 'NG-4471', material: 'EN8', quantity: 120, tolerance: '±0.02 mm' }])
  await review(engineer, queried)
  const drawing = queried.parts[0].current.files.find((f) => f.kind === 'DRAWING_2D').file.id
  await call('POST', `/rfqs/${queried.id}/queries`, engineer, {
    partId: queried.parts[0].id, subject: 'Bore tolerance',
    message: { body: 'Is ±0.02 mm needed on both bores, or only on the main bearing bore?',
      markup: { fileId: drawing, page: 1, areas: [{ x: 0.17, y: 0.36, width: 0.36, height: 0.3 }] } },
  })
  console.log(`rfq      QUERIES_OPEN             ${queried.leadNumber} ${queried.title}`)

  const ready = await portalRfq(customer('first-order-in-progress-2@customer.example'), 'Motor end shields', [
    { name: 'End shield', customerPartNumber: 'VM-ES-90', material: 'FG260', quantity: 500, tolerance: '±0.03 mm' }])
  await review(engineer, ready)
  await release(engineer, checker, ready)
  console.log(`rfq      IN_REVIEW (released)     ${ready.leadNumber} ${ready.title}`)

  const sent = await portalRfq(customer('active-verified-partner-1@customer.example'), 'Compressor crankshafts', [
    { name: 'Crankshaft', customerPartNumber: 'KC-CS-12', material: 'EN19', quantity: 80, tolerance: '±0.01 mm' },
    { name: 'Connecting rod', customerPartNumber: 'KC-CR-12', material: 'EN24', quantity: 160, tolerance: '±0.02 mm' }])
  await review(engineer, sent)
  await release(engineer, checker, sent)
  const invited = [vendor('ACTIVE', 1), vendor('PILOT_ORDER', 1), vendor('APPROVED_ACTIVE_VENDOR', 1)]
  await call('POST', `/rfqs/${sent.id}/vendor-invites`, engineer,
    { vendorIds: invited, dueDate: isoDate(7), instructions: 'Quote ex-works, including deburring and rust-preventive oil.' })
  for (const [i, vendorId] of invited.slice(0, 2).entries()) {
    const token = await devToken('VENDOR_SUPER_ADMIN', vendorId)
    const refNo = (await call('GET', '/vendor-rfqs', token))[0].refNo
    const detail = await call('GET', `/vendor-rfqs/${refNo}`, token)
    await call('PUT', `/vendor-rfqs/${refNo}/quote`, token, {
      remarks: i === 0 ? 'Price ex-works Pune.' : 'Includes induction hardening.',
      lines: detail.parts.map((part, p) => ({ partId: part.partId, feasibility: i === 1 && p === 1 ? 'CAN_MAKE_WITH_CHANGES' : 'CAN_MAKE',
        unitPrice: [[2450, 610], [2380, 655]][i][p] ?? 1000, leadTimeDays: [28, 35][i],
        remarks: i === 1 && p === 1 ? 'Suggest 0.5 mm larger fillet at the big end.' : undefined })),
    })
  }
  console.log(`rfq      SENT_TO_VENDORS          ${sent.leadNumber} ${sent.title} (3 vendors, 2 quotes)`)

  const notQuoted = await portalRfq(customer('active-verified-partner-2@customer.example'), 'Turbine blade root blocks', [
    { name: 'Root block', customerPartNumber: 'ST-RB-07', material: 'Inconel 718', quantity: 40, tolerance: '±0.005 mm' }])
  await review(engineer, notQuoted)
  await release(engineer, checker, notQuoted)
  await call('POST', `/rfqs/${notQuoted.id}/vendor-invites`, engineer,
    { vendorIds: [vendor('APPROVED_ACTIVE_VENDOR', 2)], dueDate: isoDate(5) })
  await call('POST', `/rfqs/${notQuoted.id}/no-quote`, engineer,
    { reason: 'No approved vendor can hold ±0.005 mm on Inconel 718 at this quantity.' })
  console.log(`rfq      NOT_QUOTED               ${notQuoted.leadNumber} ${notQuoted.title}`)

  // Sales enquiries.
  const prospect = await call('POST', '/rfqs/enquiries', sales, {
    client: { companyName: 'Tapi Conveyors Pvt Ltd', gstin: taxIds().gstin, contactName: 'Rakesh Mehta',
      contactEmail: 'rakesh.mehta@tapi-conveyors.example', contactMobile: nextMobile() },
    details: { title: 'Conveyor idler rollers', requirements: 'About 2,000 rollers a year; sample order of 200 first.' },
  })
  console.log(`rfq      ${prospect.status.padEnd(24)} ${prospect.leadNumber} ${prospect.title} (not yet a customer)`)

  const verified = await salesEnquiry(sales, 'account-active-1@customer.example', 'Hydraulic cylinder end caps',
    { name: 'End cap', customerPartNumber: 'SP-EC-63', material: 'EN8', quantity: 400, tolerance: '±0.05 mm' })
  const moved = await call('POST', `/rfqs/${verified.id}/actions`, sales, { action: 'verify-details' })
  console.log(`rfq      ${moved.status.padEnd(24)} ${moved.leadNumber} Hydraulic cylinder end caps (Sales enquiry)`)

  const incomplete = await salesEnquiry(sales, 'account-active-2@customer.example', 'Flanges for export order',
    { name: 'Weld neck flange', material: 'A105', quantity: 600 })
  const returned = await call('POST', `/rfqs/${incomplete.id}/actions`, sales,
    { action: 'return-details', reason: 'Please send the flange drawing with the pressure class and the tolerance.' })
  console.log(`rfq      ${returned.status.padEnd(24)} ${returned.leadNumber} Flanges for export order (Sales enquiry)`)
}

/** A customer's RFQ with its parts, each with a 2D drawing; submitted unless told otherwise. */
async function portalRfq(customerId, title, parts, submit = true) {
  const token = await devToken('CUSTOMER_SUPER_ADMIN', customerId)
  const company = sql(`select company_name from customer.customer where id = '${customerId}'`)
  const rfq = await call('POST', '/rfqs', token)
  await call('PUT', `/rfqs/${rfq.id}/details`, token,
    { title, requirements: 'Machined all over as per drawing. Packing in wooden boxes, delivery to our plant.' })
  for (const part of parts) {
    const fileId = await uploadBytes(token, 'RFQ_FILE', `${part.customerPartNumber}-rev-A.pdf`, 'application/pdf',
      drawingPdf(company, part))
    await call('POST', `/rfqs/${rfq.id}/parts`, token, { ...part, files: [{ kind: 'DRAWING_2D', fileId }] })
  }
  if (!submit) return call('GET', `/rfqs/${rfq.id}`, token)
  await call('POST', `/rfqs/${rfq.id}/actions`, token, { action: 'submit' })
  return call('GET', `/rfqs/${rfq.id}`, await devToken('FACTORY_HUB_ENGINEER'))
}

/** A Sales enquiry for an existing customer (linked by contact email) with one part. */
async function salesEnquiry(sales, email, title, part) {
  const company = sql(`select company_name from customer.customer c join iam.user_account u on u.tenant_id = c.id
    where lower(u.email) = lower('${email}')`)
  const rfq = await call('POST', '/rfqs/enquiries', sales, {
    client: { companyName: company, contactName: 'Purchase team', contactEmail: email },
    details: { title, requirements: 'Enquiry received by phone; drawing attached by Sales.' },
  })
  const fileId = await uploadBytes(sales, 'ENQUIRY_FILE', `${part.customerPartNumber ?? 'enquiry'}-drawing.pdf`, 'application/pdf',
    drawingPdf(company, part))
  await call('POST', `/rfqs/${rfq.id}/parts`, sales, { ...part, files: [{ kind: 'DRAWING_2D', fileId }] })
  return rfq
}

/** Engineering review of every part: feasible, CNC and VMC, with a description for vendors. */
async function review(engineer, rfq) {
  for (const part of rfq.parts) {
    const p = part.current
    await call('PUT', `/rfqs/${rfq.id}/parts/${part.id}/review`, engineer, {
      feasibility: 'FEASIBLE', dfmNotes: 'Standard machining; no changes needed.', requiredSkills: ['CNC', 'VMC'],
      vendorDescription: `${p.name}, ${p.material}, ${p.quantity} pcs, tolerance ${p.tolerance}. Machined all over.`,
    })
  }
}

/** Anonymises every drawing (title block replaced, client name masked), releases and has a second engineer check. */
async function release(engineer, checker, rfq) {
  const view = await call('GET', `/rfqs/${rfq.id}/anonymisation`, engineer)
  for (const source of view.sources) {
    await call('POST', `/rfqs/${rfq.id}/anonymisation/sources/${source.file.id}/flatten`, engineer, {
      titleBlock: { x: 0.66, y: 0.76, width: 0.31, height: 0.2 },
      masks: [{ x: 0.06, y: 0.08, width: 0.7, height: 0.07, page: 1 }],
    })
  }
  const prepared = await call('POST', `/rfqs/${rfq.id}/anonymisation/release`, engineer,
    { checklist: ['NAME_LOGO', 'ADDRESS_CONTACT', 'PART_NUMBERS', 'TITLE_BLOCK', 'METADATA'] })
  if (prepared.awaitingCheck) {
    await call('POST', `/rfqs/${rfq.id}/anonymisation/releases/${prepared.awaitingCheck.id}/approve`, checker,
      { note: 'Checked: no client name, logo or part numbers left.' })
  }
}

/** A one-page landscape drawing with the client's name in the header and title block, as a real one would have. */
function drawingPdf(company, part) {
  const text = (value) => String(value ?? '').replace(/[()\\]/g, '').replace(/[^\x20-\x7E]/g, '+-')
  const content = [
    '0.2 w 30 30 782 535 re S 560 30 252 110 re S',
    `BT /F1 20 Tf 60 520 Td (${text(company).toUpperCase()} - CONFIDENTIAL) Tj ET`,
    `BT /F1 11 Tf 570 120 Td (${text(company)}) Tj ET`,
    `BT /F1 11 Tf 570 100 Td (Part No. ${text(part.customerPartNumber ?? '-')}  Rev A) Tj ET`,
    `BT /F1 11 Tf 570 80 Td (Material ${text(part.material)}  Scale 1:2) Tj ET`,
    `BT /F1 11 Tf 570 60 Td (Tolerance ${text(part.tolerance ?? 'general')}) Tj ET`,
    '2 w 150 200 300 180 re S 270 260 m 330 260 l 330 320 l 270 320 l h S',
    `BT /F1 12 Tf 150 400 Td (${text(part.name).toUpperCase()}) Tj ET`,
  ].join('\n')
  const objects = ['<< /Type /Catalog /Pages 2 0 R >>', '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 842 595] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>',
    `<< /Length ${content.length} >>\nstream\n${content}\nendstream`, '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
    `<< /Author (${text(company)}) /Title (${text(part.customerPartNumber ?? part.name)}) >>`]
  let out = '%PDF-1.7\n'
  const offsets = []
  objects.forEach((object, i) => { offsets.push(out.length); out += `${i + 1} 0 obj\n${object}\nendobj\n` })
  const xref = out.length
  out += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n` + offsets.map((o) => `${String(o).padStart(10, '0')} 00000 n \n`).join('')
  out += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /Info 6 0 R >>\nstartxref\n${xref}\n%%EOF\n`
  return Buffer.from(out, 'latin1')
}

// ---- Customers ---------------------------------------------------------------------------------------

async function seedCustomer(target, n, index) {
  const email = `${slug(target)}-${n}@customer.example`
  if (exists(email)) return repairCustomer(email, target, n)
  const [city, state, pincode] = CITIES[(index * 2 + n) % CITIES.length]
  const companyName = `${CUSTOMER_NAMES[index]} ${n === 1 ? 'Pvt Ltd' : 'Industries'}`
  const contactName = person(index * 2 + n)
  await call('POST', '/auth/signup/customer', null, {
    token: await registrationLink(email, 'CUSTOMER'), companyName, contactName, mobile: nextMobile(),
    location: city, primaryIndustry: INDUSTRIES[(index + n) % INDUSTRIES.length], otpChannel: 'EMAIL', password: PASSWORD,
  })
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const reached = await customerWorkflow(id, target, n, { companyName, city, state, pincode })
  if (reached !== target) force('customer', id, reached, target)
  console.log(`customer ${target.padEnd(24)} ${email}`)
}

/** Takes the customer as far as the built workflow goes towards the target; returns the status reached. */
async function customerWorkflow(id, target, n, company) {
  if (target === 'LEAD') {
    if (n === 2) await customerProfile(await devToken('CUSTOMER_SUPER_ADMIN', id), company)  // partly filled in
    return 'LEAD'
  }
  const token = await devToken('CUSTOMER_SUPER_ADMIN', id)
  await customerProfile(token, company)
  for (const [code, file] of [['GST_CERTIFICATE', 'GST-certificate.pdf'], ['PAN_CARD', 'PAN-card.pdf'],
    ['INCORPORATION_CERTIFICATE', 'Certificate-of-incorporation.pdf'], ['BANK_PROOF', 'Cancelled-cheque.pdf']]) {
    await call('PUT', `/customers/me/kyc/documents/${code}`, token, { fileId: await upload(token, 'CUSTOMER_KYC', file) })
  }
  await call('POST', '/customers/me/kyc/submit', token)
  if (target === 'KYC_SUBMITTED') return target

  const detail = await call('GET', `/customers/${id}`, admin)
  for (const item of detail.kyc.checklist.filter((i) => i.document)) {
    const reject = target === 'KYC_REJECTED' && item.code === (n === 1 ? 'BANK_PROOF' : 'GST_CERTIFICATE')
    await call('POST', `/customers/${id}/kyc/documents/${item.document.id}/decision`, admin, reject
      ? { approve: false, reason: n === 1 ? 'The cheque is not cancelled and the IFSC is not readable.' : 'This certificate is for a different GSTIN.' }
      : { approve: true })
  }
  if (target === 'KYC_REJECTED') {
    await call('POST', `/customers/${id}/kyc/decision`, admin, { decision: 'RETURN', note: 'Please upload a corrected document; see the note on it.' })
    return target
  }
  await call('POST', `/customers/${id}/kyc/decision`, admin, { decision: 'VERIFY' })
  if (target === 'KYC_VERIFIED') return target
  return accountSetUp(id, target, n)
}

/** Needs profile, team, payment terms, NDA and MSA, activation (EP-07, EP-08), as far as the target needs. */
async function accountSetUp(id, target, n) {
  const token = await devToken('CUSTOMER_SUPER_ADMIN', id)
  await call('PUT', `/customers/${id}/needs-profile`, admin, n === 1
    ? { processes: ['CNC', 'VMC'], materials: 'EN8, EN24, SS304', monthlyVolume: '1,500 parts', batchSize: '100 to 300', tolerances: '±0.02 mm on bores' }
    : { processes: ['HEAVY_FABRICATION', 'CUTTING'], materials: 'IS 2062 plate, MS sections', monthlyVolume: '40 tonnes', batchSize: '5 to 20 assemblies', tolerances: '±1 mm' })
  const sales = sql(`select id from iam.user_account where email = '${STAFF[0].email}'`)
  await call('PUT', `/customers/${id}/assignment`, admin, { rmUserId: sales })
  await call('POST', `/customers/${id}/assignment/auto`, admin)
  await call('PUT', '/customers/me/payment-terms', token, { terms: n === 1 ? 'ADVANCE' : 'MILESTONE' })
  if (target === 'PROFILED') return target

  const sent = await call('POST', `/customers/${id}/agreements/send`, admin)
  const [nda, msa] = ['NDA', 'MSA'].map((kind) => sent.agreements.find((a) => a.kind === kind && a.current))
  if (target === 'AGREEMENTS_PENDING') {
    // 1: nothing signed yet; 2: NDA signed and waiting to be checked.
    if (n === 2) await signedCopy(token, nda)
    return target
  }
  for (const agreement of [nda, msa]) {
    await signedCopy(token, agreement)
    await call('POST', `/customers/${id}/agreements/${agreement.id}/decision`, admin, { approve: true })
  }
  await call('POST', `/customers/${id}/activate`, admin)
  return 'ACCOUNT_ACTIVE'
}

async function signedCopy(token, agreement) {
  const fileId = await upload(token, 'CUSTOMER_AGREEMENT', `${agreement.kind}-signed.pdf`)
  await call('PUT', `/customers/me/agreements/${agreement.id}/signed-copy`, token, { fileId })
}

/** A customer an earlier run moved past KYC Verified directly: set back and taken through the set-up. */
async function repairCustomer(email, target, n) {
  if (!ACCOUNT_STATUSES.includes(target)) return console.log(`skip ${email} (exists)`)
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const set = sql(`select (select count(*) from customer.needs_profile where customer_id = '${id}')
                        + (select count(*) from customer.agreement where customer_id = '${id}')`)
  if (set !== '0') return console.log(`skip ${email} (exists)`)
  const status = sql(`select status from customer.customer where id = '${id}'`)
  force('customer', id, status, 'KYC_VERIFIED', RESET_NOTE)
  const reached = await accountSetUp(id, target, n)
  if (reached !== target) force('customer', id, reached, target)
  console.log(`customer ${target.padEnd(24)} ${email} (account set up again)`)
}

async function customerProfile(token, { companyName, city, state, pincode }) {
  const { gstin, pan } = taxIds()
  await call('PUT', '/customers/me/kyc/profile', token, {
    legalName: companyName.replace('Pvt Ltd', 'Private Limited'), gstin, pan,
    addresses: [{ kind: 'REGISTERED', addressLine: `Plot ${10 + (mobileCounter % 80)}, MIDC Industrial Area`, city, state, pincode }],
    bankAccountName: companyName, bankAccountNumber: String(50200000000000 + mobileCounter), bankIfsc: 'HDFC0001234', bankName: 'HDFC Bank',
  })
}

// ---- Vendors -------------------------------------------------------------------------------------------

async function seedVendor(target, n, index) {
  const email = `${slug(target)}-${n}@vendor.example`
  if (exists(email)) return repairVendor(email, target, n, index)
  const [city, state, pincode] = CITIES[(index + n) % CITIES.length]
  const companyName = `${VENDOR_NAMES[index]} ${n === 1 ? 'Works' : 'Engineering Co'}`
  const ids = taxIds()
  await call('POST', '/auth/signup/vendor', null, {
    token: await registrationLink(email, 'VENDOR'), companyName, contactName: person(index * 3 + n), mobile: nextMobile(),
    gstin: ids.gstin, factoryLocation: city, otpChannel: 'EMAIL', password: PASSWORD,
  })
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  const reached = await vendorWorkflow(id, target, n, { companyName, city, state, pincode, pan: ids.pan })
  if (reached !== target) force('vendor', id, reached, target)
  console.log(`vendor   ${target.padEnd(24)} ${email}`)
}

async function vendorWorkflow(id, target, n, company) {
  const token = await devToken('VENDOR_SUPER_ADMIN', id)
  const incomplete = target === 'DOCUMENTS_INCOMPLETE' && n === 1  // submitted with things missing
  await call('PUT', '/vendors/me/application', token, {
    legalName: company.companyName, pan: company.pan, factoryAddress: `Gat ${100 + (mobileCounter % 300)}, MIDC`,
    factoryCity: company.city, factoryState: company.state, factoryPincode: company.pincode,
    bankAccountName: company.companyName, bankAccountNumber: incomplete ? '' : String(33440000000 + mobileCounter),
    bankIfsc: 'SBIN0001234', bankName: 'State Bank of India',
  })
  if (!incomplete) {
    await call('POST', '/vendors/me/application/machines', token, {
      machines: [
        { machineType: 'VMC', make: 'BFW', model: 'BMV 45', quantity: 1 + n, bedSize: '800 x 450 mm', precision: '±0.01 mm' },
        { machineType: 'CNC lathe', make: 'Ace Micromatic', model: 'LT-20', quantity: 2, bedSize: 'Ø400 x 600 mm', precision: '±0.02 mm' },
      ],
    })
  }
  const documents = [['GST_CERTIFICATE', 'GST-certificate.pdf'], ['PAN_CARD', 'PAN-card.pdf'], ['BANK_PROOF', 'Bank-letter.pdf']]
  for (const [code, file] of incomplete ? documents.slice(0, 1) : documents) {
    await call('PUT', `/vendors/me/application/documents/${code}`, token, { fileId: await upload(token, 'VENDOR_DOCUMENT', file) })
  }
  const submitted = await call('POST', '/vendors/me/application/submit', token)
  if (incomplete || target === 'APPLIED') return submitted.status
  if (target === 'DOCUMENTS_INCOMPLETE') {
    await call('POST', `/vendors/${id}/return`, admin, { reason: 'The bank letter is not signed. Please upload a signed copy.' })
    return target
  }
  if (target === 'REJECTED') {
    await call('POST', `/vendors/${id}/reject`, admin, {
      reason: n === 1 ? 'The machines listed do not match our current needs.' : 'The GST registration is for a trading business, not manufacturing.',
    })
    return target
  }
  // Desk screening, then the later statuses.
  await call('POST', `/vendors/${id}/screening/tax-id-check`, admin)
  const detail = await call('GET', `/vendors/${id}`, admin)
  for (const machine of detail.application.machines) {
    await call('POST', `/vendors/${id}/machines/${machine.id}/claim`, admin, { accept: true })
  }
  const skills = detail.screening.skills.filter((s) => ['CNC', 'VMC', 'TURNING'].includes(s.code)).map((s) => s.id)
  await call('PUT', `/vendors/${id}/screening`, admin, { skillIds: skills, tierId: tier, note: 'Test data: screened by the seed script.' })
  await call('POST', `/vendors/${id}/screening/complete`, admin)
  return VALIDATION.includes(target) ? validation(id, target, n, company.city) : 'DESK_SCREENED'
}

/**
 * Site visit, technical audit, rate card, agreements and activation through the API (EP-10 to EP-12), as far
 * as the target; returns the status reached. Audits are booked with the seeded auditor; decisions are the
 * admin's. Booked visits fall in the coming two weeks; finished ones are dated a few hours before they ended.
 */
async function validation(id, target, n, city) {
  const step = (status) => VALIDATION.indexOf(target) <= VALIDATION.indexOf(status)
  const auditor = sql(`select id from iam.user_account where email = 'auditor@staff.example'`)
  const day = 1 + ((VALIDATION.indexOf(target) * 2 + n) % 14)
  const book = (days, agenda) => call('POST', `/vendors/${id}/audits`, admin, {
    scheduledFor: inDays(days, 10 + (n % 2) * 4), auditorUserId: auditor, agenda, confirmDoubleBooking: true,
  })
  const decide = (auditId, action, reason, summary) => call('POST', `/audits/${auditId}/decision`, admin, { action, reason, summary })
  const done = (status) => {
    sql(`update field_audit.audit set scheduled_for = completed_at - interval '3 hours'
          where vendor_id = '${id}' and status = 'COMPLETED' and scheduled_for > completed_at`)
    return status
  }

  const site = await book(day, 'Factory walk-through; registration, electricity bill and factory licence; machine list')
  if (target === 'SITE_VISIT_SCHEDULED') return target
  const flagged = target === 'LOCATION_FLAGGED'
  await call('PUT', `/audits/${site.id}/location`, admin, {
    matchesRegistration: true, matchesElectricityBill: true, matchesFactoryLicence: !flagged,
    note: flagged ? 'The factory licence names Plot 12; the unit visited is Plot 21.' : undefined,
  })
  if (flagged) {
    await decide(site.id, 'flag-location', 'The factory licence shows a different plot number from the registration.')
    return done(target)
  }
  const [lat, lng] = coordinates(city, n)
  await call('PUT', `/audits/${site.id}/gps`, admin, { latitude: lat, longitude: lng, accuracyM: 8 + n })
  for (const [caption, colour] of [['Machining bay', [40, 90, 160]], ['Inspection room', [60, 140, 110]]]) {
    const fileId = await uploadBytes(admin, 'AUDIT_EVIDENCE', `${slug(caption)}.png`, 'image/png', png(colour))
    await call('POST', `/audits/${site.id}/photos`, admin, { fileId, caption, latitude: lat, longitude: lng })
  }
  await decide(site.id, 'verify-location', undefined, 'Address matches all three records. Clean, well-lit shop floor.')
  const infrastructure = (await call('GET', '/settings/audit-checklists/INFRASTRUCTURE', admin)).filter((item) => item.active)
  const score = (auditId, items, values) => call('PUT', `/audits/${auditId}/scores`, admin, {
    scores: items.map((item, i) => ({ itemId: item.id, score: values[i % values.length], note: 'Seen on site' })),
  })
  if (target === 'LOCATION_VERIFIED') {
    if (n === 2) await score(site.id, infrastructure, [4, 3, 4, 5, 4])  // 1: still to score; 2: ready to pre-qualify
    return done(target)
  }
  await score(site.id, infrastructure, [4, 3, 4, 5, 4])
  await call('POST', `/vendors/${id}/prequalification/approve`, admin)
  if (target === 'PRE_QUALIFIED') return done(target)

  const technical = await book(day + 2, 'Machine and calibration checks; quality system; sample job (flange, EN8)')
  if (target === 'TECHNICAL_AUDIT') return done(target)
  if (target === 'CAPA_REQUESTED') {
    await decide(technical.id, 'request-capa',
      'Calibrate the height gauge and keep the record. Document the final inspection with a signed report per batch.')
    return done(target)
  }
  const detail = await call('GET', `/audits/${technical.id}`, admin)
  for (const machine of detail.machines) {
    await call('PUT', `/audits/${technical.id}/machines/${machine.machineId}`, admin, {
      present: true, precisionLimit: machine.declaredPrecision ?? '±0.02 mm', calibrationStatus: 'CALIBRATED',
      calibrationDue: isoDate(180 + n * 30),
    })
  }
  const qms = (await call('GET', '/settings/audit-checklists/QMS', admin)).filter((item) => item.active)
  await score(technical.id, qms, [4, 4, 3, 4, 5])
  await call('POST', `/audits/${technical.id}/certificates`, admin, {
    kind: 'ISO_9001', name: 'ISO 9001:2015', fileId: await upload(admin, 'AUDIT_DOCUMENT', 'ISO-9001.pdf'), expiresOn: isoDate(400),
  })
  await call('PUT', `/audits/${technical.id}/sample-job`, admin, {
    mode: 'SAMPLE_JOB', description: 'Flange, EN8, 4 holes', measurements: [
      { characteristic: 'Bore diameter', nominal: 25, lowerTolerance: 0, upperTolerance: 0.021, measured: 25.012 },
      { characteristic: 'Overall length', nominal: 80, lowerTolerance: -0.1, upperTolerance: 0.1, measured: 79.96 },
      { characteristic: 'PCD', nominal: 60, lowerTolerance: -0.05, upperTolerance: 0.05, measured: 60.02 },
    ],
  })
  await decide(technical.id, 'approve-technical', undefined, 'All machines present and calibrated. Sample within tolerance.')
  if (target === 'TECHNICALLY_APPROVED') return done(target)

  await call('PUT', `/vendors/${id}/rate-card`, admin, {
    rates: [{ machineType: 'VMC', hourlyRate: 800 + n * 75 }, { machineType: 'CNC lathe', hourlyRate: 600 + n * 50 }],
    materialHandlingCost: 500, capacityHoursPerMonth: 350 + n * 50, paymentTermsDays: n === 1 ? 45 : 30,
  })
  await call('POST', `/vendors/${id}/commercials/agree`, admin)
  if (target === 'COMMERCIALS_AGREED') return done(target)
  const sent = await call('POST', `/vendors/${id}/agreements/send`, admin)
  const vendorToken = await devToken('VENDOR_SUPER_ADMIN', id)
  const sign = async (agreement) => {
    const fileId = await upload(vendorToken, 'VENDOR_AGREEMENT', `${agreement.kind}-signed.pdf`)
    await call('PUT', `/vendors/me/agreements/${agreement.id}/signed-copy`, vendorToken, { fileId })
  }
  if (target === 'AGREEMENT_ON_HOLD') {
    if (n === 2) await sign(sent.agreements[0])  // 1: nothing signed; 2: one signed copy waiting to be checked
    return done(target)
  }
  for (const agreement of sent.agreements) {
    await sign(agreement)
    await call('POST', `/vendors/${id}/agreements/${agreement.id}/decision`, admin, { approve: true })
  }
  if (target === 'AGREEMENTS_SIGNED') return done(target)
  await call('POST', `/vendors/${id}/activate`, admin)
  return done('ACTIVE')
}

/** A vendor an earlier run moved past Desk Screened directly: set back and taken through validation. */
async function repairVendor(email, target, n, index) {
  if (!VALIDATION.includes(target)) return console.log(`skip ${email} (exists)`)
  const id = sql(`select tenant_id from iam.user_account where lower(email) = lower('${email}')`)
  if (sql(`select count(*) from field_audit.audit where vendor_id = '${id}'`) !== '0') return console.log(`skip ${email} (exists)`)
  const status = sql(`select status from vendor.vendor where id = '${id}'`)
  if (status !== 'DESK_SCREENED') force('vendor', id, status, 'DESK_SCREENED', VENDOR_RESET_NOTE)
  const [city] = CITIES[(index + n) % CITIES.length]
  const reached = await validation(id, target, n, city)
  if (reached !== target) force('vendor', id, reached, target)
  console.log(`vendor   ${target.padEnd(24)} ${email} (validated again)`)
}

/** Desk screening needs a tier; real tiers wait for O-09, so test data uses a clearly named one. */
async function testTier() {
  const tiers = await call('GET', '/settings/tiers', admin)
  const existing = tiers.find((t) => t.name === 'Test tier')
  if (existing) return existing.id
  return (await call('POST', '/settings/tiers', admin, {
    name: 'Test tier', description: 'Local test data only; real tiers wait for O-09', active: true, sortOrder: 10,
  })).id
}

// ---- Staff and passwords ---------------------------------------------------------------------------------

function seedStaff() {
  for (const staff of STAFF) {
    if (exists(staff.email)) {
      console.log(`skip ${staff.email} (exists)`)
      continue
    }
    const id = randomUUID()
    sql(`insert into iam.user_account (id, email, display_name, audience, status, password_hash, email_verified_at,
           preferred_otp_channel, created_at, updated_at, version)
         values ('${id}', '${staff.email}', '${staff.name}', 'FACTORY_HUB', 'ACTIVE', null, now(), 'EMAIL', now(), now(), 0);
         insert into iam.user_role (user_id, role_code, granted_at) values ('${id}', '${staff.role}', now());`)
    console.log(`staff    ${staff.role.padEnd(24)} ${staff.email}`)
  }
}

function setPasswords() {
  const hash = sql(`select password_hash from iam.user_account where email like '%@customer.example' and password_hash is not null limit 1`)
  if (!hash) fail('No seeded account to copy the password hash from')
  // Sign-up leaves accounts waiting for the first email code; test accounts are verified straight away.
  const emails = [...EARLIER, ...STAFF.map((s) => s.email)].map((e) => `'${e}'`).join(', ')
  const changed = sql(`with updated as (
      update iam.user_account set password_hash = '${hash}', status = 'ACTIVE',
             email_verified_at = coalesce(email_verified_at, now()), failed_login_count = 0, locked_until = null, updated_at = now()
       where email like '%@customer.example' or email like '%@vendor.example' or email in (${emails})
      returning 1) select count(*) from updated`)
  console.log(`${changed} test accounts active with the common password`)
}

// ---- Helpers ---------------------------------------------------------------------------------------------

/** Moves a record on in the database, for statuses whose workflow actions do not exist yet. */
function force(kind, id, from, to, note = FORCED_NOTE) {
  const table = kind === 'customer' ? 'customer.customer' : 'vendor.vendor'
  const history = kind === 'customer' ? 'customer.customer_status_history' : 'vendor.vendor_status_history'
  sql(`update ${table} set status = '${to}', updated_at = now(), version = version + 1 where id = '${id}';
       insert into ${history} (id, ${kind}_id, from_status, to_status, reason, changed_at)
       values ('${randomUUID()}', '${id}', '${from}', '${to}', '${note}', now());`)
}

async function registrationLink(email, audience) {
  // Local only: clear the link rate-limit counters so 60 sign-ups fit in one run.
  execFileSync('docker', ['exec', REDIS, 'sh', '-c', "redis-cli --scan --pattern 'iam:rate:*' | xargs -r redis-cli del > /dev/null"])
  await call('POST', '/auth/registration-links', null, { email, audience })
  for (let attempt = 0; attempt < 40; attempt++) {
    const log = readFileSync(LOG, 'utf8')
    const at = log.lastIndexOf(`to=${email} `)
    const match = at >= 0 && /register\?token=([A-Za-z0-9_-]+)/.exec(log.slice(at))
    if (match) return match[1]
    await new Promise((resolve) => setTimeout(resolve, 250))
  }
  fail(`No registration link for ${email} in ${LOG}`)
}

async function upload(token, purpose, fileName) {
  const bytes = Buffer.from(`%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\n% ${fileName} (test data)\n${'x'.repeat(2000)}\n%%EOF\n`)
  return uploadBytes(token, purpose, fileName, 'application/pdf', bytes)
}

async function uploadBytes(token, purpose, fileName, contentType, bytes) {
  const session = await call('POST', '/files/uploads', token, { purpose, fileName, contentType, sizeBytes: bytes.length })
  const sha256 = createHash('sha256').update(bytes).digest('base64')
  const target = await call('POST', `/files/uploads/${session.fileId}/parts`, token, { partNumber: 1, sha256 })
  const put = await fetch(target.url, { method: 'PUT', headers: target.headers, body: bytes })
  if (!put.ok) fail(`Storage refused the upload: ${put.status} ${await put.text()}`)
  return (await call('POST', `/files/uploads/${session.fileId}/complete`, token)).id
}

async function devToken(role, tenantId) {
  return (await call('POST', '/auth/dev-token', null, { roles: [role], tenantId })).accessToken
}

async function call(method, path, token, body) {
  const response = await fetch(API + path, {
    method,
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await response.text()
  if (!response.ok) fail(`${method} ${path} → ${response.status} ${text}`)
  return text ? JSON.parse(text) : null
}

function sql(statement) {
  return execFileSync('docker', ['exec', '-i', PG, 'sh', '-c', 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d factoryhub -Atq'],
    { input: statement, encoding: 'utf8' }).trim()
}

/** A small PNG photo stand-in: a colour gradient, 240 × 160. */
function png([r, g, b]) {
  const width = 240
  const height = 160
  const raw = Buffer.alloc((width * 3 + 1) * height)
  for (let y = 0; y < height; y++) {
    const row = y * (width * 3 + 1)
    for (let x = 0; x < width; x++) {
      const shade = 0.6 + 0.4 * ((x + y) / (width + height))
      raw.set([Math.round(r * shade), Math.round(g * shade), Math.round(b * shade)], row + 1 + x * 3)
    }
  }
  const chunk = (type, data) => {
    const body = Buffer.concat([Buffer.from(type, 'ascii'), data])
    const length = Buffer.alloc(4)
    length.writeUInt32BE(data.length)
    const crc = Buffer.alloc(4)
    crc.writeUInt32BE(crc32(body))
    return Buffer.concat([length, body, crc])
  }
  const header = Buffer.alloc(13)
  header.writeUInt32BE(width, 0)
  header.writeUInt32BE(height, 4)
  header.set([8, 2, 0, 0, 0], 8)  // 8-bit RGB
  return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk('IHDR', header),
    chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))])
}

function crc32(bytes) {
  let crc = 0xffffffff
  for (const byte of bytes) {
    crc ^= byte
    for (let k = 0; k < 8; k++) crc = crc & 1 ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1
  }
  return (crc ^ 0xffffffff) >>> 0
}

/** Rough factory coordinates near the city centre. */
function coordinates(city, n) {
  const centres = { Pune: [18.6298, 73.7997], Nashik: [19.9975, 73.7898], Aurangabad: [19.8762, 75.3433], Kolhapur: [16.705, 74.2433],
    Rajkot: [22.3039, 70.8022], Coimbatore: [11.0168, 76.9558], Bengaluru: [12.9716, 77.5946], Faridabad: [28.4089, 77.3178],
    Ludhiana: [30.901, 75.8573] }
  const [lat, lng] = centres[city] ?? centres.Pune
  return [Number((lat + n * 0.0123).toFixed(6)), Number((lng - n * 0.0087).toFixed(6))]
}

function inDays(days, hour) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  date.setHours(hour, 0, 0, 0)
  return date.toISOString()
}

function isoDate(days) {
  return inDays(days, 12).slice(0, 10)
}

function exists(email) {
  return sql(`select count(*) from iam.user_account where lower(email) = lower('${email}')`) !== '0'
}

/** A well-formed GSTIN (real check character) whose PAN the fake verifier reports as active. */
function taxIds() {
  const letters = () => String.fromCharCode(65 + Math.floor(Math.random() * 26))
  const pan = letters() + letters() + letters() + 'C' + letters() + String(1000 + Math.floor(Math.random() * 8000)) + letters()
  const first14 = '27' + pan + '1Z'
  let sum = 0
  for (let i = 0; i < 14; i++) {
    const product = BASE36.indexOf(first14[i]) * (i % 2 === 0 ? 1 : 2)
    sum += Math.floor(product / 36) + (product % 36)
  }
  return { gstin: first14 + BASE36[(36 - (sum % 36)) % 36], pan }
}

function person(i) {
  const first = ['Asha', 'Vikram', 'Neha', 'Sanjay', 'Pooja', 'Amit', 'Sneha', 'Rohan', 'Anjali', 'Manoj', 'Deepa', 'Suresh']
  const last = ['Kulkarni', 'Patil', 'Joshi', 'Iyer', 'Shah', 'Reddy', 'Nair', 'Gupta', 'Pawar', 'Menon', 'Bhat']
  return `${first[i % first.length]} ${last[(i * 7) % last.length]}`
}

function nextMobile() {
  mobileCounter += 1
  return `98${String(20000000 + mobileCounter * 7919).slice(-8)}`
}

function slug(status) {
  return status.toLowerCase().replaceAll('_', '-')
}

function arg(name) {
  const at = process.argv.indexOf(name)
  return at > 0 ? process.argv[at + 1] : undefined
}

function fail(message) {
  console.error(message)
  process.exit(1)
}
