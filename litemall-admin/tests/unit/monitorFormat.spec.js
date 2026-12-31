/* eslint-env jest */
import {
  emptyMetrics,
  normalizeMetrics,
  formatBytes,
  formatPercent,
  formatMillis,
  formatLatency,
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
      { uri: '/wx/goods/list', method: 'GET', count: 50, errors5xx: 1, avgMillis: 12.3, p95Millis: 0, p99Millis: 0 }
    ])
    expect(result.executors).toEqual([
      { name: 'taskExecutor', active: 1, queued: 2, poolSize: 1, maxPoolSize: 8 }
    ])
  })

  it('fills defaults for alerts, dbPool, tomcat and latency fields when missing', () => {
    const payload = { alerts: null, dbPool: null, tomcat: null }
    payload.http = { total: 3 }
    const result = normalizeMetrics(payload)
    expect(result.alerts).toEqual([])
    expect(result.dbPool).toEqual({ active: 0, idle: 0, maxActive: 0, minIdle: 0, waitThreadCount: 0 })
    expect(result.tomcat).toEqual({ busyThreads: 0, currentThreads: 0, maxThreads: 0 })
    expect(result.http.p95Millis).toBe(0)
    expect(result.http.p99Millis).toBe(0)
  })

  it('normalizes alerts and falls back unknown severity to warning', () => {
    const result = normalizeMetrics({
      alerts: [
        { rule: 'pay_notify_fail', severity: 'critical', message: '支付回调失败 2 次', value: 2, threshold: 1, since: 1767221234567 },
        { rule: 'http_5xx', severity: 'WARNING', message: '5xx 上升', value: '3', threshold: null },
        { rule: 'custom_rule', severity: 'fatal', message: '未知级别' },
        { rule: 'no_message', severity: 'critical' },
        { message: '', rule: '' },
        null
      ]
    })
    expect(result.alerts).toEqual([
      { rule: 'pay_notify_fail', severity: 'critical', message: '支付回调失败 2 次', value: 2, threshold: 1, since: 1767221234567 },
      { rule: 'http_5xx', severity: 'warning', message: '5xx 上升', value: 3, threshold: 0, since: 0 },
      { rule: 'custom_rule', severity: 'warning', message: '未知级别', value: 0, threshold: 0, since: 0 },
      { rule: 'no_message', severity: 'critical', message: '', value: 0, threshold: 0, since: 0 }
    ])
  })

  it('normalizes dbPool, tomcat and per-uri latency counters', () => {
    const result = normalizeMetrics({
      dbPool: { active: 4, idle: 6, maxActive: 20, minIdle: 5, waitThreadCount: 1 },
      tomcat: { busyThreads: 2, currentThreads: 10, maxThreads: 200 },
      http: {
        total: 50,
        errors4xx: 2,
        errors5xx: 1,
        p95Millis: 88.5,
        p99Millis: 240,
        byUri: [
          { uri: '/wx/goods/list', method: 'GET', count: 50, errors5xx: 0, avgMillis: 12.3, p95Millis: 30.2, p99Millis: 95 },
          { uri: '/admin/order/list', method: 'GET', count: 5, p95Millis: null }
        ]
      }
    })
    expect(result.dbPool).toEqual({ active: 4, idle: 6, maxActive: 20, minIdle: 5, waitThreadCount: 1 })
    expect(result.tomcat).toEqual({ busyThreads: 2, currentThreads: 10, maxThreads: 200 })
    expect(result.http.p95Millis).toBe(88.5)
    expect(result.http.p99Millis).toBe(240)
    expect(result.http.byUri).toEqual([
      { uri: '/wx/goods/list', method: 'GET', count: 50, errors5xx: 0, avgMillis: 12.3, p95Millis: 30.2, p99Millis: 95 },
      { uri: '/admin/order/list', method: 'GET', count: 5, errors5xx: 0, avgMillis: 0, p95Millis: 0, p99Millis: 0 }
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

  it('formats latency and returns dash for zero or invalid values', () => {
    expect(formatLatency(0)).toBe('-')
    expect(formatLatency(null)).toBe('-')
    expect(formatLatency(undefined)).toBe('-')
    expect(formatLatency(-5)).toBe('-')
    expect(formatLatency('abc')).toBe('-')
    expect(formatLatency(12)).toBe('12.0 ms')
    expect(formatLatency(12.34)).toBe('12.3 ms')
    expect(formatLatency('88.5')).toBe('88.5 ms')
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


describe('removed delta payload', () => {
  it('ignores the delta field and does not expose it on normalized metrics', () => {
    const result = normalizeMetrics({
      business: { orderSubmit: { success: 5 }},
      delta: { shortSeconds: 60, shortAvailable: true, short: { business: {}, http: { total: 1 }}}
    })
    expect(result.delta).toBeUndefined()
    expect(emptyMetrics().delta).toBeUndefined()
    expect(Object.prototype.hasOwnProperty.call(emptyMetrics(), 'delta')).toBe(false)
  })
})
