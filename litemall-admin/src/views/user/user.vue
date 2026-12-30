<template>
  <div class="app-container">

    <!-- 查询和其他操作 -->
    <div class="list-toolbar">
      <div v-show="showSearch" class="filter-container">
        <el-input v-model="listQuery.username" clearable class="filter-item" style="width: 160px;" :placeholder="$t('user_user.placeholder.filter_username')" />
        <el-input v-model="listQuery.userId" clearable class="filter-item" style="width: 160px;" :placeholder="$t('user_user.placeholder.filter_user_id')" />
        <el-input v-model="listQuery.mobile" clearable class="filter-item" style="width: 160px;" :placeholder="$t('user_user.placeholder.filter_mobile')" />
        <el-select v-model="listQuery.status" clearable class="filter-item" style="width: 140px;" :placeholder="$t('user_user.placeholder.filter_status')">
          <el-option v-for="(item, index) in statusDic" :key="index" :label="item" :value="index" />
        </el-select>
        <el-date-picker v-model="listQuery.timeArray" type="datetimerange" value-format="yyyy-MM-dd HH:mm:ss" class="filter-item" range-separator="~" :start-placeholder="$t('user_user.placeholder.filter_time_start')" :end-placeholder="$t('user_user.placeholder.filter_time_end')" />
        <el-button v-permission="['GET /admin/user/list']" class="filter-item" type="primary" icon="el-icon-search" @click="handleFilter">{{ $t('app.button.search') }}</el-button>
        <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
      </div>
      <right-toolbar :column-key="columnKey" :show-search.sync="showSearch" :columns="columns" @queryTable="handleFilter" @columns-change="handleColumnsChange" />
    </div>

    <!-- 查询结果 -->
    <el-table ref="userTable" v-loading="listLoading" height="100%" :data="list" :element-loading-text="$t('app.message.list_loading')" border fit highlight-current-row>
      <el-table-column v-if="columns[0].visible" :key="columns[0].key" align="center" width="100px" :label="$t(columns[0].labelKey)" prop="id" sortable />

      <el-table-column v-if="columns[1].visible" :key="columns[1].key" align="center" :label="$t(columns[1].labelKey)" prop="nickname" />

      <el-table-column v-if="columns[2].visible" :key="columns[2].key" align="center" :label="$t(columns[2].labelKey)" width="80">
        <template slot-scope="scope">
          <el-avatar :src="scope.row.avatar" />
        </template>
      </el-table-column>

      <el-table-column v-if="columns[3].visible" :key="columns[3].key" align="center" :label="$t(columns[3].labelKey)" prop="mobile" />

      <el-table-column v-if="columns[4].visible" :key="columns[4].key" align="center" :label="$t(columns[4].labelKey)" prop="gender">
        <template slot-scope="scope">
          <el-tag>{{ genderDic[scope.row.gender] }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[5].visible" :key="columns[5].key" align="center" :label="$t(columns[5].labelKey)" prop="birthday" />

      <el-table-column v-if="columns[6].visible" :key="columns[6].key" align="center" :label="$t(columns[6].labelKey)" prop="userLevel">
        <template slot-scope="scope">
          <el-tag>{{ levelDic[scope.row.userLevel] }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[7].visible" :key="columns[7].key" align="center" :label="$t(columns[7].labelKey)" prop="status">
        <template slot-scope="scope">
          <el-tag>{{ statusDic[scope.row.status] }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[8].visible" :key="columns[8].key" align="center" :label="$t(columns[8].labelKey)" prop="addTime" min-width="140" />

      <el-table-column align="center" :label="$t('user_user.table.actions')" width="250" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button v-permission="['GET /admin/user/detail']" type="primary" size="mini" @click="handleDetail(scope.row)">{{ $t('app.button.detail') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total>0" :total="total" :page.sync="listQuery.page" :limit.sync="listQuery.limit" @pagination="getList" />
    <!-- 用户编辑对话框 -->
    <el-dialog :visible.sync="userDialogVisible" :title="$t('user_user.dialog.edit')">
      <el-form ref="userDetail" :model="userDetail" status-icon label-position="left" label-width="100px" style="width: 400px; margin-left:50px;">
        <el-form-item :label="$t('user_user.form.username')" prop="username">
          <el-input v-model="userDetail.username" :disabled="true" />
        </el-form-item>
        <el-form-item :label="$t('user_user.form.nickname')" prop="nickname">
          <el-input v-model="userDetail.nickname" />
        </el-form-item>
        <el-form-item :label="$t('user_user.form.mobile')" prop="mobile">
          <el-input v-model="userDetail.mobile" />
        </el-form-item>
        <el-form-item :label="$t('user_user.form.gender')" prop="gender">
          <el-select v-model="userDetail.gender" :placeholder="$t('user_user.placeholder.gender')"><el-option v-for="(item, index) in genderDic" :key="index" :label="item" :value="index" /></el-select>
        </el-form-item>
        <el-form-item :label="$t('user_user.form.user_level')" prop="userLevel">
          <el-select v-model="userDetail.userLevel" :placeholder="$t('user_user.placeholder.user_level')"><el-option v-for="(item, index) in levelDic" :key="index" :label="item" :value="index" /></el-select>
        </el-form-item>
        <el-form-item :label="$t('user_user.form.status')" prop="status">
          <el-select v-model="userDetail.status" :placeholder="$t('user_user.placeholder.status')"><el-option v-for="(item, index) in statusDic" :key="index" :label="item" :value="index" /></el-select>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="userDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button v-permission="['POST /admin/user/update']" type="primary" @click="handleUserUpdate">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { fetchList, userDetail, updateUser } from '@/api/user'
import Pagination from '@/components/Pagination' // Secondary package based on el-pagination
import RightToolbar from '@/components/RightToolbar'
import { fetchAllPages, exportRowsToExcel } from '@/utils/exportExcel'

export default {
  name: 'User',
  components: { Pagination, RightToolbar },
  data() {
    return {
      showSearch: true,
      columnKey: 'admin:user:list',
      columns: [
        { key: 'id', labelKey: 'user_user.table.id', visible: true },
        { key: 'nickname', labelKey: 'user_user.table.nickname', visible: true },
        { key: 'avatar', labelKey: 'user_user.table.avatar', visible: true },
        { key: 'mobile', labelKey: 'user_user.table.mobile', visible: true },
        { key: 'gender', labelKey: 'user_user.table.gender', visible: true },
        { key: 'birthday', labelKey: 'user_user.table.birthday', visible: true },
        { key: 'userLevel', labelKey: 'user_user.table.user_level', visible: true },
        { key: 'status', labelKey: 'user_user.table.status', visible: true },
        { key: 'addTime', labelKey: 'user_user.table.add_time', visible: true }
      ],
      list: null,
      total: 0,
      listLoading: true,
      listQuery: {
        page: 1,
        limit: 20,
        username: undefined,
        mobile: undefined,
        userId: undefined,
        status: undefined,
        timeArray: [],
        sort: 'add_time',
        order: 'desc'
      },
      downloadLoading: false,
      genderDic: ['未知', '男', '女'],
      levelDic: ['普通用户', 'VIP用户', '高级VIP用户'],
      statusDic: ['可用', '禁用', '注销'],
      userDialogVisible: false,
      userDetail: {}
    }
  },
  created() {
    this.getList()
  },
  methods: {
    handleColumnsChange() {
      this.$nextTick(() => {
        if (this.$refs.userTable) {
          this.$refs.userTable.doLayout()
        }
      })
    },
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
      if (this.listQuery.userId) {
        userDetail(this.listQuery.userId).then(response => {
          this.list = []
          if (response.data.data) {
            this.list.push(response.data.data)
            this.total = 1
            this.listLoading = false
          } else {
            this.list = []
            this.total = 0
            this.listLoading = false
          }
        }).catch(() => {
          this.list = []
          this.total = 0
          this.listLoading = false
        })
      } else {
        fetchList(this.listQuery).then(response => {
          this.list = response.data.data.list
          this.total = response.data.data.total
          this.listLoading = false
        }).catch(() => {
          this.list = []
          this.total = 0
          this.listLoading = false
        })
      }
    },
    handleFilter() {
      this.listQuery.page = 1
      this.getList()
    },
    handleDownload() {
      this.downloadLoading = true
      const filters = this.buildListParams(this.listQuery)
      const sourcePromise = this.listQuery.userId
        ? userDetail(this.listQuery.userId).then(res => {
          const user = res.data.data
          return { rows: user ? [user] : [], total: user ? 1 : 0, truncated: false }
        })
        : fetchAllPages(({ page, limit }) => {
          return fetchList(Object.assign({}, filters, { page, limit })).then(res => res.data.data)
        })
      sourcePromise.then(result => {
        if (result.rows.length === 0) {
          this.$message.warning(this.$t('app.message.export_empty'))
          return
        }
        return import('@/vendor/Export2Excel').then(excel => {
          const tHeader = ['用户ID', '用户名', '昵称', '手机号码', '性别', '生日', '用户等级', '状态', '注册时间']
          const filterVal = ['id', 'username', 'nickname', 'mobile', 'gender', 'birthday', 'userLevel', 'status', 'addTime']
          const rows = result.rows.map(row => Object.assign({}, row, {
            gender: this.genderDic[row.gender] || row.gender,
            userLevel: this.levelDic[row.userLevel] || row.userLevel,
            status: this.statusDic[row.status] || row.status
          }))
          exportRowsToExcel(excel, tHeader, rows, filterVal, '用户信息')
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
    },
    handleDetail(row) {
      this.userDetail = row
      this.userDialogVisible = true
    },
    handleUserUpdate() {
      updateUser(this.userDetail)
        .then((response) => {
          this.userDialogVisible = false
          this.$notify.success({
            title: this.$t('app.message.success'),
            message: '更新用户成功'
          })
          this.getList()
        })
        .catch(response => {
          this.$notify.error({
            title: this.$t('app.message.fail'),
            message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
          })
        })
    }
  }
}
</script>

<style lang="scss" scoped>
.list-toolbar {
  flex-shrink: 0;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  .filter-container {
    flex: 1;
    min-width: 0;
  }
  .right-tool-bar {
    margin-left: auto;
  }
}
</style>
