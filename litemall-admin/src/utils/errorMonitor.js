/**
 * 前端错误监控：
 * 捕获 Vue 渲染/生命周期异常、全局脚本错误与未处理的 Promise 拒绝，
 * 始终输出控制台；配置 VUE_APP_ERROR_REPORT_URL 后同时以 beacon/fetch 上报。
 * 上报失败静默处理，不影响业务。
 */
let installed = false

export function installErrorMonitor(Vue, options = {}) {
  if (installed) {
    return
  }
  installed = true
  const reportUrl = options.reportUrl || process.env.VUE_APP_ERROR_REPORT_URL

  const report = payload => {
    try {
      if (typeof console !== 'undefined') {
        console.error('[error-monitor]', payload)
      }
      if (!reportUrl || typeof window === 'undefined') {
        return
      }
      const body = JSON.stringify({
        type: payload.type,
        message: payload.message,
        stack: payload.stack,
        info: payload.info,
        source: payload.source,
        lineno: payload.lineno,
        colno: payload.colno,
        page: window.location.href,
        ua: (typeof navigator !== 'undefined' && navigator.userAgent) || '',
        ts: Date.now()
      })
      if (typeof navigator !== 'undefined' && navigator.sendBeacon) {
        navigator.sendBeacon(reportUrl, new Blob([body], { type: 'application/json' }))
      } else if (typeof fetch !== 'undefined') {
        fetch(reportUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body,
          keepalive: true
        }).catch(() => {})
      }
    } catch (e) {
      // 监控自身异常不能影响业务
    }
  }

  if (Vue && Vue.config) {
    const previous = Vue.config.errorHandler
    Vue.config.errorHandler = function(err, vm, info) {
      report({
        type: 'vue',
        message: err && err.message ? err.message : String(err),
        stack: err && err.stack,
        info: info
      })
      if (typeof previous === 'function') {
        previous(err, vm, info)
      }
    }
  }

  if (typeof window !== 'undefined' && window.addEventListener) {
    window.addEventListener('error', event => {
      report({
        type: 'window',
        message: event.message,
        source: event.filename,
        lineno: event.lineno,
        colno: event.colno,
        stack: event.error && event.error.stack
      })
    })
    window.addEventListener('unhandledrejection', event => {
      const reason = event ? event.reason : null
      report({
        type: 'promise',
        message: (reason && reason.message) ? reason.message : String(reason),
        stack: reason && reason.stack
      })
    })
  }
}

export function resetErrorMonitorState() {
  installed = false
}
