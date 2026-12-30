<template>
  <div class="app-container">

    <!-- 查询和其他操作 -->
    <div class="list-toolbar">
      <div v-show="showSearch" class="filter-container">
        <el-input v-model="listQuery.goodsId" clearable class="filter-item" style="width: 140px;" :placeholder="$t('goods_list.placeholder.filter_goods_id')" />
        <el-input v-model="listQuery.goodsSn" clearable class="filter-item" style="width: 140px;" :placeholder="$t('goods_list.placeholder.filter_goods_sn')" />
        <el-input v-model="listQuery.name" clearable class="filter-item" style="width: 140px;" :placeholder="$t('goods_list.placeholder.filter_name')" />
        <el-cascader v-model="categoryPath" :options="categoryList" :props="{ checkStrictly: true }" clearable class="filter-item" style="width: 180px;" :placeholder="$t('goods_list.placeholder.filter_category')" @change="handleCategoryChange" />
        <el-select v-model="listQuery.brandId" clearable class="filter-item" style="width: 160px;" :placeholder="$t('goods_list.placeholder.filter_brand')">
          <el-option v-for="item in brandList" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-select v-model="listQuery.isOnSale" clearable class="filter-item" style="width: 130px;" :placeholder="$t('goods_list.placeholder.filter_on_sale')">
          <el-option :label="$t('goods_list.value.is_on_sale_true')" :value="true" />
          <el-option :label="$t('goods_list.value.is_on_sale_false')" :value="false" />
        </el-select>
        <el-input v-model="listQuery.priceMin" clearable class="filter-item" style="width: 110px;" :placeholder="$t('goods_list.placeholder.filter_price_min')" />
        <el-input v-model="listQuery.priceMax" clearable class="filter-item" style="width: 110px;" :placeholder="$t('goods_list.placeholder.filter_price_max')" />
        <el-button v-permission="['GET /admin/goods/list']" class="filter-item" type="primary" icon="el-icon-search" @click="handleFilter">{{ $t('app.button.search') }}</el-button>
        <el-button v-permission="['POST /admin/goods/create']" class="filter-item" type="primary" icon="el-icon-edit" @click="handleCreate">{{ $t('app.button.create') }}</el-button>
        <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
        <el-button v-permission="['POST /admin/goods/delete']" class="filter-item" type="danger" icon="el-icon-delete" :disabled="batchSelection.length === 0" @click="handleDeleteRows">{{ $t('app.button.batch_delete') }}</el-button>
        <el-button v-permission="['POST /admin/goods/batch-sale']" class="filter-item" type="success" icon="el-icon-top" :disabled="batchSelection.length === 0" :loading="batchSaleLoading" @click="handleBatchSale(true)">{{ $t('app.button.batch_sale_on') }}</el-button>
        <el-button v-permission="['POST /admin/goods/batch-sale']" class="filter-item" type="warning" icon="el-icon-bottom" :disabled="batchSelection.length === 0" :loading="batchSaleLoading" @click="handleBatchSale(false)">{{ $t('app.button.batch_sale_off') }}</el-button>
        <el-button v-permission="['POST /admin/goods/batch-update']" class="filter-item" type="primary" icon="el-icon-edit-outline" :disabled="batchSelection.length === 0" @click="handleBatchUpdateOpen">{{ $t('app.button.batch_update') }}</el-button>
      </div>
      <right-toolbar :column-key="columnKey" :show-search.sync="showSearch" :columns="columns" @queryTable="handleFilter" @columns-change="handleColumnsChange" />
    </div>

    <!-- 查询结果 -->
    <el-table ref="goodsTable" v-loading="listLoading" height="100%" :data="list" :element-loading-text="$t('app.message.list_loading')" border fit highlight-current-row @selection-change="handleSelectionChange">
      <el-table-column type="expand">
        <template slot-scope="props">
          <el-form label-position="left" class="table-expand">
            <el-form-item :label="$t('goods_list.table.goods_sn')">
              <span>{{ props.row.goodsSn }}</span>
            </el-form-item>
            <el-form-item :label="$t('goods_list.table.gallery')">
              <el-image v-for="pic in props.row.gallery" :key="pic" :src="pic" class="gallery" :preview-src-list="props.row.gallery" style="width: 40px; height: 40px" />
            </el-form-item>
            <el-form-item :label="$t('goods_list.table.brief')">
              <span>{{ props.row.brief }}</span>
            </el-form-item>
            <el-form-item :label="$t('goods_list.table.unit')">
              <span>{{ props.row.unit }}</span>
            </el-form-item>
            <el-form-item :label="$t('goods_list.table.keywords')">
              <span>{{ props.row.keywords }}</span>
            </el-form-item>
            <el-form-item :label="$t('goods_list.table.category_id')">
              <span>{{ props.row.categoryId }}</span>
            </el-form-item>
            <el-form-item :label="$t('goods_list.table.brand_id')">
              <span>{{ props.row.brandId }}</span>
            </el-form-item>

          </el-form>
        </template>
      </el-table-column>
      <el-table-column type="selection" width="55" />
      <el-table-column v-if="columns[0].visible" :key="columns[0].key" align="center" :label="$t(columns[0].labelKey)" prop="id" />

      <el-table-column v-if="columns[1].visible" :key="columns[1].key" align="center" min-width="100" :label="$t(columns[1].labelKey)" prop="name" />

      <el-table-column v-if="columns[2].visible" :key="columns[2].key" align="center" property="iconUrl" :label="$t(columns[2].labelKey)">
        <template slot-scope="scope">
          <el-image :src="thumbnail(scope.row.picUrl)" :preview-src-list="toPreview(scope.row, scope.row.picUrl)" style="width: 40px; height: 40px" />
        </template>
      </el-table-column>

      <el-table-column v-if="columns[3].visible" :key="columns[3].key" align="center" property="iconUrl" :label="$t(columns[3].labelKey)">
        <template slot-scope="scope">
          <img :src="scope.row.shareUrl" width="40">
        </template>
      </el-table-column>

      <el-table-column v-if="columns[4].visible" :key="columns[4].key" align="center" :label="$t(columns[4].labelKey)" prop="detail">
        <template slot-scope="scope">
          <el-dialog :visible.sync="detailDialogVisible" :title="$t('goods_list.dialog.detail')">
            <div v-safe-html="goodsDetail" class="goods-detail-box" />
          </el-dialog>
          <el-button type="primary" size="mini" @click="showDetail(scope.row.detail)">{{ $t('app.button.view') }}</el-button>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[5].visible" :key="columns[5].key" align="center" :label="$t(columns[5].labelKey)" prop="counterPrice" />

      <el-table-column v-if="columns[6].visible" :key="columns[6].key" align="center" :label="$t(columns[6].labelKey)" prop="retailPrice" />

      <el-table-column v-if="columns[7].visible" :key="columns[7].key" align="center" :label="$t(columns[7].labelKey)" prop="isNew">
        <template slot-scope="scope">
          <el-tag :type="scope.row.isNew ? 'success' : 'error' ">{{ $t(scope.row.isNew ? 'goods_list.value.is_new_true' : 'goods_list.value.is_new_false') }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[8].visible" :key="columns[8].key" align="center" :label="$t(columns[8].labelKey)" prop="isHot">
        <template slot-scope="scope">
          <el-tag :type="scope.row.isHot ? 'success' : 'error' ">{{ $t(scope.row.isHot ? 'goods_list.value.is_hot_true' : 'goods_list.value.is_hot_false') }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[9].visible" :key="columns[9].key" align="center" :label="$t(columns[9].labelKey)" prop="isOnSale">
        <template slot-scope="scope">
          <el-tag :type="scope.row.isOnSale ? 'success' : 'error' ">{{ $t(scope.row.isOnSale ? 'goods_list.value.is_on_sale_true' : 'goods_list.value.is_on_sale_false') }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column align="center" :label="$t('goods_list.table.actions')" width="200" class-name="small-padding fixed-width">
        <template slot-scope="scope">
          <el-button v-permission="['GET /admin/goods/detail', 'POST /admin/goods/update']" type="primary" size="mini" @click="handleUpdate(scope.row)">{{ $t('app.button.edit') }}</el-button>
          <el-button v-permission="['POST /admin/goods/delete']" type="danger" size="mini" @click="handleDelete(scope.row)">{{ $t('app.button.delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total>0" :total="total" :page.sync="listQuery.page" :limit.sync="listQuery.limit" @pagination="getList" />

    <!-- 批量修改类目与品牌 -->
    <el-dialog :visible.sync="batchUpdateDialogVisible" :title="$t('goods_list.dialog.batch_update')" width="480px">
      <div class="dialog-tip">{{ $t('goods_list.message.batch_update_tip') }}</div>
      <el-form label-position="left" label-width="120px">
        <el-form-item :label="$t('goods_list.form.category')">
          <el-cascader v-model="batchUpdateCategoryPath" :options="categoryList" :props="{ checkStrictly: true }" clearable style="width: 100%;" :placeholder="$t('goods_list.form.keep_unchanged')" />
        </el-form-item>
        <el-form-item :label="$t('goods_list.form.brand')">
          <el-select v-model="batchUpdateForm.brandId" clearable style="width: 100%;" :placeholder="$t('goods_list.form.keep_unchanged')">
            <el-option v-for="item in brandList" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="batchUpdateDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" :loading="batchUpdateLoading" @click="confirmBatchUpdate">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <el-tooltip placement="top" :content="$t('app.tooltip.back_to_top')">
      <back-to-top :visibility-height="100" />
    </el-tooltip>

  </div>
</template>

<style>
  .table-expand {
    font-size: 0;
    padding-left: 60px;
  }
  .table-expand label {
    width: 100px;
    color: #99a9bf;
  }
  .table-expand .el-form-item {
    margin-right: 0;
    margin-bottom: 0;
  }
  .gallery {
    width: 80px;
    margin-right: 10px;
  }
  .goods-detail-box img {
    width: 100%;
  }
</style>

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
.dialog-tip {
  color: #909399;
  font-size: 13px;
  margin-bottom: 10px;
  line-height: 1.5;
}
</style>

<script>
import { listGoods, deleteGoods, listCatAndBrand, batchSaleGoods, batchUpdateGoods } from '@/api/goods'
import BackToTop from '@/components/BackToTop'
import Pagination from '@/components/Pagination' // Secondary package based on el-pagination
import RightToolbar from '@/components/RightToolbar'
import { thumbnail, toPreview } from '@/utils/index'
import { fetchAllPages, exportRowsToExcel } from '@/utils/exportExcel'

export default {
  name: 'GoodsList',
  components: { BackToTop, Pagination, RightToolbar },
  data() {
    return {
      batchSelection: [],
      showSearch: true,
      columnKey: 'admin:goods:list',
      columns: [
        { key: 'id', labelKey: 'goods_list.table.id', visible: true },
        { key: 'name', labelKey: 'goods_list.table.name', visible: true },
        { key: 'picUrl', labelKey: 'goods_list.table.pic_url', visible: true },
        { key: 'shareUrl', labelKey: 'goods_list.table.share_url', visible: true },
        { key: 'detail', labelKey: 'goods_list.table.detail', visible: true },
        { key: 'counterPrice', labelKey: 'goods_list.table.counter_price', visible: true },
        { key: 'retailPrice', labelKey: 'goods_list.table.retail_price', visible: true },
        { key: 'isNew', labelKey: 'goods_list.table.is_new', visible: true },
        { key: 'isHot', labelKey: 'goods_list.table.is_hot', visible: true },
        { key: 'isOnSale', labelKey: 'goods_list.table.is_on_sale', visible: true }
      ],
      thumbnail,
      toPreview,
      list: [],
      total: 0,
      listLoading: true,
      listQuery: {
        page: 1,
        limit: 20,
        goodsId: undefined,
        goodsSn: undefined,
        name: undefined,
        categoryId: undefined,
        brandId: undefined,
        isOnSale: undefined,
        priceMin: undefined,
        priceMax: undefined,
        sort: 'add_time',
        order: 'desc'
      },
      categoryPath: [],
      categoryList: [],
      brandList: [],
      goodsDetail: '',
      detailDialogVisible: false,
      downloadLoading: false,
      batchSaleLoading: false,
      batchUpdateDialogVisible: false,
      batchUpdateLoading: false,
      batchUpdateCategoryPath: [],
      batchUpdateForm: {
        brandId: undefined
      }
    }
  },
  created() {
    this.getList()
    this.getCatAndBrand()
  },
  methods: {
    getList() {
      this.listLoading = true
      listGoods(this.listQuery).then(response => {
        this.list = response.data.data.list
        this.total = response.data.data.total
        this.listLoading = false
      }).catch(() => {
        this.list = []
        this.total = 0
        this.listLoading = false
      })
    },
    getCatAndBrand() {
      listCatAndBrand().then(response => {
        this.categoryList = response.data.data.categoryList
        this.brandList = response.data.data.brandList
      }).catch(() => {})
    },
    handleCategoryChange(value) {
      if (value && value.length > 0) {
        this.listQuery.categoryId = value[value.length - 1]
      } else {
        this.listQuery.categoryId = undefined
      }
    },
    handleFilter() {
      this.listQuery.page = 1
      this.getList()
    },
    handleColumnsChange() {
      this.$nextTick(() => {
        if (this.$refs.goodsTable) {
          this.$refs.goodsTable.doLayout()
        }
      })
    },
    handleCreate() {
      this.$router.push({ path: '/goods/create' })
    },
    handleUpdate(row) {
      this.$router.push({ path: '/goods/edit', query: { id: row.id }})
    },
    showDetail(detail) {
      this.goodsDetail = detail
      this.detailDialogVisible = true
    },
    handleDelete(row) {
      this.$confirm('确定删除?', '警告', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning',
        center: true
      }).then(() => {
        deleteGoods(row).then(response => {
          this.$notify.success({
            title: this.$t('app.message.success'),
            message: '删除成功'
          })
          this.getList()
        }).catch(response => {
          this.$notify.error({
            title: this.$t('app.message.fail'),
            message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
          })
        })
      }).catch(() => {})
    },
    handleSelectionChange(val) {
      this.batchSelection = val
    },
    handleDeleteRows() {
      if (this.batchSelection.length === 0) {
        return
      }
      this.$confirm('确定删除选中的 ' + this.batchSelection.length + ' 个商品?', '警告', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning',
        center: true
      }).then(() => {
        const tasks = this.batchSelection.map(row => {
          return deleteGoods(row).then(() => true).catch(response => {
            this.$notify.error({
              title: this.$t('app.message.fail'),
              message: (response && response.data && response.data.errmsg) || '删除失败'
            })
            return false
          })
        })
        Promise.all(tasks).then(results => {
          const failed = results.filter(ok => !ok).length
          if (failed === 0) {
            this.$notify.success({
              title: this.$t('app.message.success'),
              message: '删除成功'
            })
          }
          this.batchSelection = []
          this.getList()
        })
      }).catch(() => {})
    },
    handleBatchSale(isOnSale) {
      if (this.batchSelection.length === 0) {
        this.$message.warning(this.$t('goods_list.message.select_required'))
        return
      }
      const ids = this.batchSelection.map(row => row.id)
      const action = this.$t(isOnSale ? 'goods_list.message.batch_sale_on' : 'goods_list.message.batch_sale_off')
      this.$confirm(this.$t('goods_list.message.batch_sale_confirm', { count: ids.length, action: action }), {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning',
        center: true
      }).then(() => {
        this.batchSaleLoading = true
        batchSaleGoods({ ids: ids, isOnSale: isOnSale }).then(response => {
          const count = (response.data && response.data.data) || ids.length
          this.$notify.success({
            title: this.$t('app.message.success'),
            message: this.$t('goods_list.message.batch_update_success', { count: count })
          })
          this.getList()
        }).catch(response => {
          this.$notify.error({
            title: this.$t('app.message.fail'),
            message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
          })
        }).finally(() => {
          this.batchSaleLoading = false
        })
      }).catch(() => {})
    },
    handleBatchUpdateOpen() {
      if (this.batchSelection.length === 0) {
        this.$message.warning(this.$t('goods_list.message.select_required'))
        return
      }
      this.batchUpdateCategoryPath = []
      this.batchUpdateForm.brandId = undefined
      this.batchUpdateDialogVisible = true
    },
    confirmBatchUpdate() {
      const categoryId = this.batchUpdateCategoryPath && this.batchUpdateCategoryPath.length > 0
        ? this.batchUpdateCategoryPath[this.batchUpdateCategoryPath.length - 1]
        : undefined
      const brandId = this.batchUpdateForm.brandId || undefined
      if (categoryId === undefined && brandId === undefined) {
        this.$message.warning(this.$t('goods_list.message.batch_update_need_field'))
        return
      }
      const ids = this.batchSelection.map(row => row.id)
      this.$confirm(this.$t('goods_list.message.batch_update_confirm', { count: ids.length }), {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning',
        center: true
      }).then(() => {
        const payload = { ids: ids }
        if (categoryId !== undefined) {
          payload.categoryId = categoryId
        }
        if (brandId !== undefined) {
          payload.brandId = brandId
        }
        this.batchUpdateLoading = true
        batchUpdateGoods(payload).then(response => {
          const count = (response.data && response.data.data) || ids.length
          this.batchUpdateDialogVisible = false
          this.$notify.success({
            title: this.$t('app.message.success'),
            message: this.$t('goods_list.message.batch_update_success', { count: count })
          })
          this.getList()
        }).catch(response => {
          this.$notify.error({
            title: this.$t('app.message.fail'),
            message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
          })
        }).finally(() => {
          this.batchUpdateLoading = false
        })
      }).catch(() => {})
    },
    handleDownload() {
      this.downloadLoading = true
      const filters = Object.assign({}, this.listQuery)
      delete filters.page
      fetchAllPages(({ page, limit }) => {
        return listGoods(Object.assign({}, filters, { page, limit })).then(res => res.data.data)
      }).then(result => {
        if (result.rows.length === 0) {
          this.$message.warning(this.$t('app.message.export_empty'))
          return
        }
        return import('@/vendor/Export2Excel').then(excel => {
          const tHeader = ['商品ID', '商品编号', '名称', '专柜价格', '当前价格', '是否新品', '是否热品', '是否在售', '首页主图', '宣传图片列表', '商品介绍', '详细介绍', '商品图片', '商品单位', '关键字', '类目ID', '品牌商ID']
          const filterVal = ['id', 'goodsSn', 'name', 'counterPrice', 'retailPrice', 'isNew', 'isHot', 'isOnSale', 'listPicUrl', 'gallery', 'brief', 'detail', 'picUrl', 'goodsUnit', 'keywords', 'categoryId', 'brandId']
          exportRowsToExcel(excel, tHeader, result.rows, filterVal, '商品信息')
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
