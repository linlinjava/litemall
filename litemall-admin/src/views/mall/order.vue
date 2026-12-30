<template>
  <div class="app-container">

    <!-- 查询和其他操作 -->
    <div class="list-toolbar">
      <div v-show="showSearch" class="filter-container">
        <el-input v-model="listQuery.nickname" clearable class="filter-item" style="width: 150px;" :placeholder="$t('mall_order.placeholder.filter_nickname')" />
        <el-input v-model="listQuery.consignee" clearable class="filter-item" style="width: 150px;" :placeholder="$t('mall_order.placeholder.filter_consignee')" />
        <el-input v-model="listQuery.orderSn" clearable class="filter-item" style="width: 150px;" :placeholder="$t('mall_order.placeholder.filter_order_sn')" />
        <el-input v-model="listQuery.userId" clearable class="filter-item" style="width: 130px;" :placeholder="$t('mall_order.placeholder.filter_user_id')" />
        <el-input v-model="listQuery.mobile" clearable class="filter-item" style="width: 150px;" :placeholder="$t('mall_order.placeholder.filter_mobile')" />
        <el-input v-model="listQuery.payId" clearable class="filter-item" style="width: 170px;" :placeholder="$t('mall_order.placeholder.filter_pay_id')" />
        <el-date-picker v-model="listQuery.timeArray" type="datetimerange" value-format="yyyy-MM-dd HH:mm:ss" class="filter-item" :range-separator="$t('mall_order.text.date_range_separator')" :start-placeholder="$t('mall_order.placeholder.filter_time_start')" :end-placeholder="$t('mall_order.placeholder.filter_time_end')" :picker-options="pickerOptions" />
        <el-button v-permission="['GET /admin/order/list']" class="filter-item" type="primary" icon="el-icon-search" @click="handleFilter">{{ $t('app.button.search') }}</el-button>
        <el-button :loading="downloadLoading" class="filter-item" type="primary" icon="el-icon-download" @click="handleDownload">{{ $t('app.button.download') }}</el-button>
        <el-button v-permission="['POST /admin/order/batch-ship']" class="filter-item" type="primary" icon="el-icon-truck" @click="handleBatchShipOpen">{{ $t('app.button.batch_ship') }}</el-button>
        <el-button v-permission="['GET /admin/order/reconciliation']" class="filter-item" type="warning" icon="el-icon-warning-outline" @click="handleReconciliation">{{ $t('mall_order.button.reconciliation') }}</el-button>
      </div>
      <right-toolbar :column-key="columnKey" :show-search.sync="showSearch" :columns="columns" @queryTable="handleFilter" @columns-change="handleColumnsChange" />
    </div>

    <!-- 订单状态标签页 -->
    <el-tabs v-model="activeTab" class="order-tabs" stretch @tab-click="handleTabClick">
      <el-tab-pane v-for="tab in orderTabs" :key="tab.name" :label="$t(tab.labelKey)" :name="tab.name" />
    </el-tabs>

    <!-- 查询结果 -->
    <el-table ref="orderTable" v-loading="listLoading" height="100%" :data="list" :element-loading-text="$t('app.message.list_loading')" border fit highlight-current-row>

      <el-table-column type="expand">
        <template slot-scope="props">
          <div v-for="item in props.row.goodsVoList" :key="item.id" class="order-goods">
            <div class="picture">
              <img :src="item.picUrl" width="40">
            </div>
            <div class="name">
              {{ $t('mall_order.text.expand_goods_name', { goods_name: item.goodsName }) }}
            </div>
            <div class="spec">
              {{ $t('mall_order.text.expand_specifications', { specifications: item.specifications.join('-') }) }}
            </div>
            <div class="price">
              {{ $t('mall_order.text.expand_unit_price', { price: item.price }) }}
            </div>
            <div class="num">
              {{ $t('mall_order.text.expand_number', { number: item.number }) }}
            </div>
            <div class="price">
              {{ $t('mall_order.text.expand_subtotal_price', { price: item.price * item.number }) }}
            </div>
          </div>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[0].visible" :key="columns[0].key" align="center" min-width="120" :label="$t(columns[0].labelKey)" prop="orderSn" />

      <el-table-column v-if="columns[1].visible" :key="columns[1].key" align="center" :label="$t(columns[1].labelKey)" width="80">
        <template slot-scope="scope">
          <el-avatar :src="scope.row.avatar" />
        </template>
      </el-table-column>

      <el-table-column v-if="columns[2].visible" :key="columns[2].key" align="center" :label="$t(columns[2].labelKey)" prop="userName" />

      <el-table-column v-if="columns[3].visible" :key="columns[3].key" align="center" :label="$t(columns[3].labelKey)" prop="addTime" min-width="100">
        <template slot-scope="scope">
          {{ (scope.row.addTime || '').substring(0, 10) }}
        </template>
      </el-table-column>
      <el-table-column v-if="columns[4].visible" :key="columns[4].key" align="center" :label="$t(columns[4].labelKey)" prop="orderStatus">
        <template slot-scope="scope">
          <el-tag>{{ scope.row.orderStatus | orderStatusFilter }}</el-tag>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[5].visible" :key="columns[5].key" align="center" :label="$t(columns[5].labelKey)" prop="orderPrice">
        <template slot-scope="scope">
          {{ scope.row.orderPrice }} 元
        </template>
      </el-table-column>

      <el-table-column v-if="columns[6].visible" :key="columns[6].key" align="center" :label="$t(columns[6].labelKey)" prop="actualPrice">
        <template slot-scope="scope">
          {{ scope.row.actualPrice }} 元
        </template>
      </el-table-column>

      <el-table-column v-if="columns[7].visible" :key="columns[7].key" align="center" :label="$t(columns[7].labelKey)" prop="payTime" />

      <el-table-column v-if="columns[8].visible" :key="columns[8].key" align="center" :label="$t(columns[8].labelKey)" prop="consignee">
        <template slot-scope="scope">
          <span style="color:red; font-weight:bold;">{{ scope.row.consignee }}</span>
        </template>
      </el-table-column>

      <el-table-column v-if="columns[9].visible" :key="columns[9].key" align="center" :label="$t(columns[9].labelKey)" prop="mobile" min-width="100" />

      <el-table-column v-if="columns[10].visible" :key="columns[10].key" align="center" :label="$t(columns[10].labelKey)" prop="shipSn" />

      <el-table-column v-if="columns[11].visible" :key="columns[11].key" align="center" :label="$t(columns[11].labelKey)" prop="shipChannel" />

      <el-table-column v-if="columns[12].visible" :key="columns[12].key" align="center" :label="$t(columns[12].labelKey)" prop="adminRemark" min-width="140" show-overflow-tooltip>
        <template slot-scope="scope">
          {{ scope.row.adminRemark || '-' }}
        </template>
      </el-table-column>

      <el-table-column align="center" :label="$t('mall_order.table.actions')" width="270" class-name="oper">
        <template slot-scope="scope">
          <el-button v-permission="['GET /admin/order/detail']" type="primary" size="mini" @click="handleDetail(scope.row)">{{ $t('app.button.detail') }}</el-button>
          <el-button v-if="canDelete(scope.row)" v-permission="['POST /admin/order/delete']" type="danger" size="mini" @click="handleDelete(scope.row)">{{ $t('app.button.delete') }}</el-button>
          <el-button v-if="canPay(scope.row)" v-permission="['POST /admin/order/pay']" type="warning" size="mini" @click="handlePay(scope.row)">{{ $t('mall_order.button.pay') }}</el-button>
          <el-button v-if="canShip(scope.row)" v-permission="['POST /admin/order/ship']" type="primary" size="mini" @click="handleShip(scope.row)">{{ $t('mall_order.button.ship') }}</el-button>
          <el-button v-if="canRefund(scope.row)" v-permission="['POST /admin/order/refund']" type="danger" size="mini" @click="handleRefund(scope.row)">{{ $t('mall_order.button.refund') }}</el-button>
          <el-button v-permission="['POST /admin/order/remark']" type="info" size="mini" @click="handleRemark(scope.row)">{{ $t('app.button.remark') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-show="total>0" :total="total" :page.sync="listQuery.page" :limit.sync="listQuery.limit" @pagination="getList" />

    <!-- 订单详情对话框 -->
    <el-dialog :visible.sync="orderDialogVisible" :title="$t('mall_order.dialog.detail')" width="800">
      <section ref="print">
        <el-form :data="orderDetail" label-position="left">
          <el-form-item :label="$t('mall_order.form.detail_order_sn')">
            <span>{{ orderDetail.order.orderSn }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_order_status')">
            <el-tag>{{ orderDetail.order.orderStatus | orderStatusFilter }}</el-tag>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_user_nickname')">
            <span>{{ orderDetail.user.nickname }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_message')">
            <span>{{ orderDetail.order.message }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_admin_remark')">
            <span>{{ orderDetail.order.adminRemark || '-' }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_receiving_info')">
            <span>{{ $t('mall_order.text.detail_consigne', { consignee: orderDetail.order.consignee }) }}</span>
            <span>{{ $t('mall_order.text.detail_mobile', { mobile: orderDetail.order.mobile }) }}</span>
            <span>{{ $t('mall_order.text.detail_address', { address: orderDetail.order.address }) }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_goods')">
            <el-table :data="orderDetail.orderGoods" border fit highlight-current-row>
              <el-table-column align="center" :label="$t('mall_order.table.detail_goods_name')" prop="goodsName" />
              <el-table-column align="center" :label="$t('mall_order.table.detail_goods_sn')" prop="goodsSn" />
              <el-table-column align="center" :label="$t('mall_order.table.detail_goods_specifications')" prop="specifications" />
              <el-table-column align="center" :label="$t('mall_order.table.detail_goods_price')" prop="price" />
              <el-table-column align="center" :label="$t('mall_order.table.detail_goods_number')" prop="number" />
              <el-table-column align="center" :label="$t('mall_order.table.detail_goods_pic_url')" prop="picUrl">
                <template slot-scope="scope">
                  <img :src="scope.row.picUrl" width="40">
                </template>
              </el-table-column>
            </el-table>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_price_info')">
            <span>
              {{ $t('mall_order.text.detail_price_info', {
                actual_price: orderDetail.order.actualPrice,
                goods_price: orderDetail.order.goodsPrice,
                freight_price: orderDetail.order.freightPrice,
                coupon_price: orderDetail.order.couponPrice,
                integral_price: orderDetail.order.integralPrice
              }) }}
            </span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_pay_info')">
            <span>{{ $t('mall_order.text.detail_pay_channel', { pay_channel: '微信支付' }) }}</span>
            <span>{{ $t('mall_order.text.detail_pay_time', { pay_time: orderDetail.order.payTime }) }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_ship_info')">
            <span>{{ $t('mall_order.text.detail_ship_channel', { ship_channel: orderDetail.order.shipChannel }) }}</span>
            <span>{{ $t('mall_order.text.detail_ship_sn', { ship_sn: orderDetail.order.shipSn }) }}</span>
            <span>{{ $t('mall_order.text.detail_ship_time', { ship_time: orderDetail.order.shipTime }) }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_refund_info')">
            <span>{{ $t('mall_order.text.detail_refund_amount', { refund_amount: orderDetail.order.refundAmount }) }}</span>
            <span>{{ $t('mall_order.text.detail_refund_type', { refund_type: orderDetail.order.refundType }) }}</span>
            <span>{{ $t('mall_order.text.detail_refund_content', { refund_content: orderDetail.order.refundContent }) }}</span>
            <span>{{ $t('mall_order.text.detail_refund_time', { refund_time: orderDetail.order.refundTime }) }}</span>
          </el-form-item>
          <el-form-item :label="$t('mall_order.form.detail_receipt_info')">
            <span>{{ $t('mall_order.text.detail_confirm_time', { confirm_time: orderDetail.order.confirmTime }) }}</span>
          </el-form-item>
        </el-form>
      </section>
      <span slot="footer" class="dialog-footer">
        <el-button @click="orderDialogVisible = false">{{ $t('mall_order.button.detail_cancel') }}</el-button>
        <el-button type="primary" @click="printOrder">{{ $t('mall_order.button.detail_print') }}</el-button>
      </span>
    </el-dialog>

    <!-- 收款对话框 -->
    <el-dialog :visible.sync="payDialogVisible" :title="$t('mall_order.dialog.pay')" width="40%" center>
      <el-form ref="payForm" :model="payForm" status-icon label-position="left" label-width="100px">
        <div style="margin-bottom: 10px;">
          {{ $t('mall_order.message.pay_confirm', { order_sn: payForm.orderSn }) }}
        </div>
        <el-form-item :label="$t('mall_order.form.pay_old_money')" prop="oldMoney">
          <el-input-number v-model="payForm.oldMoney" :controls="false" disabled />
        </el-form-item>
        <el-form-item :label="$t('mall_order.form.pay_new_money')" prop="newMoney">
          <el-input-number v-model="payForm.newMoney" :controls="false" />
        </el-form-item>
      </el-form>
      <el-table :data="payForm.goodsList">
        <el-table-column property="goodsName" :label="$t('mall_order.table.pay_goods_name')" />
        <el-table-column :label="$t('mall_order.table.pay_goods_specifications')">
          <template slot-scope="scope">
            {{ scope.row.specifications.join('-') }}
          </template>
        </el-table-column>
        <el-table-column property="onumber" width="100" :label="$t('mall_order.table.pay_goods_number')" />
      </el-table>
      <div slot="footer" class="dialog-footer">
        <el-button @click="payDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" @click="confirmPay">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 发货对话框 -->
    <el-dialog :visible.sync="shipDialogVisible" :title="$t('mall_order.dialog.ship')">
      <el-form ref="shipForm" :model="shipForm" status-icon label-position="left" label-width="100px" style="width: 400px; margin-left:50px;">
        <el-form-item :label="$t('mall_order.form.ship_channel')" prop="shipChannel">
          <el-select v-model="shipForm.shipChannel" :placeholder="$t('mall_order.placeholder.ship_channel')">
            <el-option v-for="item in channels" :key="item.code" :label="item.name" :value="item.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('mall_order.form.ship_sn')" prop="shipSn">
          <el-input v-model="shipForm.shipSn" />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="shipDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" @click="confirmShip">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 批量发货对话框 -->
    <el-dialog :visible.sync="batchShipDialogVisible" :title="$t('mall_order.dialog.batch_ship')" width="640px">
      <div class="dialog-tip">{{ $t('mall_order.message.batch_ship_tip') }}</div>
      <el-input v-model="batchShipText" type="textarea" :rows="10" :placeholder="$t('mall_order.message.batch_ship_tip')" />
      <div v-if="batchShipErrors.length > 0" class="dialog-error">
        <div v-for="(err, idx) in batchShipErrors" :key="idx">{{ err }}</div>
      </div>
      <div v-else-if="batchShipText.trim() !== ''" class="dialog-preview">
        {{ $t('mall_order.message.batch_ship_preview', { count: batchShipItems.length }) }}
      </div>
      <div slot="footer" class="dialog-footer">
        <el-button @click="batchShipDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" :loading="batchShipSubmitting" :disabled="batchShipItems.length === 0 || batchShipErrors.length > 0" @click="confirmBatchShip">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 订单备注对话框 -->
    <el-dialog :visible.sync="remarkDialogVisible" :title="$t('mall_order.dialog.remark')" width="480px">
      <div class="dialog-tip">{{ $t('mall_order.message.remark_tip') }}</div>
      <el-input v-model="remarkForm.remark" type="textarea" :rows="4" maxlength="255" show-word-limit :placeholder="$t('mall_order.form.remark_content')" />
      <div slot="footer" class="dialog-footer">
        <el-button @click="remarkDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" :loading="remarkSubmitting" @click="confirmRemark">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 退款对话框 -->
    <el-dialog :visible.sync="refundDialogVisible" :title="$t('mall_order.dialog.refund')">
      <el-form ref="refundForm" :model="refundForm" status-icon label-position="left" label-width="100px" style="width: 400px; margin-left:50px;">
        <el-form-item :label="$t('mall_order.form.refund_money')" prop="refundMoney">
          <el-input v-model="refundForm.refundMoney" :disabled="true" />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button @click="refundDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
        <el-button type="primary" @click="confirmRefund">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>

    <!-- 对账查询对话框 -->
    <el-dialog :visible.sync="reconciliationDialogVisible" :title="$t('mall_order.dialog.reconciliation')" width="800">
      <div style="margin-bottom: 10px; color: #e6a23c;">{{ $t('mall_order.message.reconciliation_tip') }}</div>
      <el-table v-loading="reconciliationLoading" :data="reconciliationList" border fit highlight-current-row>
        <el-table-column align="center" :label="$t('mall_order.table.order_sn')" prop="orderSn" />
        <el-table-column align="center" :label="$t('mall_order.table.order_status')" prop="orderStatus">
          <template slot-scope="scope">
            <el-tag>{{ scope.row.orderStatus | orderStatusFilter }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column align="center" :label="$t('mall_order.table.actual_price')" prop="actualPrice" />
        <el-table-column align="center" :label="$t('mall_order.table.pay_id')" prop="payId" />
        <el-table-column align="center" :label="$t('mall_order.table.pay_time')" prop="payTime" />
      </el-table>
      <span slot="footer" class="dialog-footer">
        <el-button @click="reconciliationDialogVisible = false">{{ $t('app.button.cancel') }}</el-button>
      </span>
    </el-dialog>

  </div>
</template>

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

.order-tabs {
  flex-shrink: 0;
  ::v-deep .el-tabs__header {
    margin-bottom: 10px;
  }
}

.el-table--medium th, .el-table--medium td {
    padding: 3px 0;
}

.el-input-number--medium {
  width: 100%;
}

.oper .el-button--mini {
  padding: 7px 4px;
  width: 40px;
  font-size: 10px;
  margin-left: 1px;
}

::v-deep .el-table__expanded-cell {
  padding: 6px 80px;
}

.order-goods {
  display: flex;
  justify-content: space-around;
  justify-items: center;
  align-items:center;
  padding: 6px 0;
}

.name {
  width: 400px;
}

.spec {
  width: 180px;
}

.price {
  width: 120px;
}

.num {
  width: 120px;
}

.dialog-tip {
  color: #909399;
  font-size: 13px;
  margin-bottom: 10px;
  line-height: 1.5;
}

.dialog-error {
  margin-top: 10px;
  color: #f56c6c;
  font-size: 13px;
  line-height: 1.6;
  max-height: 120px;
  overflow-y: auto;
}

.dialog-preview {
  margin-top: 10px;
  color: #67c23a;
  font-size: 13px;
}
</style>

<script>
import { detailOrder, listOrder, listChannel, listReconciliation, refundOrder, payOrder, deleteOrder, shipOrder, batchShipOrder, remarkOrder } from '@/api/order'
import { parseBatchShipLines } from '@/utils/orderBatch'
import { ORDER_TABS, statusesToTabName, tabStatuses } from '@/utils/orderStatusTab'
import { fetchAllPages, exportRowsToExcel } from '@/utils/exportExcel'
import Pagination from '@/components/Pagination' // Secondary package based on el-pagination
import RightToolbar from '@/components/RightToolbar'

const statusMap = {
  101: '未付款',
  102: '用户取消',
  103: '系统取消',
  201: '已付款',
  202: '申请退款',
  203: '已退款',
  301: '已发货',
  401: '用户收货',
  402: '系统收货'
}

const DELETABLE_STATUS = ['102', '103', '203', '401', '402']

export default {
  name: 'Order',
  components: { Pagination, RightToolbar },
  filters: {
    orderStatusFilter(status) {
      return statusMap[status]
    }
  },
  data() {
    return {
      list: [],
      total: 0,
      listLoading: true,
      showSearch: true,
      columnKey: 'admin:order:list',
      columns: [
        { key: 'orderSn', labelKey: 'mall_order.table.order_sn', visible: true },
        { key: 'avatar', labelKey: 'mall_order.table.avatar', visible: true },
        { key: 'userName', labelKey: 'mall_order.table.user_name', visible: true },
        { key: 'addTime', labelKey: 'mall_order.table.add_time', visible: true },
        { key: 'orderStatus', labelKey: 'mall_order.table.order_status', visible: true },
        { key: 'orderPrice', labelKey: 'mall_order.table.order_price', visible: true },
        { key: 'actualPrice', labelKey: 'mall_order.table.actual_price', visible: true },
        { key: 'payTime', labelKey: 'mall_order.table.pay_time', visible: true },
        { key: 'consignee', labelKey: 'mall_order.table.consignee', visible: true },
        { key: 'mobile', labelKey: 'mall_order.table.mobile', visible: true },
        { key: 'shipSn', labelKey: 'mall_order.table.ship_sn', visible: true },
        { key: 'shipChannel', labelKey: 'mall_order.table.ship_channel', visible: true },
        { key: 'adminRemark', labelKey: 'mall_order.table.admin_remark', visible: true }
      ],
      activeTab: 'all',
      orderTabs: ORDER_TABS,
      listQuery: {
        page: 1,
        limit: 20,
        nickname: undefined,
        consignee: undefined,
        orderSn: undefined,
        userId: undefined,
        mobile: undefined,
        payId: undefined,
        timeArray: [],
        orderStatusArray: [],
        sort: 'add_time',
        order: 'desc'
      },
      pickerOptions: {
        shortcuts: [{
          text: '最近一周',
          onClick(picker) {
            const end = new Date()
            const start = new Date()
            start.setTime(start.getTime() - 3600 * 1000 * 24 * 7)
            picker.$emit('pick', [start, end])
          }
        }, {
          text: '最近一个月',
          onClick(picker) {
            const end = new Date()
            const start = new Date()
            start.setTime(start.getTime() - 3600 * 1000 * 24 * 30)
            picker.$emit('pick', [start, end])
          }
        }, {
          text: '最近三个月',
          onClick(picker) {
            const end = new Date()
            const start = new Date()
            start.setTime(start.getTime() - 3600 * 1000 * 24 * 90)
            picker.$emit('pick', [start, end])
          }
        }]
      },
      statusMap,
      orderDialogVisible: false,
      orderDetail: {
        order: {},
        user: {},
        orderGoods: []
      },
      shipForm: {
        orderId: undefined,
        shipChannel: undefined,
        shipSn: undefined
      },
      shipDialogVisible: false,
      batchShipDialogVisible: false,
      batchShipText: '',
      batchShipSubmitting: false,
      remarkDialogVisible: false,
      remarkSubmitting: false,
      remarkForm: {
        orderId: undefined,
        remark: ''
      },
      payForm: {
        orderId: undefined,
        orderSn: '',
        oldMoney: 0,
        newMoney: 0,
        goodsList: []
      },
      payDialogVisible: false,
      refundForm: {
        orderId: undefined,
        refundMoney: undefined
      },
      refundDialogVisible: false,
      reconciliationDialogVisible: false,
      reconciliationLoading: false,
      reconciliationList: [],
      downloadLoading: false,
      channels: []
    }
  },
  computed: {
    batchShipParsed() {
      return parseBatchShipLines(this.batchShipText)
    },
    batchShipItems() {
      return this.batchShipParsed.items
    },
    batchShipErrors() {
      return this.batchShipText.trim() === '' ? [] : this.batchShipParsed.errors
    }
  },
  created() {
    const query = this.$route.query || {}
    if (query.orderStatus) {
      const statuses = String(query.orderStatus).split(',').map(item => item.trim()).filter(item => item !== '')
      this.listQuery.orderStatusArray = statuses
      this.activeTab = statusesToTabName(statuses)
    }
    this.getList()
    this.getChannel()
    if (query.reconciliation === '1') {
      this.handleReconciliation()
    }
  },
  methods: {
    handleColumnsChange() {
      this.$nextTick(() => {
        if (this.$refs.orderTable) {
          this.$refs.orderTable.doLayout()
        }
      })
    },
    handleTabClick(tab) {
      const tabName = (tab && tab.name) || this.activeTab
      this.activeTab = tabName
      this.listQuery.orderStatusArray = tabStatuses(tabName)
      this.listQuery.page = 1
      this.getList()
    },
    canPay(row) {
      return String(row.orderStatus) === '101'
    },
    canShip(row) {
      return String(row.orderStatus) === '201'
    },
    canRefund(row) {
      return String(row.orderStatus) === '202'
    },
    canDelete(row) {
      return DELETABLE_STATUS.indexOf(String(row.orderStatus)) >= 0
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
      if (this.listQuery.timeArray && this.listQuery.timeArray.length === 2) {
        this.listQuery.start = this.listQuery.timeArray[0]
        this.listQuery.end = this.listQuery.timeArray[1]
      } else {
        this.listQuery.start = null
        this.listQuery.end = null
      }
      if (this.listQuery.orderId) {
        detailOrder(this.listQuery.orderId).then(response => {
          this.list = []
          if (response.data.data.order) {
            this.list.push(response.data.data.order)
            this.total = 1
            this.listLoading = false
          }
        }).catch(() => {
          this.list = []
          this.total = 0
          this.listLoading = false
        })
      } else {
        listOrder(this.listQuery).then(response => {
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
    getChannel() {
      listChannel().then(response => {
        this.channels = response.data.data
      }).catch(() => {})
    },
    handleFilter() {
      this.listQuery.page = 1
      this.getList()
    },
    handleDetail(row) {
      detailOrder(row.id).then(response => {
        this.orderDetail = response.data.data
      })
      this.orderDialogVisible = true
    },
    handlePay(row) {
      this.payForm.orderId = row.id
      this.payForm.orderSn = row.orderSn
      this.payForm.oldMoney = row.actualPrice
      this.payForm.newMoney = row.actualPrice
      this.payForm.goodsList = row.goodsVoList
      this.payForm.goodsList.forEach(element => {
        element.onumber = element.number
      })
      this.payDialogVisible = true
    },
    confirmPay() {
      if (this.payForm.oldMoney !== this.payForm.newMoney) {
        const diff = this.payForm.newMoney - this.payForm.oldMoney
        this.$confirm('差额 ' + diff + '元， 是否确认提交')
          .then(_ => {
            this.confirmPay2()
          })
          .catch(_ => {})
      } else {
        this.confirmPay2()
      }
    },
    confirmPay2() {
      payOrder(this.payForm).then(response => {
        this.$notify.success({
          title: this.$t('app.message.success'),
          message: '订单收款操作成功'
        })
        this.getList()
      }).catch(response => {
        this.$notify.error({
          title: this.$t('app.message.fail'),
          message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
        })
      }).finally(() => {
        this.payDialogVisible = false
      })
    },
    handleShip(row) {
      this.shipForm.orderId = row.id
      this.shipForm.shipChannel = row.shipChannel
      this.shipForm.shipSn = row.shipSn

      this.shipDialogVisible = true
      this.$nextTick(() => {
        this.$refs['shipForm'].clearValidate()
      })
    },
    confirmShip() {
      this.$refs['shipForm'].validate((valid) => {
        if (valid) {
          shipOrder(this.shipForm).then(response => {
            this.shipDialogVisible = false
            this.$notify.success({
              title: this.$t('app.message.success'),
              message: '确认发货成功'
            })
            this.getList()
          }).catch(response => {
            this.$notify.error({
              title: this.$t('app.message.fail'),
              message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
            })
          })
        }
      })
    },
    handleBatchShipOpen() {
      this.batchShipText = ''
      this.batchShipDialogVisible = true
    },
    confirmBatchShip() {
      if (this.batchShipErrors.length > 0 || this.batchShipItems.length === 0) {
        return
      }
      this.batchShipSubmitting = true
      batchShipOrder({ items: this.batchShipItems }).then(response => {
        const count = (response.data && response.data.data) || this.batchShipItems.length
        this.batchShipDialogVisible = false
        this.$notify.success({
          title: this.$t('app.message.success'),
          message: this.$t('mall_order.message.batch_ship_success', { count: count })
        })
        this.getList()
      }).catch(response => {
        this.$notify.error({
          title: this.$t('app.message.fail'),
          message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
        })
      }).finally(() => {
        this.batchShipSubmitting = false
      })
    },
    handleRemark(row) {
      this.remarkForm = {
        orderId: row.id,
        remark: row.adminRemark || ''
      }
      this.remarkDialogVisible = true
    },
    confirmRemark() {
      const remark = (this.remarkForm.remark || '').trim()
      this.remarkSubmitting = true
      remarkOrder({ orderId: this.remarkForm.orderId, remark: remark }).then(() => {
        this.remarkDialogVisible = false
        this.$notify.success({
          title: this.$t('app.message.success'),
          message: remark === '' ? this.$t('mall_order.message.remark_cleared') : this.$t('mall_order.message.remark_saved')
        })
        this.getList()
      }).catch(response => {
        this.$notify.error({
          title: this.$t('app.message.fail'),
          message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
        })
      }).finally(() => {
        this.remarkSubmitting = false
      })
    },
    handleDelete(row) {
      deleteOrder({ orderId: row.id }).then(response => {
        this.$notify.success({
          title: this.$t('app.message.success'),
          message: '订单删除成功'
        })
        this.getList()
      }).catch(response => {
        this.$notify.error({
          title: this.$t('app.message.fail'),
          message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
        })
      })
    },
    handleRefund(row) {
      this.refundForm.orderId = row.id
      this.refundForm.refundMoney = row.actualPrice

      this.refundDialogVisible = true
      this.$nextTick(() => {
        this.$refs['refundForm'].clearValidate()
      })
    },
    confirmRefund() {
      this.$refs['refundForm'].validate((valid) => {
        if (valid) {
          refundOrder(this.refundForm).then(response => {
            this.refundDialogVisible = false
            this.$notify.success({
              title: this.$t('app.message.success'),
              message: '确认退款成功'
            })
            this.getList()
          }).catch(response => {
            this.$notify.error({
              title: this.$t('app.message.fail'),
              message: (response && response.data && response.data.errmsg) || this.$t('app.message.fail')
            })
          })
        }
      })
    },
    handleDownload() {
      this.downloadLoading = true
      const filters = this.buildListParams(this.listQuery)
      const sourcePromise = this.listQuery.orderId
        ? detailOrder(this.listQuery.orderId).then(res => {
          const order = res.data.data && res.data.data.order
          return { rows: order ? [order] : [], total: order ? 1 : 0, truncated: false }
        })
        : fetchAllPages(({ page, limit }) => {
          return listOrder(Object.assign({}, filters, { page, limit })).then(res => res.data.data)
        })
      sourcePromise.then(result => {
        if (result.rows.length === 0) {
          this.$message.warning(this.$t('app.message.export_empty'))
          return
        }
        return import('@/vendor/Export2Excel').then(excel => {
          const tHeader = ['订单ID', '订单编号', '用户ID', '订单状态', '收货人', '收货联系电话', '收货地址', '实付金额', '支付交易号', '管理员备注', '下单时间']
          const filterVal = ['id', 'orderSn', 'userId', 'orderStatus', 'consignee', 'mobile', 'address', 'actualPrice', 'payId', 'adminRemark', 'addTime']
          const rows = result.rows.map(row => Object.assign({}, row, {
            orderStatus: statusMap[row.orderStatus] || row.orderStatus
          }))
          exportRowsToExcel(excel, tHeader, rows, filterVal, '订单信息')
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
    handleReconciliation() {
      this.reconciliationLoading = true
      this.reconciliationDialogVisible = true
      listReconciliation().then(response => {
        this.reconciliationList = response.data.data.list
        this.reconciliationLoading = false
      }).catch(() => {
        this.reconciliationList = []
        this.reconciliationLoading = false
      })
    },
    printOrder() {
      this.$print(this.$refs.print)
      this.orderDialogVisible = false
    }
  }
}
</script>
