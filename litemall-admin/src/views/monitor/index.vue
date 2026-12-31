<template>
  <div class="app2-container monitor-container">
    <!-- 顶部工具条 -->
    <div class="monitor-toolbar">
      <div class="toolbar-left">
        <h2 class="page-title">{{ $t('monitor.title') }}</h2>
        <span class="refresh-time">{{ lastRefreshText }}</span>
        <span v-if="hasData && alerts.length === 0" class="no-alert-badge">
          <i class="el-icon-circle-check" />
          <span>{{ $t('monitor.alerts.none') }}</span>
        </span>
      </div>
      <div class="toolbar-right">
        <span class="auto-refresh-label">{{ $t('monitor.toolbar.auto_refresh') }}</span>
        <el-switch v-model="autoRefresh" @change="handleAutoRefreshChange" />
        <el-button :loading="loading" icon="el-icon-refresh" @click="handleManualRefresh">{{ $t('monitor.toolbar.refresh') }}</el-button>
      </div>
    </div>

    <el-alert v-if="loadError" :title="loadError" type="error" :closable="false" show-icon class="monitor-alert" />

    <!-- 告警 -->
    <div v-if="hasData && alerts.length > 0" class="alert-panel">
      <div class="section-head">
        <span class="section-title">{{ $t('monitor.section.alerts') }}</span>
        <span class="section-desc">{{ $t('monitor.section.alerts_desc', { count: alerts.length }) }}</span>
      </div>
      <div class="alert-list">
        <div
          v-for="(alert, index) in alerts"
          :key="(alert.rule || 'alert') + '-' + index"
          class="alert-item"
          :class="alert.severity === 'critical' ? 'alert-critical' : 'alert-warning'"
        >
          <i class="alert-icon" :class="alert.severity === 'critical' ? 'el-icon-error' : 'el-icon-warning'" />
          <span class="alert-level">{{ alertLevelText(alert.severity) }}</span>
          <span class="alert-message">{{ alert.message || alert.rule }}</span>
          <span v-if="alertSinceText(alert.since)" class="alert-since">{{ alertSinceText(alert.since) }}</span>
        </div>
      </div>
    </div>

    <!-- 运行状态 -->
    <div class="monitor-section">
      <div class="section-head">
        <span class="section-title">{{ $t('monitor.section.overview') }}</span>
        <span class="section-desc">{{ $t('monitor.section.overview_desc') }}</span>
      </div>
      <el-row :gutter="16" type="flex" class="card-row">
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="metric-card">
            <div class="metric-label">{{ $t('monitor.overview.uptime') }}</div>
            <div class="metric-value">{{ hasData ? uptimeText : '-' }}</div>
            <div class="metric-sub">{{ serverTimeText }}</div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="metric-card">
            <div class="metric-label">{{ $t('monitor.overview.heap') }}</div>
            <div class="metric-value">{{ hasData ? heapPercentText : '-' }}</div>
            <el-progress v-if="hasData && metrics.heapMaxBytes > 0" :percentage="heapPercent" :status="heapStatus" :stroke-width="6" :show-text="false" class="metric-progress" />
            <div class="metric-sub">{{ hasData ? heapDetailText : '-' }}</div>
            <div class="metric-sub">{{ hasData ? gcText : '-' }}</div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="metric-card">
            <div class="metric-label">{{ $t('monitor.overview.threads') }}</div>
            <div class="metric-value">{{ hasData ? metrics.threadsLive : '-' }}</div>
            <div class="metric-sub">{{ hasData ? threadsDetailText : '-' }}</div>
            <div class="metric-sub">{{ hasData ? tomcatThreadsText : '-' }}</div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="metric-card">
            <div class="metric-label">{{ $t('monitor.overview.http') }}</div>
            <div class="metric-value">{{ hasData ? metrics.http.total : '-' }}</div>
            <div class="metric-sub">
              <span>{{ $t('monitor.overview.http_4xx', { count: metrics.http.errors4xx }) }}</span>
              <span class="sub-sep">·</span>
              <span :class="{ 'text-danger': hasData && metrics.http.errors5xx > 0 }">{{ $t('monitor.overview.http_5xx', { count: metrics.http.errors5xx }) }}</span>
            </div>
            <div class="metric-sub">{{ $t('monitor.overview.http_latency', { p95: httpP95Text, p99: httpP99Text }) }}</div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="metric-card">
            <div class="metric-label">{{ $t('monitor.db_pool.title') }}</div>
            <div class="metric-value">{{ hasData ? dbPoolUsageText : '-' }}</div>
            <el-progress v-if="hasData && metrics.dbPool.maxActive > 0" :percentage="dbPoolPercent" :status="dbPoolStatus" :stroke-width="6" :show-text="false" class="metric-progress" />
            <div class="metric-sub">{{ hasData ? dbPoolDetailText : '-' }}</div>
            <div class="metric-sub">
              <span>{{ hasData ? dbPoolIdleText : '-' }}</span>
              <template v-if="hasData">
                <span class="sub-sep">·</span>
                <span :class="{ 'text-danger': metrics.dbPool.waitThreadCount > 0 }">{{ dbPoolWaitText }}</span>
              </template>
            </div>
          </div>
        </el-col>
      </el-row>
      <div v-if="hasData" class="meta-bar">
        <span class="meta-item">{{ $t('monitor.overview.cpu_count', { count: metrics.cpuCount }) }}</span>
        <span class="meta-item">{{ $t('monitor.overview.process_cpu', { percent: processCpuText }) }}</span>
        <span class="meta-item">{{ $t('monitor.overview.system_cpu', { percent: systemCpuText }) }}</span>
        <span class="meta-item">{{ $t('monitor.overview.disk', { free: diskFreeText, total: diskTotalText }) }}</span>
      </div>
    </div>

    <!-- 业务指标 -->
    <div class="monitor-section">
      <div class="section-head">
        <span class="section-title">{{ $t('monitor.section.business') }}</span>
        <span class="section-desc">{{ $t('monitor.section.business_desc') }}</span>
      </div>
      <el-row :gutter="16" type="flex" class="card-row">
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="biz-card">
            <div class="biz-title">{{ $t('monitor.business.order_submit') }}</div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.success') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('orderSubmit', 'success') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.rejected') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('orderSubmit', 'rejected') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.error') }}</span>
              <span class="biz-value">
                <span :class="{ 'text-danger': bizDanger('orderSubmit', 'error') }">{{ bizValue('orderSubmit', 'error') }}</span>
              </span>
            </div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="biz-card">
            <div class="biz-title">{{ $t('monitor.business.pay_notify') }}</div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.success') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('payNotify', 'success') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.fail') }}</span>
              <span class="biz-value">
                <span :class="{ 'text-danger': bizDanger('payNotify', 'fail') }">{{ bizValue('payNotify', 'fail') }}</span>
              </span>
            </div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="biz-card">
            <div class="biz-title">{{ $t('monitor.business.refund') }}</div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.success') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('refund', 'success') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.fail') }}</span>
              <span class="biz-value">
                <span :class="{ 'text-danger': bizDanger('refund', 'fail') }">{{ bizValue('refund', 'fail') }}</span>
              </span>
            </div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="biz-card">
            <div class="biz-title">{{ $t('monitor.business.order_timeout_cancel') }}</div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.success') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('orderTimeoutCancel', 'success') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.skipped') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('orderTimeoutCancel', 'skipped') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.error') }}</span>
              <span class="biz-value">
                <span :class="{ 'text-danger': bizDanger('orderTimeoutCancel', 'error') }">{{ bizValue('orderTimeoutCancel', 'error') }}</span>
              </span>
            </div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="biz-card">
            <div class="biz-title">{{ $t('monitor.business.rate_limit') }}</div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.global') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('rateLimitRejected', 'global') }}</span>
              </span>
            </div>
            <div class="biz-row">
              <span class="biz-label">{{ $t('monitor.business.sensitive') }}</span>
              <span class="biz-value">
                <span>{{ bizValue('rateLimitRejected', 'sensitive') }}</span>
              </span>
            </div>
          </div>
        </el-col>
        <el-col :xs="24" :sm="12" :lg="8" class="card-col">
          <div class="biz-card">
            <div class="biz-title">{{ $t('monitor.business.scheduled_job') }}</div>
            <div v-if="scheduledJobs.length > 0" class="job-table-wrap">
              <table class="job-table">
                <thead>
                  <tr>
                    <th class="job-name">{{ $t('monitor.job_table.task') }}</th>
                    <th class="job-count">{{ $t('monitor.job_table.success') }}</th>
                    <th class="job-count">{{ $t('monitor.job_table.fail') }}</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(job, index) in scheduledJobs" :key="job.task || index">
                    <td class="job-name">{{ taskLabel(job.task) }}</td>
                    <td class="job-count num">
                      <span class="job-total">{{ job.success }}</span>
                    </td>
                    <td class="job-count num">
                      <span class="job-total" :class="{ 'text-danger': job.fail > 0 }">{{ job.fail }}</span>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-else class="empty-hint">{{ $t('monitor.empty') }}</div>
          </div>
        </el-col>
      </el-row>
    </div>

    <!-- 接口请求 -->
    <div class="monitor-section">
      <div class="section-head">
        <span class="section-title">{{ $t('monitor.section.http') }}</span>
        <span class="section-desc">{{ httpDesc }}</span>
      </div>
      <div class="table-card">
        <el-table :data="httpRows" size="small" :empty-text="$t('monitor.empty')">
          <el-table-column :label="$t('monitor.http_table.uri')" prop="uri" min-width="240" show-overflow-tooltip />
          <el-table-column :label="$t('monitor.http_table.method')" prop="method" width="110" align="center" />
          <el-table-column :label="$t('monitor.http_table.count')" prop="count" width="140" align="right">
            <template slot-scope="scope">
              <span class="num">{{ scope.row.count }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.http_table.errors_5xx')" prop="errors5xx" width="120" align="right">
            <template slot-scope="scope">
              <span class="num" :class="{ 'text-danger': scope.row.errors5xx > 0 }">{{ scope.row.errors5xx }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.http_table.avg_millis')" prop="avgMillis" width="150" align="right">
            <template slot-scope="scope">
              <span class="num">{{ formatMillis(scope.row.avgMillis) }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.http_table.p95_millis')" prop="p95Millis" width="120" align="right">
            <template slot-scope="scope">
              <span class="num">{{ formatLatency(scope.row.p95Millis) }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.http_table.p99_millis')" prop="p99Millis" width="120" align="right">
            <template slot-scope="scope">
              <span class="num">{{ formatLatency(scope.row.p99Millis) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <!-- 线程池 -->
    <div class="monitor-section">
      <div class="section-head">
        <span class="section-title">{{ $t('monitor.section.executors') }}</span>
        <span class="section-desc">{{ $t('monitor.section.executors_desc') }}</span>
      </div>
      <div class="table-card">
        <el-table :data="metrics.executors" size="small" :empty-text="$t('monitor.empty')">
          <el-table-column :label="$t('monitor.executor_table.name')" prop="name" min-width="200" show-overflow-tooltip />
          <el-table-column :label="$t('monitor.executor_table.active')" prop="active" width="140" align="right">
            <template slot-scope="scope">
              <span class="num">{{ scope.row.active }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.executor_table.queued')" prop="queued" width="140" align="right">
            <template slot-scope="scope">
              <span class="num">{{ scope.row.queued }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.executor_table.pool_size')" prop="poolSize" width="150" align="right">
            <template slot-scope="scope">
              <span class="num">{{ scope.row.poolSize }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('monitor.executor_table.max_pool_size')" prop="maxPoolSize" width="160" align="right">
            <template slot-scope="scope">
              <span class="num">{{ scope.row.maxPoolSize }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<script>
import { metrics as fetchMetrics } from '@/api/monitor'
import {
  emptyMetrics,
  normalizeMetrics,
  formatBytes,
  formatDateTime,
  formatLatency as latencyText,
  formatMillis as millisText,
  formatPercent,
  formatUptime
} from '@/utils/monitorFormat'

const REFRESH_INTERVAL = 10000
const MAX_HTTP_ROWS = 20

function extractErrorMessage(error) {
  if (!error) return ''
  const payload = (error.response && error.response.data) || error.data
  if (payload && typeof payload === 'object' && typeof payload.errmsg === 'string' && payload.errmsg) {
    return payload.errmsg
  }
  if (typeof error.message === 'string' && error.message) return error.message
  return ''
}

export default {
  name: 'SysMonitor',
  data() {
    return {
      loading: false,
      autoRefresh: true,
      hasData: false,
      lastRefreshTime: '',
      loadError: '',
      metrics: emptyMetrics(),
      timer: null
    }
  },
  computed: {
    lastRefreshText() {
      if (!this.lastRefreshTime) return this.$t('monitor.toolbar.never_refreshed')
      return this.$t('monitor.toolbar.last_refresh', { time: this.lastRefreshTime })
    },
    uptimeText() {
      // 必须包一层箭头函数：直接把 this.$t 当回调传进去会丢失 this，vue-i18n 内部读 this.$i18n 报错
      return formatUptime(this.metrics.uptimeSeconds, (key, values) => this.$t(key, values))
    },
    serverTimeText() {
      if (!this.hasData) return '-'
      const time = formatDateTime(this.metrics.serverTime)
      if (!time) return this.$t('monitor.overview.server_time_unknown')
      return this.$t('monitor.overview.server_time', { time: time })
    },
    heapPercent() {
      const max = this.metrics.heapMaxBytes
      if (!max || max <= 0) return 0
      return Math.min(100, Math.max(0, Math.round(this.metrics.heapUsedBytes / max * 100)))
    },
    heapPercentText() {
      const max = this.metrics.heapMaxBytes
      if (!max || max <= 0) return '0.0%'
      return (Math.max(0, this.metrics.heapUsedBytes / max) * 100).toFixed(1) + '%'
    },
    heapStatus() {
      const max = this.metrics.heapMaxBytes
      if (!max || max <= 0) return 'success'
      const ratio = this.metrics.heapUsedBytes / max
      if (ratio > 0.9) return 'exception'
      if (ratio > 0.8) return 'warning'
      return 'success'
    },
    heapDetailText() {
      return this.$t('monitor.overview.heap_detail', {
        used: formatBytes(this.metrics.heapUsedBytes),
        max: formatBytes(this.metrics.heapMaxBytes)
      })
    },
    gcText() {
      return this.$t('monitor.overview.gc', {
        count: this.metrics.gcCount,
        pause: millisText(this.metrics.gcPauseMillis)
      })
    },
    threadsDetailText() {
      return this.$t('monitor.overview.threads_detail', {
        peak: this.metrics.threadsPeak,
        daemon: this.metrics.threadsDaemon
      })
    },
    tomcatThreadsText() {
      const tomcat = this.metrics.tomcat
      return this.$t('monitor.overview.tomcat_threads', {
        busy: tomcat.busyThreads,
        current: tomcat.currentThreads,
        max: tomcat.maxThreads > 0 ? tomcat.maxThreads : '-'
      })
    },
    alerts() {
      return this.metrics.alerts || []
    },
    httpP95Text() {
      return this.hasData ? latencyText(this.metrics.http.p95Millis) : '-'
    },
    httpP99Text() {
      return this.hasData ? latencyText(this.metrics.http.p99Millis) : '-'
    },
    dbPoolPercent() {
      const max = this.metrics.dbPool.maxActive
      if (!max || max <= 0) return 0
      return Math.min(100, Math.max(0, Math.round(this.metrics.dbPool.active / max * 100)))
    },
    dbPoolStatus() {
      const max = this.metrics.dbPool.maxActive
      if (!max || max <= 0) return 'success'
      const ratio = this.metrics.dbPool.active / max
      if (ratio > 0.95) return 'exception'
      if (ratio > 0.8) return 'warning'
      return 'success'
    },
    dbPoolUsageText() {
      const max = this.metrics.dbPool.maxActive
      if (!max || max <= 0) return '-'
      return (Math.max(0, this.metrics.dbPool.active / max) * 100).toFixed(1) + '%'
    },
    dbPoolDetailText() {
      const pool = this.metrics.dbPool
      return this.$t('monitor.db_pool.detail', {
        active: pool.active,
        max: pool.maxActive > 0 ? pool.maxActive : '-'
      })
    },
    dbPoolIdleText() {
      return this.$t('monitor.db_pool.idle_detail', {
        idle: this.metrics.dbPool.idle,
        minIdle: this.metrics.dbPool.minIdle
      })
    },
    dbPoolWaitText() {
      return this.$t('monitor.db_pool.waiting', { count: this.metrics.dbPool.waitThreadCount })
    },
    processCpuText() {
      return formatPercent(this.metrics.processCpuUsage)
    },
    systemCpuText() {
      return formatPercent(this.metrics.systemCpuUsage)
    },
    diskFreeText() {
      return formatBytes(this.metrics.diskFreeBytes)
    },
    diskTotalText() {
      return formatBytes(this.metrics.diskTotalBytes)
    },
    scheduledJobs() {
      return this.metrics.business.scheduledJob || []
    },
    httpRows() {
      return this.metrics.http.byUri.slice(0, MAX_HTTP_ROWS)
    },
    httpDesc() {
      const total = this.metrics.http.byUri.length
      if (total > MAX_HTTP_ROWS) {
        return this.$t('monitor.section.http_truncated', { shown: MAX_HTTP_ROWS, total: total })
      }
      return this.$t('monitor.section.http_desc', { count: total })
    }
  },
  created() {
    this.fetchData()
    this.startTimer()
    document.addEventListener('visibilitychange', this.handleVisibilityChange)
  },
  beforeDestroy() {
    this.stopTimer()
    document.removeEventListener('visibilitychange', this.handleVisibilityChange)
  },
  methods: {
    fetchData() {
      if (this.loading) return
      this.loading = true
      fetchMetrics().then(response => {
        if (this._isDestroyed) return
        const payload = response && response.data ? response.data.data : null
        this.metrics = normalizeMetrics(payload)
        this.hasData = true
        this.loadError = ''
        this.lastRefreshTime = formatDateTime(Date.now())
      }).catch(error => {
        if (this._isDestroyed) return
        const detail = extractErrorMessage(error) || this.$t('monitor.message.unknown_error')
        const key = this.hasData ? 'monitor.message.refresh_failed' : 'monitor.message.load_failed'
        this.loadError = this.$t(key, { detail: detail })
      }).finally(() => {
        if (!this._isDestroyed) {
          this.loading = false
        }
      })
    },
    handleManualRefresh() {
      this.fetchData()
    },
    handleAutoRefreshChange(enabled) {
      if (enabled) {
        this.startTimer()
        this.fetchData()
      } else {
        this.stopTimer()
      }
    },
    handleVisibilityChange() {
      if (!document.hidden && this.autoRefresh) {
        this.fetchData()
      }
    },
    startTimer() {
      this.stopTimer()
      this.timer = setInterval(() => {
        if (document.hidden) return
        this.fetchData()
      }, REFRESH_INTERVAL)
    },
    stopTimer() {
      if (this.timer) {
        clearInterval(this.timer)
        this.timer = null
      }
    },
    bizValue(group, key) {
      if (!this.hasData) return '-'
      const bucket = this.metrics.business[group] || {}
      return bucket[key] || 0
    },
    bizDanger(group, key) {
      if (!this.hasData) return false
      const bucket = this.metrics.business[group] || {}
      return (bucket[key] || 0) > 0
    },
    taskLabel(task) {
      if (!task) return '-'
      const key = 'monitor.job.' + task
      return this.$te(key) ? this.$t(key) : task
    },
    formatMillis(value) {
      return millisText(value)
    },
    formatLatency(value) {
      return latencyText(value)
    },
    alertLevelText(severity) {
      return severity === 'critical'
        ? this.$t('monitor.alerts.level_critical')
        : this.$t('monitor.alerts.level_warning')
    },
    alertSinceText(since) {
      const time = formatDateTime(since)
      if (!time) return ''
      return this.$t('monitor.alerts.since', { time: time.slice(11) })
    }
  }
}
</script>

<style lang="scss" scoped>
$text-primary: #303133;
$text-regular: #606266;
$text-muted: #909399;
$border-color: #ebeef5;
$surface: #ffffff;
$danger-text: #d93f3f;
$danger-bg: #fef0f0;
$danger-border: #fbc4c4;
$danger-strong: #b02a2a;
$warning-bg: #fdf6ec;
$warning-border: #f5dab1;
$warning-strong: #8a5a12;
$success-text: #4c9a5e;

.monitor-container {
  padding-bottom: 8px;
}

.monitor-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  flex-shrink: 0;
  margin-bottom: 16px;
  padding: 12px 16px;
  background: $surface;
  border: 1px solid $border-color;
  border-radius: 4px;
  .toolbar-left {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    margin-right: 16px;
  }
  .page-title {
    margin: 0 12px 0 0;
    font-size: 18px;
    font-weight: 600;
    line-height: 24px;
    color: $text-primary;
  }
  .refresh-time {
    font-size: 12px;
    color: $text-muted;
  }
  .toolbar-right {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
  }
  .auto-refresh-label {
    margin-right: 8px;
    font-size: 13px;
    color: $text-regular;
  }
  .el-switch {
    margin-right: 16px;
  }
}

.monitor-alert {
  flex-shrink: 0;
  margin-bottom: 16px;
}

.no-alert-badge {
  display: inline-flex;
  align-items: center;
  margin-left: 12px;
  font-size: 12px;
  line-height: 18px;
  color: $success-text;
  i {
    margin-right: 4px;
    font-size: 13px;
  }
}

.alert-panel {
  margin-bottom: 16px;
  padding: 12px 16px;
  background: $surface;
  border: 1px solid $border-color;
  border-radius: 4px;
  .section-head {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    margin-bottom: 8px;
  }
  .section-title {
    margin-right: 8px;
    font-size: 14px;
    font-weight: 600;
    color: $text-primary;
  }
  .section-desc {
    font-size: 12px;
    color: $text-muted;
  }
  .alert-list {
    display: flex;
    flex-wrap: wrap;
  }
  .alert-item {
    display: inline-flex;
    flex-wrap: wrap;
    align-items: center;
    max-width: 100%;
    margin: 0 8px 8px 0;
    padding: 6px 12px;
    border: 1px solid transparent;
    border-radius: 4px;
    font-size: 13px;
    line-height: 20px;
    word-break: break-word;
    &.alert-critical {
      background: $danger-bg;
      border-color: $danger-border;
      color: $danger-strong;
    }
    &.alert-warning {
      background: $warning-bg;
      border-color: $warning-border;
      color: $warning-strong;
    }
  }
  .alert-icon {
    margin-right: 6px;
    font-size: 15px;
  }
  .alert-level {
    margin-right: 8px;
    font-weight: 600;
  }
  .alert-message {
    margin-right: 8px;
  }
  .alert-since {
    font-size: 12px;
    opacity: 0.85;
    font-variant-numeric: tabular-nums;
  }
}

.monitor-section {
  margin-bottom: 8px;
  .section-head {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    margin-bottom: 8px;
  }
  .section-title {
    margin-right: 8px;
    font-size: 14px;
    font-weight: 600;
    color: $text-primary;
  }
  .section-desc {
    font-size: 12px;
    color: $text-muted;
  }
}

.card-row {
  display: flex;
  flex-wrap: wrap;
  .card-col {
    display: flex;
    margin-bottom: 16px;
  }
}

.metric-card {
  display: flex;
  flex-direction: column;
  width: 100%;
  padding: 16px;
  background: $surface;
  border: 1px solid $border-color;
  border-radius: 4px;
  .metric-label {
    font-size: 13px;
    color: $text-muted;
  }
  .metric-value {
    margin-top: 8px;
    font-size: 24px;
    font-weight: 600;
    line-height: 1.25;
    color: $text-primary;
    font-variant-numeric: tabular-nums;
    word-break: break-word;
  }
  .metric-progress {
    margin-top: 8px;
  }
  .metric-sub {
    margin-top: 8px;
    font-size: 12px;
    line-height: 18px;
    color: $text-regular;
  }
}

.meta-bar {
  display: flex;
  flex-wrap: wrap;
  margin-bottom: 16px;
  padding: 8px 16px;
  background: $surface;
  border: 1px solid $border-color;
  border-radius: 4px;
  font-size: 12px;
  color: $text-regular;
  .meta-item {
    margin-right: 24px;
    line-height: 20px;
    font-variant-numeric: tabular-nums;
  }
}

.biz-card {
  display: flex;
  flex-direction: column;
  width: 100%;
  padding: 16px;
  background: $surface;
  border: 1px solid $border-color;
  border-radius: 4px;
  .biz-title {
    margin-bottom: 8px;
    font-size: 13px;
    font-weight: 600;
    color: $text-primary;
  }
  .biz-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 3px 0;
    font-size: 13px;
    line-height: 20px;
  }
  .biz-label {
    color: $text-regular;
  }
  .biz-value {
    display: inline-flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: flex-end;
    max-width: 72%;
    font-weight: 600;
    color: $text-primary;
    font-variant-numeric: tabular-nums;
    text-align: right;
  }
}

.job-table-wrap {
  width: 100%;
  overflow-x: auto;
}

.job-table {
  width: 100%;
  min-width: 248px;
  border-collapse: collapse;
  font-size: 12px;
  th,
  td {
    padding: 3px 0;
    text-align: left;
    line-height: 20px;
  }
  th {
    font-weight: 400;
    color: $text-muted;
  }
  td {
    color: $text-regular;
    border-top: 1px solid $border-color;
  }
  .job-name {
    padding-right: 8px;
  }
  th.job-name {
    color: $text-muted;
  }
  td.job-name {
    color: $text-primary;
  }
  .job-count {
    width: 96px;
    padding-left: 8px;
    text-align: right;
    white-space: nowrap;
  }
  .job-total {
    font-variant-numeric: tabular-nums;
  }
}

.empty-hint {
  padding: 24px 0;
  text-align: center;
  font-size: 12px;
  color: $text-muted;
}

.table-card {
  margin-bottom: 16px;
  padding: 12px;
  background: $surface;
  border: 1px solid $border-color;
  border-radius: 4px;
}

.num {
  font-variant-numeric: tabular-nums;
}

.text-danger {
  color: $danger-text;
}

.sub-sep {
  margin: 0 4px;
  color: $text-muted;
}
</style>
