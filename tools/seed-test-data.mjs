// Local test data: 2 customers in every customer status, 2 vendors in every vendor status, 5 staff users.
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
setPasswords()
console.log(`\nDone. Every test account's password is ${PASSWORD}`)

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
