<template>
  <div class="dashboard-editor-container">

    <el-row :gutter="40" class="panel-group">
      <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
        <div class="card-panel" @click="handleCardClick('/user/user')">
          <div class="card-panel-icon-wrapper icon-people">
            <svg-icon icon-class="peoples" class-name="card-panel-icon" />
          </div>
          <div class="card-panel-description">
            <div class="card-panel-text">{{ $t('dashboard.section.user_total') }}</div>
            <count-to :start-val="0" :end-val="userTotal" :duration="2600" class="card-panel-num" />
          </div>
        </div>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
        <div class="card-panel" @click="handleCardClick('/goods/list')">
          <div class="card-panel-icon-wrapper icon-message">
            <svg-icon icon-class="message" class-name="card-panel-icon" />
          </div>
          <div class="card-panel-description">
            <div class="card-panel-text">{{ $t('dashboard.section.goods_total') }}</div>
            <count-to :start-val="0" :end-val="goodsTotal" :duration="3000" class="card-panel-num" />
          </div>
        </div>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
        <div class="card-panel" @click="handleCardClick('/goods/list')">
          <div class="card-panel-icon-wrapper icon-money">
            <svg-icon icon-class="message" class-name="card-panel-icon" />
          </div>
          <div class="card-panel-description">
            <div class="card-panel-text">{{ $t('dashboard.section.product_total') }}</div>
            <count-to :start-val="0" :end-val="productTotal" :duration="3200" class="card-panel-num" />
          </div>
        </div>
      </el-col>
      <el-col :xs="12" :sm="12" :lg="6" class="card-panel-col">
        <div class="card-panel" @click="handleCardClick('/mall/order')">
          <div class="card-panel-icon-wrapper icon-shoppingCard">
            <svg-icon icon-class="money" class-name="card-panel-icon" />
          </div>
          <div class="card-panel-description">
            <div class="card-panel-text">{{ $t('dashboard.section.order_total') }}</div>
            <count-to :start-val="0" :end-val="orderTotal" :duration="3600" class="card-panel-num" />
          </div>
        </div>
      </el-col>
    </el-row>

    <div class="todo-wrapper">
      <div class="section-title">{{ $t('dashboard.todo.title') }}</div>
      <el-row :gutter="20">
        <el-col v-for="item in todoItems" :key="item.key" :xs="12" :sm="6">
          <div class="todo-item" :class="'todo-' + item.key" @click="goTodo(item)">
            <div class="todo-count">{{ todo[item.key] || 0 }}</div>
            <div class="todo-label">{{ $t(item.label) }}</div>
            <div class="todo-link">{{ $t('dashboard.todo.view') }} &gt;</div>
          </div>
        </el-col>
      </el-row>
    </div>

    <div class="chart-wrapper">
      <div class="section-title">{{ $t('dashboard.trend.title') }}</div>
      <ve-line :extend="chartExtend" :data="chartData" :settings="chartSettings" height="320px" />
    </div>
  </div>
</template>

<script>
import { info } from '@/api/dashboard'
import { statOrder } from '@/api/stat'
import CountTo from 'vue-count-to'
import VeLine from 'v-charts/lib/line'

function formatDateTime(date) {
  const pad = n => (n < 10 ? '0' + n : '' + n)
  return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate()) +
    ' ' + pad(date.getHours()) + ':' + pad(date.getMinutes()) + ':' + pad(date.getSeconds())
}

