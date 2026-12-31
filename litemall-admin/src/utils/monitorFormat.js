const BYTE_UNITS = ['B', 'KB', 'MB', 'GB', 'TB']

function toNumber(value) {
  const num = Number(value)
  return isFinite(num) ? num : 0
}

function toCount(value) {
  const num = toNumber(value)
  return num > 0 ? num : 0
}

function pickCounters(source, keys) {
  const bucket = source && typeof source === 'object' ? source : {}
  const result = {}
  keys.forEach(key => {
    result[key] = toCount(bucket[key])
  })
  return result
}

function isObject(item) {
  return !!item && typeof item === 'object'
}

function normalizeJob(job) {
  return {
    task: typeof job.task === 'string' ? job.task : '',
    success: toCount(job.success),
    fail: toCount(job.fail)
  }
}

function normalizeUri(item) {
  return {
    uri: typeof item.uri === 'string' ? item.uri : '',
    method: typeof item.method === 'string' ? item.method : '',
    count: toCount(item.count),
    errors5xx: toCount(item.errors5xx),
    avgMillis: toNumber(item.avgMillis),
    p95Millis: toCount(item.p95Millis),
    p99Millis: toCount(item.p99Millis)
  }
}

function normalizeAlert(item) {
  const severity = typeof item.severity === 'string' ? item.severity.toLowerCase() : ''
  return {
    rule: typeof item.rule === 'string' ? item.rule : '',
    severity: severity === 'critical' ? 'critical' : 'warning',
    message: typeof item.message === 'string' ? item.message : '',
    value: toNumber(item.value),
    threshold: toNumber(item.threshold),
    since: toCount(item.since)
  }
}

function normalizeDbPool(source) {
  return pickCounters(source, ['active', 'idle', 'maxActive', 'minIdle', 'waitThreadCount'])
}

function normalizeTomcat(source) {
  return pickCounters(source, ['busyThreads', 'currentThreads', 'maxThreads'])
}

function normalizeExecutor(item) {
  return {
    name: typeof item.name === 'string' ? item.name : '',
    active: toCount(item.active),
    queued: toCount(item.queued),
    poolSize: toCount(item.poolSize),
    maxPoolSize: toCount(item.maxPoolSize)
  }
}

function normalizeList(list, mapper) {
  if (!Array.isArray(list)) return []
  return list.filter(isObject).map(mapper)
}

function normalizeBusiness(source) {
  const business = isObject(source) ? source : {}
  return {
    orderSubmit: pickCounters(business.orderSubmit, ['success', 'rejected', 'error']),
    payNotify: pickCounters(business.payNotify, ['success', 'fail']),
    refund: pickCounters(business.refund, ['success', 'fail']),
    orderTimeoutCancel: pickCounters(business.orderTimeoutCancel, ['success', 'skipped', 'error']),
    rateLimitRejected: pickCounters(business.rateLimitRejected, ['global', 'sensitive']),
    scheduledJob: normalizeList(business.scheduledJob, normalizeJob).filter(job => job.task)
  }
}

export function emptyMetrics() {
  return {
    serverTime: null,
    uptimeSeconds: 0,
    heapUsedBytes: 0,
    heapMaxBytes: 0,
    threadsLive: 0,
    threadsPeak: 0,
    threadsDaemon: 0,
    cpuCount: 0,
    processCpuUsage: 0,
    systemCpuUsage: 0,
    gcPauseMillis: 0,
    gcCount: 0,
    diskFreeBytes: 0,
    diskTotalBytes: 0,
    alerts: [],
    business: normalizeBusiness(),
    dbPool: { active: 0, idle: 0, maxActive: 0, minIdle: 0, waitThreadCount: 0 },
    tomcat: { busyThreads: 0, currentThreads: 0, maxThreads: 0 },
    http: { total: 0, errors5xx: 0, errors4xx: 0, p95Millis: 0, p99Millis: 0, byUri: [] },
    executors: []
  }
}

export function normalizeMetrics(raw) {
  const data = isObject(raw) ? raw : {}
  const http = isObject(data.http) ? data.http : {}
  const serverTime = toNumber(data.serverTime)
  return {
    serverTime: serverTime > 0 ? serverTime : null,
    uptimeSeconds: toCount(data.uptimeSeconds),
    heapUsedBytes: toCount(data.heapUsedBytes),
    heapMaxBytes: toCount(data.heapMaxBytes),
    threadsLive: toCount(data.threadsLive),
    threadsPeak: toCount(data.threadsPeak),
    threadsDaemon: toCount(data.threadsDaemon),
    cpuCount: toCount(data.cpuCount),
    processCpuUsage: toCount(data.processCpuUsage),
    systemCpuUsage: toCount(data.systemCpuUsage),
    gcPauseMillis: toCount(data.gcPauseMillis),
    gcCount: toCount(data.gcCount),
    diskFreeBytes: toCount(data.diskFreeBytes),
    diskTotalBytes: toCount(data.diskTotalBytes),
    alerts: normalizeList(data.alerts, normalizeAlert).filter(item => item.message || item.rule),
    business: normalizeBusiness(data.business),
    dbPool: normalizeDbPool(data.dbPool),
    tomcat: normalizeTomcat(data.tomcat),
    http: {
      total: toCount(http.total),
      errors5xx: toCount(http.errors5xx),
      errors4xx: toCount(http.errors4xx),
      p95Millis: toCount(http.p95Millis),
      p99Millis: toCount(http.p99Millis),
      byUri: normalizeList(http.byUri, normalizeUri).filter(item => item.uri)
    },
    executors: normalizeList(data.executors, normalizeExecutor).filter(item => item.name)
  }
}

export function formatBytes(bytes) {
  const value = toCount(bytes)
  if (value <= 0) return '0 B'
  let size = value
  let unitIndex = 0
  while (size >= 1024 && unitIndex < BYTE_UNITS.length - 1) {
    size = size / 1024
    unitIndex += 1
  }
  const digits = unitIndex === 0 || size >= 100 ? 0 : 1
  return size.toFixed(digits) + ' ' + BYTE_UNITS[unitIndex]
}

export function formatPercent(ratio) {
  return (toCount(ratio) * 100).toFixed(1) + '%'
}

export function formatMillis(millis) {
  return toCount(millis).toFixed(1)
}

export function formatLatency(millis) {
  const value = toNumber(millis)
  if (value <= 0) return '-'
  return value.toFixed(1) + ' ms'
}

export function formatUptime(seconds, t) {
  const total = Math.floor(toCount(seconds))
  const days = Math.floor(total / 86400)
  const hours = Math.floor((total % 86400) / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  const secs = total % 60
  const parts = []
  if (days > 0) parts.push(t('monitor.unit.day', { n: days }))
  if (days > 0 || hours > 0) parts.push(t('monitor.unit.hour', { n: hours }))
  if (days > 0 || hours > 0 || minutes > 0) parts.push(t('monitor.unit.minute', { n: minutes }))
  if (days === 0 && hours === 0) parts.push(t('monitor.unit.second', { n: secs }))
  return parts.join(' ')
}

export function formatDateTime(timestamp) {
  const value = Number(timestamp)
  if (!isFinite(value) || value <= 0) return ''
  const date = new Date(value)
  const pad = n => (n < 10 ? '0' + n : '' + n)
  return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate()) +
    ' ' + pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds())
}
