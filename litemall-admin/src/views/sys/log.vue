<template>
  <div class="app-container">

    <!-- 查询和其他操作 -->
    <div class="filter-container">
      <el-input v-model="listQuery.name" clearable class="filter-item" style="width: 180px;" :placeholder="$t('sys_log.placeholder.filter_name')" />
      <el-input v-model="listQuery.ip" clearable class="filter-item" style="width: 160px;" :placeholder="$t('sys_log.placeholder.filter_ip')" />
      <el-select v-model="listQuery.type" clearable class="filter-item" style="width: 150px;" :placeholder="$t('sys_log.placeholder.filter_type')">
        <el-option v-for="item in typeOptions" :key="item.value" :label="item.label" :value="item.value" />
      </el-select>
      <el-select v-model="listQuery.status" clearable class="filter-item" style="width: 140px;" :placeholder="$t('sys_log.placeholder.filter_status')">
        <el-option :label="$t('sys_log.value.status_success')" :value="true" />
        <el-option :label="$t('sys_log.value.status_error')" :value="false" />
      </el-select>
      <el-date-picker v-model="listQuery.timeArray" type="datetimerange" value-format="yyyy-MM-dd HH:mm:ss" class="filter-item" range-separator="~" :start-placeholder="$t('sys_log.placeholder.filter_time_start')" :end-placeholder="$t('sys_log.placeholder.filter_time_end')" />
      <el-button v-permission="['GET /admin/log/list']" class="filter-item" type="primary" icon="el-icon-search" @click="handleFilter">{{ $t('app.button.search') }}</el-button>
      <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
    </div>

    <!-- 查询结果 -->
    <el-table v-loading="listLoading" height="100%" :data="list" :element-loading-text="$t('app.message.list_loading')" border fit highlight-current-row>
      <el-table-column align="center" :label="$t('sys_log.table.admin')" prop="admin" />
      <el-table-column align="center" :label="$t('sys_log.table.ip')" prop="ip" />
      <el-table-column align="center" :label="$t('sys_log.table.add_time')" prop="addTime" />
      <el-table-column align="center" :label="$t('sys_log.table.type')" prop="type">
        <template slot-scope="scope">
          <el-tag>{{ $t('sys_log.value.type_' + scope.row.type) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column align="center" :label="$t('sys_log.table.action')" prop="action" />
      <el-table-column align="center" :label="$t('sys_log.table.status')" prop="status">
        <template slot-scope="scope">
          <el-tag :type="scope.row.status ? 'success' : 'error' ">{{ $t(scope.row.status ? 'sys_log.value.status_success' : 'sys_log.value.status_error') }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column align="center" :label="$t('sys_log.table.result')" prop="result" />
      <el-table-column align="center" :label="$t('sys_log.table.comment')" prop="comment" />

    </el-table>

    <pagination v-show="total>0" :total="total" :page.sync="listQuery.page" :limit.sync="listQuery.limit" @pagination="getList" />

  </div>
</template>

<script>
import { listLog } from '@/api/log'
import Pagination from '@/components/Pagination'
import { fetchAllPages, exportRowsToExcel } from '@/utils/exportExcel'

export default {
  name: 'Log',
  components: { Pagination },
  data() {
    return {
      list: null,
      total: 0,
      listLoading: true,
      downloadLoading: false,
      listQuery: {
        page: 1,
        limit: 20,
        name: undefined,
        ip: undefined,
        type: undefined,
        status: undefined,
        timeArray: [],
        sort: 'add_time',
        order: 'desc'
      }
    }
  },
  computed: {
    typeOptions() {
      return [
        { value: 0, label: this.$t('sys_log.value.type_0') },
        { value: 1, label: this.$t('sys_log.value.type_1') },
        { value: 2, label: this.$t('sys_log.value.type_2') },
        { value: 3, label: this.$t('sys_log.value.type_3') }
      ]
    }
  },
  created() {
    this.getList()
  },
  methods: {
    applyTimeRange() {
      if (this.listQuery.timeArray && this.listQuery.timeArray.length === 2) {
        this.listQuery.start = this.listQuery.timeArray[0]
        this.listQuery.end = this.listQuery.timeArray[1]
      } else {
        this.listQuery.start = null
        this.listQuery.end = null
      }
    },
    buildListParams(base) {
      const params = Object.assign({}, base)
      delete params.timeArray
      delete params.page
      if (base.timeArray && base.timeArray.length === 2) {
        params.start = base.timeArray[0]
        params.end = base.timeArray[1]
      } else {
        params.start = null
        params.end = null
      }
      return params
    },
    getList() {
      this.listLoading = true
      this.applyTimeRange()
      listLog(this.listQuery)
        .then(response => {
          this.list = response.data.data.list
          this.total = response.data.data.total
          this.listLoading = false
        })
        .catch(() => {
          this.list = []
          this.total = 0
          this.listLoading = false
        })
    },
    handleFilter() {
      this.listQuery.page = 1
      this.getList()
    },
    handleDownload() {
      this.downloadLoading = true
      const filters = this.buildListParams(this.listQuery)
      fetchAllPages(({ page, limit }) => {
        return listLog(Object.assign({}, filters, { page, limit })).then(res => res.data.data)
      }).then(result => {
        if (result.rows.length === 0) {
          this.$message.warning(this.$t('app.message.export_empty'))
          return
        }
        return import('@/vendor/Export2Excel').then(excel => {
          const tHeader = ['操作管理员', 'IP地址', '操作时间', '操作类别', '操作动作', '操作状态', '操作结果', '备注信息']
          const filterVal = ['admin', 'ip', 'addTime', 'type', 'action', 'status', 'result', 'comment']
          const rows = result.rows.map(row => Object.assign({}, row, {
            type: this.$t('sys_log.value.type_' + row.type),
            status: row.status ? this.$t('sys_log.value.status_success') : this.$t('sys_log.value.status_error')
          }))
          exportRowsToExcel(excel, tHeader, rows, filterVal, '操作日志')
          if (result.truncated) {
            this.$message.warning(this.$t('app.message.export_truncated', { count: result.rows.length }))
          }
        })
      }).catch(response => {
        this.$notify.error({
          title: this.$t('app.message.fail'),
          message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
        })
      }).finally(() => {
        this.downloadLoading = false
      })
    }
  }
}
</script>
