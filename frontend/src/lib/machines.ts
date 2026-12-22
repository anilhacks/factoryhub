import type { Schemas } from './api/client'

type MachineInput = Schemas['MachineInput']

/** Paste rows from a spreadsheet: type, make, model, quantity, bed size, precision (tab or comma separated). */
export function parseMachineRows(text: string): { machines: MachineInput[]; problems: string[] } {
  const machines: MachineInput[] = []
  const problems: string[] = []
  text
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => line.length > 0)
    .forEach((line, index) => {
      const cells = (line.includes('\t') ? line.split('\t') : line.split(',')).map((cell) => cell.trim())
      if (index === 0 && /type/i.test(cells[0] ?? '') && /make/i.test(cells[1] ?? '')) return
      const [machineType = '', make = '', model = '', quantity = '1', bedSize = '', precision = ''] = cells
      const count = Number.parseInt(quantity, 10)
      if (machineType.length < 2 || make.length < 1 || !Number.isInteger(count) || count < 1) {
        problems.push(`Line ${index + 1}: needs type, make and a quantity of at least 1`)
        return
      }
      machines.push({ machineType, make, model: model || undefined, quantity: count, bedSize: bedSize || undefined, precision: precision || undefined })
    })
  return { machines, problems }
}