export default {
  name: 'Dashboard',
  components: {
    CountTo,
    VeLine
  },
  data() {
    return {
      userTotal: 0,
      goodsTotal: 0,
      productTotal: 0,
      orderTotal: 0,
      todo: {
        pendingShip: 0,
        pendingAftersale: 0,
        pendingFeedback: 0,
        reconciliation: 0
      },
      todoItems: [
        { key: 'pendingShip', label: 'dashboard.todo.pending_ship', path: '/mall/order', query: { orderStatus: '201' }},
        { key: 'pendingAftersale', label: 'dashboard.todo.pending_aftersale', path: '/mall/aftersale', query: { tab: 'uncheck' }},
        { key: 'pendingFeedback', label: 'dashboard.todo.pending_feedback', path: '/user/feedback', query: {}},
        { key: 'reconciliation', label: 'dashboard.todo.reconciliation', path: '/mall/order', query: { reconciliation: '1' }}
      ],
      chartData: {
        columns: ['day', 'orders', 'customers', 'amount', 'pcr'],
        rows: []
      },
      chartSettings: {},
      chartExtend: {}
    }
  },
  created() {
    this.fetchSummary()
    this.fetchTrend()
  },
  methods: {
    fetchSummary() {
      info().then(response => {
        const data = response.data.data || {}
        this.userTotal = data.userTotal || 0
        this.goodsTotal = data.goodsTotal || 0
        this.productTotal = data.productTotal || 0
        this.orderTotal = data.orderTotal || 0
        this.todo = Object.assign({}, this.todo, data.todo || {})
      }).catch(() => {})
    },
    fetchTrend() {
      const end = new Date()
      const start = new Date()
      start.setDate(start.getDate() - 29)
      start.setHours(0, 0, 0, 0)
      statOrder({
        start: formatDateTime(start),
        end: formatDateTime(end)
      }).then(response => {
        const data = response.data.data || {}
        this.chartData = {
          columns: data.columns || ['day', 'orders', 'customers', 'amount', 'pcr'],
          rows: data.rows || []
        }
        this.chartSettings = {
          labelMap: {
            orders: this.$t('dashboard.trend.orders'),
            customers: this.$t('dashboard.trend.customers'),
            amount: this.$t('dashboard.trend.amount'),
            pcr: this.$t('dashboard.trend.pcr')
          }
        }
        this.chartExtend = {
          xAxis: { boundaryGap: true }
        }
      }).catch(() => {
        this.$message.warning(this.$t('dashboard.trend.load_failed'))
      })
    },
    handleCardClick(path) {
      this.$router.push({ path: path })
    },
    goTodo(item) {
      this.$router.push({ path: item.path, query: item.query })
    }
  }
}
</script>

<style rel="stylesheet/scss" lang="scss" scoped>
.dashboard-editor-container {
  height: 100%;
  overflow-y: auto;
  padding: 32px;
  background-color: rgb(240, 242, 245);
  .chart-wrapper {
    background: #fff;
    padding: 16px 16px 0;
    margin-bottom: 32px;
  }
}

.section-title {
  font-size: 16px;
  color: rgba(0, 0, 0, 0.65);
  margin-bottom: 16px;
}

.todo-wrapper {
  background: #fff;
  padding: 16px 16px 24px;
  margin-bottom: 32px;

  .todo-item {
    cursor: pointer;
    padding: 16px;
    border-radius: 6px;
    background: #f8f9fb;
    text-align: center;
    transition: box-shadow 0.2s;
    &:hover {
      box-shadow: 0 2px 12px rgba(0, 0, 0, 0.08);
    }
    .todo-count {
      font-size: 28px;
      font-weight: bold;
      color: #303133;
    }
    .todo-label {
      font-size: 14px;
      color: #606266;
      margin: 8px 0 4px;
    }
    .todo-link {
      font-size: 12px;
      color: #409eff;
    }
  }
  .todo-pendingShip .todo-count {
    color: #e6a23c;
  }
  .todo-pendingAftersale .todo-count {
    color: #f56c6c;
  }
  .todo-pendingFeedback .todo-count {
    color: #36a3f7;
  }
  .todo-reconciliation .todo-count {
    color: #67c23a;
  }
}

.panel-group {
  margin-top: 18px;

  .card-panel-col{
    margin-bottom: 32px;
  }
  .card-panel {
    height: 108px;
    cursor: pointer;
    font-size: 12px;
    position: relative;
    overflow: hidden;
    color: #666;
    background: #fff;
    box-shadow: 4px 4px 40px rgba(0, 0, 0, .05);
    border-color: rgba(0, 0, 0, .05);
    &:hover {
      .card-panel-icon-wrapper {
        color: #fff;
      }
      .icon-people {
         background: #40c9c6;
      }
      .icon-message {
        background: #36a3f7;
      }
      .icon-money {
        background: #f4516c;
      }
      .icon-shoppingCard {
        background: #34bfa3
      }
    }
    .icon-people {
      color: #40c9c6;
    }
    .icon-message {
      color: #36a3f7;
    }
    .icon-money {
      color: #f4516c;
    }
    .icon-shoppingCard {
      color: #34bfa3
    }
    .card-panel-icon-wrapper {
      float: left;
      margin: 14px 0 0 14px;
      padding: 16px;
      transition: all 0.38s ease-out;
      border-radius: 6px;
    }
    .card-panel-icon {
      float: left;
      font-size: 48px;
    }
    .card-panel-description {
      float: right;
      font-weight: bold;
      margin: 26px;
      margin-left: 0px;
      .card-panel-text {
        line-height: 18px;
        color: rgba(0, 0, 0, 0.45);
        font-size: 16px;
        margin-bottom: 12px;
      }
      .card-panel-num {
        font-size: 20px;
      }
    }
  }
}
</style>
