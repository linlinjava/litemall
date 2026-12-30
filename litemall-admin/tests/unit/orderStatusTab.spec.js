import { ORDER_TABS, statusesToTabName, tabStatuses } from '@/utils/orderStatusTab'

describe('orderStatusTab', () => {
  it('defines tabs covering all order statuses exactly once', () => {
    const covered = []
    ORDER_TABS.forEach(tab => {
      covered.push(...tab.statuses)
    })
    expect(covered.slice().sort()).toEqual(['101', '102', '103', '201', '202', '203', '301', '401', '402'])
    expect(ORDER_TABS[0].statuses).toEqual([])
  })

  it('maps empty status list to all tab', () => {
    expect(statusesToTabName([])).toBe('all')
    expect(statusesToTabName(undefined)).toBe('all')
  })

  it('maps single status to its tab regardless of type', () => {
    expect(statusesToTabName(['101'])).toBe('unpaid')
    expect(statusesToTabName([201])).toBe('unshipped')
    expect(statusesToTabName(['301'])).toBe('shipped')
  })

  it('maps grouped statuses to tab ignoring order', () => {
    expect(statusesToTabName(['402', '401'])).toBe('completed')
    expect(statusesToTabName(['203', '202'])).toBe('refund')
    expect(statusesToTabName(['103', '102'])).toBe('canceled')
  })

  it('returns empty tab name for combos not matching any tab', () => {
    expect(statusesToTabName(['101', '201'])).toBe('')
    expect(statusesToTabName(['101', ''])).toBe('unpaid')
  })

  it('returns a copy of tab statuses and empty array for unknown tab', () => {
    const statuses = tabStatuses('completed')
    statuses.push('999')
    expect(tabStatuses('completed')).toEqual(['401', '402'])
    expect(tabStatuses('unknown')).toEqual([])
  })
})
