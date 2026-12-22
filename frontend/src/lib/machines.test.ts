import { describe, expect, it } from 'vitest'
import { parseMachineRows } from './machines'

describe('parseMachineRows', () => {
  it('reads comma and tab separated rows and skips a header row', () => {
    const { machines, problems } = parseMachineRows(
      'Type\tMake\tModel\tQty\nVMC\tBFW\tBMV 45\t2\t800 x 450 mm\t±0.01 mm\nCNC lathe, Ace, LT-20, 3',
    )
    expect(problems).toEqual([])
    expect(machines).toEqual([
      { machineType: 'VMC', make: 'BFW', model: 'BMV 45', quantity: 2, bedSize: '800 x 450 mm', precision: '±0.01 mm' },
      { machineType: 'CNC lathe', make: 'Ace', model: 'LT-20', quantity: 3, bedSize: undefined, precision: undefined },
    ])
  })

  it('reports rows without a make or with a bad quantity', () => {
    const { machines, problems } = parseMachineRows('VMC\nEDM, Sodick, AQ, 0\n\nGrinding, HMT')
    expect(machines).toHaveLength(1)
    expect(machines[0]).toMatchObject({ machineType: 'Grinding', make: 'HMT', quantity: 1 })
    expect(problems).toEqual([
      'Line 1: needs type, make and a quantity of at least 1',
      'Line 2: needs type, make and a quantity of at least 1',
    ])
  })
})
