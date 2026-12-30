<template>
  <div class="app-container">

    <!-- 查询和其他操作 -->
    <div class="filter-container">
      <el-input v-model="listQuery.password" clearable class="filter-item" style="width: 200px;" :placeholder="$t('sys_weak_password.placeholder.filter_password')" @keyup.enter.native="handleFilter" />
      <el-button v-permission="['GET /admin/weakPassword/list']" class="filter-item" type="primary" icon="el-icon-search" @click="handleFilter">{{ $t('app.button.search') }}</el-button>
      <el-button v-permission="['POST /admin/weakPassword/create']" class="filter-item" type="primary" icon="el-icon-edit" @click="handleCreate">{{ $t('app.button.create') }}</el-button>
      <el-button v-permission="['POST /admin/weakPassword/batchCreate']" class="filter-item" type="primary" icon="el-icon-document-add" @click="handleBatchCreate">{{ $t('sys_weak_password.button.batch_create') }}</el-button>
      <el-button class="filter-item" type="warning" icon="el-icon-key" @click="handleCheck">{{ $t('sys_weak_password.button.check') }}</el-button>
      <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
    </div>

    <!-- 查询结果 -->
    <el-table v-loading="listLoading" height="100%" :data="list" :element-loading-text="$t('app.message.list_loading')" border fit highlight-current-row>

      <el-table-column align="center" width="100px" :label="$t('sys_weak_password.table.id')" prop="id" sortable />

      <el-table-column align="center" min-width="200px" :label="$t('sys_weak_password.table.password')" prop="password" />

      <el-table-column align="center" width="180px" :label="$t('sys_weak_password.table.add_time')" prop="addTime" />

      <el-table-column align="center" :label="$t('sys_weak_password.table.actions')" width="200" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button v-permission="['POST /admin/weakPassword/update']" type="primary" size="mini" @click="handleUpdate(scope.row)">{{ $t('app.button.edit') }}</el-button>
          <el-button v-permission="['POST /admin/weakPassword/delete']" type="danger" size="mini" @click="handleDelete(scope.row)">{{ $t('app.button.delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total>0" :total="total" :page.sync="listQuery.page" :limit.sync="listQuery.limit" @pagination="getList" />

    <!-- 添加或修改对话框 -->
    <el-dialog :title="textMap[dialogStatus]" :visible.sync="dialogFormVisible">
      <el-form ref="dataForm" :rules="rules" :model="dataForm" status-icon label-position="left" label-width="100px" style="width: 400px; margin-left:50px;">
        <el-form-item :label="$t('sys_weak_password.form.password')" prop="password">
          <el-input v-model="dataForm.password" />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="dialogFormVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button v-if="dialogStatus === 'create'" v-permission="['POST /admin/weakPassword/create']" type="primary" @click="createData">{{ $t('app.button.confirm') }}</el-button>
        <el-button v-else v-permission="['POST /admin/weakPassword/update']" type="primary" @click="updateData">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 批量添加对话框 -->
    <el-dialog :title="$t('sys_weak_password.dialog.batch')" :visible.sync="dialogBatchVisible">
      <el-input
        v-model="batchText"
        type="textarea"
        :rows="10"
        :placeholder="$t('sys_weak_password.placeholder.batch')"
      />
      <div slot="footer" class="dialog-footer">
        <el-button @click="dialogBatchVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button v-permission="['POST /admin/weakPassword/batchCreate']" type="primary" :loading="batchLoading" @click="batchCreateData">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 弱口令检测对话框 -->
    <el-dialog :title="$t('sys_weak_password.dialog.check')" :visible.sync="dialogCheckVisible">
      <el-form label-position="left" label-width="100px" style="width: 420px; margin-left:50px;">
        <el-form-item :label="$t('sys_weak_password.form.password')">
          <el-input v-model="checkPassword" :placeholder="$t('sys_weak_password.placeholder.check_password')" @keyup.enter.native="doCheck" />
        </el-form-item>
        <el-form-item v-if="checkResult !== null" :label="$t('sys_weak_password.text.check_result')">
          <el-tag :type="checkResult ? 'danger' : 'success'">{{ $t(checkResult ? 'sys_weak_password.text.check_weak' : 'sys_weak_password.text.check_strong') }}</el-tag>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="dialogCheckVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" :loading="checkLoading" @click="doCheck">{{ $t('sys_weak_password.button.do_check') }}</el-button>
      </div>
    </el-dialog>

  </div>
</template>

<script>
import { listWeakPassword, createWeakPassword, updateWeakPassword, deleteWeakPassword, batchCreateWeakPassword, checkWeakPassword } from '@/api/weakPassword'
import Pagination from '@/components/Pagination' // Secondary package based on el-pagination

export default {
  name: 'WeakPassword',
  components: { Pagination },
  data() {
    return {
      list: [],
      total: 0,
      listLoading: true,
      listQuery: {
        page: 1,
        limit: 20,
        password: undefined,
        sort: 'add_time',
        order: 'desc'
      },
      dataForm: {
        id: undefined,
        password: undefined
      },
      dialogFormVisible: false,
      dialogStatus: '',
      rules: {
        password: [{ required: true, message: '弱口令不能为空', trigger: 'blur' }]
      },
      dialogBatchVisible: false,
      batchText: '',
      batchLoading: false,
      dialogCheckVisible: false,
      checkPassword: '',
      checkResult: null,
      checkLoading: false,
      downloadLoading: false
    }
  },
  computed: {
    textMap() {
      return {
        update: this.$t('sys_weak_password.dialog.update'),
        create: this.$t('sys_weak_password.dialog.create')
      }
    }
  },
  created() {
    this.getList()
  },
  methods: {
    getList() {
      this.listLoading = true
      listWeakPassword(this.listQuery).then(response => {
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
        password: undefined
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
          createWeakPassword(this.dataForm).then(() => {
            this.dialogFormVisible = false
            this.$notify.success({
              title: '成功',
              message: this.$t('sys_weak_password.text.create_success')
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
      this.dataForm = Object.assign({}, row)
      this.dialogStatus = 'update'
      this.dialogFormVisible = true
      this.$nextTick(() => {
        this.$refs['dataForm'].clearValidate()
      })
    },
    updateData() {
      this.$refs['dataForm'].validate((valid) => {
        if (valid) {
          updateWeakPassword(this.dataForm).then(() => {
            this.dialogFormVisible = false
            this.$notify.success({
              title: '成功',
              message: this.$t('sys_weak_password.text.update_success')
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
    handleDelete(row) {
      this.$confirm(this.$t('sys_weak_password.text.delete_confirm'), '提示', {
        confirmButtonText: this.$t('app.button.confirm'),
        cancelButtonText: this.$t('app.button.cancel'),
        type: 'warning'
      }).then(() => {
        deleteWeakPassword({ id: row.id }).then(() => {
          this.$notify.success({
            title: '成功',
            message: this.$t('sys_weak_password.text.delete_success')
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
    handleBatchCreate() {
      this.batchText = ''
      this.dialogBatchVisible = true
    },
    batchCreateData() {
      // 按行拆分，去空白、去空行、去重
      const passwords = [...new Set(
        this.batchText.split(/\r?\n/).map(s => s.trim()).filter(s => s.length > 0)
      )]
      if (passwords.length === 0) {
        this.$message.warning(this.$t('sys_weak_password.text.batch_empty'))
        return
      }
      this.batchLoading = true
      batchCreateWeakPassword(passwords).then(response => {
        this.batchLoading = false
        this.dialogBatchVisible = false
        this.$notify.success({
          title: '成功',
          message: this.$t('sys_weak_password.text.batch_success').replace('{count}', response.data.data)
        })
        this.getList()
      }).catch(response => {
        this.batchLoading = false
        this.$notify.error({
          title: '失败',
          message: response.data.errmsg
        })
      })
    },
    handleCheck() {
      this.checkPassword = ''
      this.checkResult = null
      this.dialogCheckVisible = true
    },
    doCheck() {
      if (!this.checkPassword) {
        this.$message.warning(this.$t('sys_weak_password.placeholder.check_password'))
        return
      }
      this.checkLoading = true
      checkWeakPassword({ password: this.checkPassword }).then(response => {
        this.checkResult = response.data.data
        this.checkLoading = false
      }).catch(response => {
        this.checkLoading = false
        this.$notify.error({
          title: '失败',
          message: response.data.errmsg
        })
      })
    },
    handleDownload() {
      this.downloadLoading = true
      import('@/vendor/Export2Excel').then(excel => {
        const tHeader = ['ID', '弱口令', '添加时间']
        const filterVal = ['id', 'password', 'addTime']
        excel.export_json_to_excel2(tHeader, this.list, filterVal, '弱口令字典')
        this.downloadLoading = false
      })
    }
  }
}
</script>
