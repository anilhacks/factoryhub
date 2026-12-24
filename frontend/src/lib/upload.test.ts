import { describe, expect, it } from 'vitest'
import { previewKind, typeOf } from './upload'

const file = (name: string, type = '') => new File(['x'], name, { type })

describe('typeOf', () => {
  it('names CAD and spreadsheet types the way the API does, whatever the browser says', () => {
    expect(typeOf(file('housing.STEP'))).toBe('model/step')
    expect(typeOf(file('housing.stp', 'application/octet-stream'))).toBe('model/step')
    expect(typeOf(file('plate.dxf', 'application/dxf'))).toBe('image/vnd.dxf')
    expect(typeOf(file('plate.dwg'))).toBe('image/vnd.dwg')
    expect(typeOf(file('bom.xlsx'))).toBe('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet')
    expect(typeOf(file('drawing.pdf'))).toBe('application/pdf')
  })

  it('falls back to the browser type, then to octet-stream', () => {
    expect(typeOf(file('notes.txt', 'text/plain'))).toBe('text/plain')
    expect(typeOf(file('blob'))).toBe('application/octet-stream')
  })
})

describe('previewKind', () => {
  it('shows PDF, images, DXF and STEP; DWG only downloads (D-40)', () => {
    expect(previewKind('application/pdf')).toBe('pdf')
    expect(previewKind('image/png')).toBe('image')
    expect(previewKind('image/vnd.dxf')).toBe('dxf')
    expect(previewKind('model/step')).toBe('step')
    expect(previewKind('image/vnd.dwg')).toBeNull()
  })
})
