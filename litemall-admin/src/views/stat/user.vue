<template>
  <div class="app2-container">
    <div class="filter-container">
      <el-date-picker v-model="timeArray" type="datetimerange" value-format="yyyy-MM-dd HH:mm:ss" class="filter-item" :range-separator="$t('stat.text.date_range_separator')" :start-placeholder="$t('stat.text.start_time')" :end-placeholder="$t('stat.text.end_time')" />
      <el-button v-permission="['GET /admin/stat/user']" class="filter-item" type="primary" icon="el-icon-search" @click="loadData">{{ $t('app.button.search') }}</el-button>
      <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
    </div>
    <ve-histogram :extend="chartExtend" :data="chartData" :settings="chartSettings" />
  </div>
</template>

<script>
import { statUser } from '@/api/stat'
import VeHistogram from 'v-charts/lib/histogram'
import { exportRowsToExcel } from '@/utils/exportExcel'

function formatDateTime(date) {
  const pad = n => (n < 10 ? '0' + n : '' + n)
  return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate()) +
    ' ' + pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds())
}

export default {
  components: { VeHistogram },
  data() {
    const end = new Date()
    const start = new Date()
    start.setDate(start.getDate() - 29)
    start.setHours(0, 0, 0, 0)
    return {
      timeArray: [formatDateTime(start), formatDateTime(end)],
      chartData: { columns: [], rows: [] },
      chartSettings: {},
      chartExtend: {},
      downloadLoading: false
    }
  },
  computed: {
    seriesLabels() {
      return {
        users: this.$t('stat.user.users')
      }
    }
  },
  created() {
    this.loadData()
  },
  methods: {
    buildParams() {
      if (this.timeArray && this.timeArray.length === 2) {
        return { start: this.timeArray[0], end: this.timeArray[1] }
      }
      return {}
    },
    loadData() {
      statUser(this.buildParams()).then(response => {
        const data = response.data.data || {}
        this.chartData = { columns: data.columns || [], rows: data.rows || [] }
        this.chartSettings = { labelMap: this.seriesLabels }
        this.chartExtend = {
          xAxis: { boundaryGap: true },
          series: {
            label: { show: true, position: 'top' }
          }
        }
      }).catch(() => {
        this.chartData = { columns: [], rows: [] }
      })
    },
    handleDownload() {
      const rows = this.chartData.rows || []
      if (rows.length === 0) {
        this.$message.warning(this.$t('stat.message.export_empty'))
        return
      }
      this.downloadLoading = true
      const columns = this.chartData.columns || []
      const labels = this.seriesLabels
      const tHeader = columns.map(col => col === 'day' ? this.$t('stat.table.date') : (labels[col] || col))
      import('@/vendor/Export2Excel').then(excel => {
        exportRowsToExcel(excel, tHeader, rows, columns, '用户统计')
        this.downloadLoading = false
      }).catch(() => {
        this.downloadLoading = false
      })
    }
  }
}
</script>
