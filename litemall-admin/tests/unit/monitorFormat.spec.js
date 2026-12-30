import {
  emptyMetrics,
  normalizeMetrics,
  formatBytes,
  formatPercent,
  formatMillis,
  formatUptime,
  formatDateTime
} from '@/utils/monitorFormat'

describe('normalizeMetrics', () => {
  it('returns safe defaults when payload is missing or null', () => {
    expect(normalizeMetrics(null)).toEqual(emptyMetrics())
    expect(normalizeMetrics(undefined)).toEqual(emptyMetrics())
    expect(normalizeMetrics({ business: null, http: null, executors: null })).toEqual(emptyMetrics())
  })

  it('fills missing counters and lists without throwing', () => {
    const result = normalizeMetrics({
      serverTime: 1767221234567,
      uptimeSeconds: 3600,
      business: {
        orderSubmit: { success: 3, error: null },
        scheduledJob: [{ task: 'db_backup', success: 2 }, null, { task: '', success: 1 }]
      },
      http: {
        total: 50,
        errors5xx: 1,
        byUri: [{ uri: '/wx/goods/list', method: 'GET', count: 50, errors5xx: 1, avgMillis: 12.3 }, {}, null]
      },
      executors: [{ name: 'taskExecutor', active: 1, queued: 2, poolSize: 1, maxPoolSize: 8 }, { name: '' }]
    })
    expect(result.serverTime).toBe(1767221234567)
    expect(result.heapMaxBytes).toBe(0)
    expect(result.business.orderSubmit).toEqual({ success: 3, rejected: 0, error: 0 })
    expect(result.business.payNotify).toEqual({ success: 0, fail: 0 })
    expect(result.business.scheduledJob).toEqual([{ task: 'db_backup', success: 2, fail: 0 }])
    expect(result.http.byUri).toEqual([
      { uri: '/wx/goods/list', method: 'GET', count: 50, errors5xx: 1, avgMillis: 12.3 }
    ])
    expect(result.executors).toEqual([
      { name: 'taskExecutor', active: 1, queued: 2, poolSize: 1, maxPoolSize: 8 }
    ])
  })
})

describe('formatters', () => {
  it('formats bytes into readable units', () => {
    expect(formatBytes(0)).toBe('0 B')
    expect(formatBytes(null)).toBe('0 B')
    expect(formatBytes(123456)).toBe('121 KB')
    expect(formatBytes(518979584)).toBe('495 MB')
    expect(formatBytes(123456789)).toBe('118 MB')
  })

  it('formats cpu ratios and millis with one decimal', () => {
    expect(formatPercent(0.05)).toBe('5.0%')
    expect(formatPercent(0.1)).toBe('10.0%')
    expect(formatPercent(null)).toBe('0.0%')
    expect(formatMillis(12)).toBe('12.0')
    expect(formatMillis(12.34)).toBe('12.3')
    expect(formatMillis(undefined)).toBe('0.0')
  })

  it('formats uptime by largest units', () => {
    const t = (key, params) => key + ':' + params.n
    expect(formatUptime(90061, t)).toBe('monitor.unit.day:1 monitor.unit.hour:1 monitor.unit.minute:1')
    expect(formatUptime(3661, t)).toBe('monitor.unit.hour:1 monitor.unit.minute:1')
    expect(formatUptime(59, t)).toBe('monitor.unit.second:59')
    expect(formatUptime(0, t)).toBe('monitor.unit.second:0')
  })

  it('formats timestamps and tolerates invalid input', () => {
    expect(formatDateTime(null)).toBe('')
    expect(formatDateTime(undefined)).toBe('')
    expect(formatDateTime(1767221234567)).toMatch(/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/)
  })
})
