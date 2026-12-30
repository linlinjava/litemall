<template>
  <div class="app-container">

    <!-- 查询和其他操作 -->
    <div class="filter-container">
      <el-input v-model="listQuery.ip" clearable class="filter-item" style="width: 200px;" :placeholder="$t('sys_blacklist.placeholder.filter_ip')" @keyup.enter.native="handleFilter" />
      <el-select v-model="listQuery.type" clearable class="filter-item" style="width: 160px;" :placeholder="$t('sys_blacklist.placeholder.filter_type')">
        <el-option :value="0" :label="$t('sys_blacklist.value.type_auto')" />
        <el-option :value="1" :label="$t('sys_blacklist.value.type_manual')" />
      </el-select>
      <el-select v-model="listQuery.status" clearable class="filter-item" style="width: 140px;" :placeholder="$t('sys_blacklist.placeholder.filter_status')">
        <el-option :value="0" :label="$t('sys_blacklist.value.status_banned')" />
        <el-option :value="1" :label="$t('sys_blacklist.value.status_released')" />
      </el-select>
      <el-button v-permission="['GET /admin/blacklist/list']" class="filter-item" type="primary" icon="el-icon-search" @click="handleFilter">{{ $t('app.button.search') }}</el-button>
      <el-button v-permission="['POST /admin/blacklist/create']" class="filter-item" type="primary" icon="el-icon-edit" @click="handleCreate">{{ $t('app.button.create') }}</el-button>
      <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
    </div>

    <!-- 查询结果 -->
    <el-table v-loading="listLoading" height="100%" :data="list" :element-loading-text="$t('app.message.list_loading')" border fit highlight-current-row>

      <el-table-column align="center" width="80px" :label="$t('sys_blacklist.table.id')" prop="id" sortable />

      <el-table-column align="center" min-width="130px" :label="$t('sys_blacklist.table.ip')" prop="ip" />

      <el-table-column align="center" width="140px" :label="$t('sys_blacklist.table.type')" prop="type">
        <template slot-scope="scope">
          <el-tag :type="scope.row.type === 0 ? 'danger' : 'warning'">{{ $t(scope.row.type === 0 ? 'sys_blacklist.value.type_auto' : 'sys_blacklist.value.type_manual') }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column align="center" width="100px" :label="$t('sys_blacklist.table.status')" prop="status">
        <template slot-scope="scope">
          <el-tag :type="scope.row.status === 0 ? 'danger' : 'success'">{{ $t(scope.row.status === 0 ? 'sys_blacklist.value.status_banned' : 'sys_blacklist.value.status_released') }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column align="center" min-width="160px" :label="$t('sys_blacklist.table.reason')" prop="reason" show-overflow-tooltip />

      <el-table-column align="center" width="160px" :label="$t('sys_blacklist.table.expire_time')" prop="expireTime">
        <template slot-scope="scope">
          <span v-if="scope.row.expireTime">{{ scope.row.expireTime }}</span>
          <el-tag v-else type="info">{{ $t('sys_blacklist.value.permanent') }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column align="center" width="160px" :label="$t('sys_blacklist.table.add_time')" prop="addTime" />

      <el-table-column align="center" :label="$t('sys_blacklist.table.actions')" width="280" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button type="info" size="mini" @click="handleDetail(scope.row)">{{ $t('sys_blacklist.button.detail') }}</el-button>
          <el-button v-if="scope.row.status === 0" v-permission="['POST /admin/blacklist/release']" type="success" size="mini" @click="handleRelease(scope.row)">{{ $t('sys_blacklist.button.release') }}</el-button>
          <el-button v-permission="['POST /admin/blacklist/update']" type="primary" size="mini" @click="handleUpdate(scope.row)">{{ $t('app.button.edit') }}</el-button>
          <el-button v-permission="['POST /admin/blacklist/delete']" type="danger" size="mini" @click="handleDelete(scope.row)">{{ $t('app.button.delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total>0" :total="total" :page.sync="listQuery.page" :limit.sync="listQuery.limit" @pagination="getList" />

    <!-- 添加或修改对话框 -->
    <el-dialog :title="textMap[dialogStatus]" :visible.sync="dialogFormVisible">
      <el-form ref="dataForm" :rules="rules" :model="dataForm" status-icon label-position="left" label-width="100px" style="width: 450px; margin-left:50px;">
        <el-form-item :label="$t('sys_blacklist.form.ip')" prop="ip">
          <el-input v-model="dataForm.ip" :disabled="dialogStatus === 'update'" />
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.form.reason')" prop="reason">
          <el-input v-model="dataForm.reason" :disabled="dialogStatus === 'update'" :placeholder="$t('sys_blacklist.placeholder.reason')" />
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.form.expire_time')" prop="expireTime">
          <el-date-picker
            v-model="dataForm.expireTime"
            type="datetime"
            value-format="yyyy-MM-dd HH:mm:ss"
            :placeholder="$t('sys_blacklist.placeholder.expire_time')"
            style="width: 100%;"
          />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="dialogFormVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button v-if="dialogStatus === 'create'" v-permission="['POST /admin/blacklist/create']" type="primary" @click="createData">{{ $t('app.button.confirm') }}</el-button>
        <el-button v-else v-permission="['POST /admin/blacklist/update']" type="primary" @click="updateData">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 详情对话框（含自动封禁的取证信息） -->
    <el-dialog :title="$t('sys_blacklist.dialog.detail')" :visible.sync="dialogDetailVisible">
      <el-form label-position="left" label-width="100px" style="width: 500px; margin-left:50px;">
        <el-form-item :label="$t('sys_blacklist.table.ip')">
          <span>{{ detailForm.ip }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.table.type')">
          <span>{{ $t(detailForm.type === 0 ? 'sys_blacklist.value.type_auto' : 'sys_blacklist.value.type_manual') }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.table.status')">
          <span>{{ $t(detailForm.status === 0 ? 'sys_blacklist.value.status_banned' : 'sys_blacklist.value.status_released') }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.table.reason')">
          <span>{{ detailForm.reason }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.table.expire_time')">
          <span>{{ detailForm.expireTime || $t('sys_blacklist.value.permanent') }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.table.add_time')">
          <span>{{ detailForm.addTime }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.detail.url')">
          <span class="detail-text">{{ detailForm.url || '-' }}</span>
        </el-form-item>
        <el-form-item :label="$t('sys_blacklist.detail.params')">
          <span class="detail-text">{{ detailForm.params || '-' }}</span>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="dialogDetailVisible = false">{{ $t('app.button.cancel') }}</el-button>
      </div>
    </el-dialog>

  </div>
</template>

<script>
import { listBlacklist, createBlacklist, updateBlacklist, releaseBlacklist, deleteBlacklist } from '@/api/blacklist'
import Pagination from '@/components/Pagination' // Secondary package based on el-pagination

const ipValidator = (rule, value, callback) => {
  if (!value) {
    callback(new Error('IP地址不能为空'))
    return
  }
  // IPv4：四段 0-255；IPv6：允许十六进制与冒号（含 :: 压缩形式）
  const ipv4 = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(value)
  if (ipv4) {
    const valid = ipv4.slice(1).every(seg => Number(seg) <= 255)
    valid ? callback() : callback(new Error('IP地址格式不正确'))
    return
  }
  if (value.indexOf(':') >= 0 && /^[0-9a-fA-F:]+$/.test(value)) {
    callback()
    return
  }
  callback(new Error('IP地址格式不正确'))
}

export default {
  name: 'Blacklist',
  components: { Pagination },
  data() {
    return {
      list: [],
      total: 0,
      listLoading: true,
      listQuery: {
        page: 1,
        limit: 20,
        ip: undefined,
        type: undefined,
        status: undefined,
        sort: 'add_time',
        order: 'desc'
      },
      dataForm: {
        id: undefined,
        ip: undefined,
        reason: undefined,
        expireTime: undefined
      },
      detailForm: {},
      dialogFormVisible: false,
      dialogDetailVisible: false,
      dialogStatus: '',
      rules: {
        ip: [{ required: true, validator: ipValidator, trigger: 'blur' }]
      },
      downloadLoading: false
    }
  },
  computed: {
    textMap() {
      return {
        update: this.$t('sys_blacklist.dialog.update'),
        create: this.$t('sys_blacklist.dialog.create')
      }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.listLoading = true
      listBlacklist(this.listQuery).then(response => {
        this.list = response.data.data.list
        this.total = response.data.data.total
        this.listLoading = false
      }).catch(() => {
        this.list = []
        this.total = 0
        this.listLoading = false
      })
    },
    handleFilter() {
      this.listQuery.page = 1
      this.getList()
    },
    resetForm() {
      this.dataForm = {
        id: undefined,
        ip: undefined,
        reason: undefined,
        expireTime: undefined
      }
    },
    handleCreate() {
      this.resetForm()
      this.dialogStatus = 'create'
      this.dialogFormVisible = true
      this.$nextTick(() => {
        this.$refs['dataForm'].clearValidate()
      })
    },
    createData() {
      this.$refs['dataForm'].validate((valid) => {
        if (valid) {
          createBlacklist(this.dataForm).then(() => {
            this.dialogFormVisible = false
            this.$notify.success({
              title: '成功',
              message: this.$t('sys_blacklist.text.create_success')
            })
            this.getList()
          }).catch(response => {
            this.$notify.error({
              title: '失败',
              message: response.data.errmsg
            })
          })
        }
      })
    },
    handleUpdate(row) {
      this.dataForm = {
        id: row.id,
        ip: row.ip,
        reason: row.reason,
        expireTime: row.expireTime || undefined
      }
      this.dialogStatus = 'update'
      this.dialogFormVisible = true
      this.$nextTick(() => {
        this.$refs['dataForm'].clearValidate()
      })
    },
    updateData() {
      // 后端 update 仅更新过期时间；清空表示改为永久封禁
      updateBlacklist({ id: this.dataForm.id, expireTime: this.dataForm.expireTime || null }).then(() => {
        this.dialogFormVisible = false
        this.$notify.success({
          title: '成功',
          message: this.$t('sys_blacklist.text.update_success')
        })
        this.getList()
      }).catch(response => {
        this.$notify.error({
          title: '失败',
          message: response.data.errmsg
        })
      })
    },
    handleDetail(row) {
      this.detailForm = Object.assign({}, row)
      this.dialogDetailVisible = true
    },
    handleRelease(row) {
      this.$confirm(this.$t('sys_blacklist.text.release_confirm'), '提示', {
        confirmButtonText: this.$t('app.button.confirm'),
        cancelButtonText: this.$t('app.button.cancel'),
        type: 'warning'
      }).then(() => {
        releaseBlacklist({ id: row.id }).then(() => {
          this.$notify.success({
            title: '成功',
            message: this.$t('sys_blacklist.text.release_success')
          })
          this.getList()
        }).catch(response => {
          this.$notify.error({
            title: '失败',
            message: response.data.errmsg
          })
        })
      }).catch(() => {})
    },
    handleDelete(row) {
      this.$confirm(this.$t('sys_blacklist.text.delete_confirm'), '提示', {
        confirmButtonText: this.$t('app.button.confirm'),
        cancelButtonText: this.$t('app.button.cancel'),
        type: 'warning'
      }).then(() => {
        deleteBlacklist({ id: row.id }).then(() => {
          this.$notify.success({
            title: '成功',
            message: this.$t('sys_blacklist.text.delete_success')
          })
          this.getList()
        }).catch(response => {
          this.$notify.error({
            title: '失败',
            message: response.data.errmsg
          })
        })
      }).catch(() => {})
    },
    handleDownload() {
      this.downloadLoading = true
      import('@/vendor/Export2Excel').then(excel => {
        const tHeader = ['ID', 'IP地址', '类型', '状态', '封禁原因', '过期时间', '添加时间']
        const filterVal = ['id', 'ip', 'type', 'status', 'reason', 'expireTime', 'addTime']
        excel.export_json_to_excel2(tHeader, this.list, filterVal, 'IP黑名单')
        this.downloadLoading = false
      })
    }
  }
}
</script>

<style scoped>
.detail-text {
  word-break: break-all;
}
</style>
