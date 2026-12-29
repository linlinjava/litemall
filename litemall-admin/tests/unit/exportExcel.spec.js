import { fetchAllPages, exportRowsToExcel } from '@/utils/exportExcel'

describe('fetchAllPages', () => {
  it('fetches every page until total is reached', async () => {
    const pages = {
      1: [1, 2],
      2: [3, 4],
      3: [5]
    }
    const calls = []
    const result = await fetchAllPages(({ page, limit }) => {
      calls.push({ page, limit })
      return Promise.resolve({ list: pages[page] || [], total: 5 })
    }, { limit: 2 })
    expect(calls).toEqual([
      { page: 1, limit: 2 },
      { page: 2, limit: 2 },
      { page: 3, limit: 2 }
    ])
    expect(result.rows).toEqual([1, 2, 3, 4, 5])
    expect(result.total).toBe(5)
    expect(result.truncated).toBe(false)
  })

  it('stops on empty page and handles zero total', async () => {
    const result = await fetchAllPages(() => Promise.resolve({ list: [], total: 0 }), { limit: 100 })
    expect(result.rows).toEqual([])
    expect(result.total).toBe(0)
    expect(result.truncated).toBe(false)
  })

  it('caps rows at max and marks truncated', async () => {
    const result = await fetchAllPages(({ page, limit }) => {
      const start = (page - 1) * limit
      const list = []
      for (let i = 0; i < limit; i++) {
        list.push(start + i + 1)
      }
      return Promise.resolve({ list, total: 10 })
    }, { limit: 2, max: 3 })
    expect(result.rows).toEqual([1, 2, 3])
    expect(result.total).toBe(10)
    expect(result.truncated).toBe(true)
  })
})

describe('exportRowsToExcel', () => {
  it('maps fields and replaces null/undefined with empty string', () => {
    const excel = { export_json_to_excel: jest.fn() }
    const rows = [
      { id: 1, name: 'apple', remark: null },
      { id: 2, name: undefined, remark: 'ok' }
    ]
    exportRowsToExcel(excel, ['ID', '名称', '备注'], rows, ['id', 'name', 'remark'], '测试')
    expect(excel.export_json_to_excel).toHaveBeenCalledTimes(1)
    expect(excel.export_json_to_excel).toHaveBeenCalledWith({
      header: ['ID', '名称', '备注'],
      data: [
        [1, 'apple', ''],
        [2, '', 'ok']
      ],
      filename: '测试'
    })
  })
})
