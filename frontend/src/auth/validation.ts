import { z } from 'zod'

// Mirrors the server rules (D-14); the server checks again and rejects common passwords.
export const passwordSchema = z
  .string()
  .min(12, 'Use at least 12 characters')
  .max(128, 'Use at most 128 characters')

/** Indian mobile: 10 digits starting 6-9, with or without +91 or a leading 0. */
export const mobileSchema = z
  .string()
  .trim()
  .regex(/^(\+?91[\s-]?|0)?[6-9]\d{4}[\s-]?\d{5}$/, 'Enter a 10-digit Indian mobile number')

export const gstinSchema = z
  .string()
  .trim()
  .toUpperCase()
  .regex(/^\d{2}[A-Z]{5}\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/, 'Enter a valid 15-character GSTIN')

export const otpChannelSchema = z.enum(['EMAIL', 'MOBILE'])
