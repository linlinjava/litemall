import { parseBatchShipLines } from '@/utils/orderBatch'

describe('parseBatchShipLines', () => {
  it('parses comma, Chinese comma and tab separated lines', () => {
    const result = parseBatchShipLines('A001,SF,SF001\nA002，YTO，YTO002\nA003\tZTO\tZTO003')
    expect(result.errors).toEqual([])
    expect(result.items).toEqual([
      { orderSn: 'A001', shipChannel: 'SF', shipSn: 'SF001' },
      { orderSn: 'A002', shipChannel: 'YTO', shipSn: 'YTO002' },
      { orderSn: 'A003', shipChannel: 'ZTO', shipSn: 'ZTO003' }
    ])
  })

  it('ignores blank lines and trims fields', () => {
    const result = parseBatchShipLines('\n  A001 , SF , SF001  \n\n')
    expect(result.errors).toEqual([])
    expect(result.items).toEqual([{ orderSn: 'A001', shipChannel: 'SF', shipSn: 'SF001' }])
  })

  it('reports empty input', () => {
    const result = parseBatchShipLines('   ')
    expect(result.items).toEqual([])
    expect(result.errors.length).toBe(1)
  })

  it('reports malformed and empty field lines', () => {
    const result = parseBatchShipLines('A001,SF\nA002,SF,')
    expect(result.items).toEqual([])
    expect(result.errors).toEqual([
      '第 1 行格式不正确，应为：订单编号,物流公司编码,物流单号',
      '第 2 行存在空字段'
    ])
  })

  it('rejects duplicated order sn and over-long fields', () => {
    const longSn = new Array(65).join('X')
    const result = parseBatchShipLines('A001,SF,SF001\nA001,YTO,YTO002\nA002,SF,' + longSn)
    expect(result.items.length).toBe(1)
    expect(result.errors.length).toBe(2)
    expect(result.errors[0]).toContain('A001')
    expect(result.errors[1]).toContain('63')
  })
})
