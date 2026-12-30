<template>
  <div class="right-tool-bar">
    <el-tooltip effect="dark" :content="showSearch ? $t('app.toolbar.hide_search') : $t('app.toolbar.show_search')" placement="top">
      <el-button size="mini" circle icon="el-icon-search" @click="handleToggleSearch" />
    </el-tooltip>
    <el-tooltip effect="dark" :content="$t('app.toolbar.refresh')" placement="top">
      <el-button size="mini" circle icon="el-icon-refresh" @click="handleRefresh" />
    </el-tooltip>
    <el-tooltip v-if="columns && columns.length > 0" effect="dark" :content="$t('app.toolbar.hide_column')" placement="top">
      <el-badge :value="hiddenKeys.length" :hidden="hiddenKeys.length === 0" type="primary" class="column-badge">
        <el-button size="mini" circle icon="el-icon-menu" @click="dialogVisible = true" />
      </el-badge>
    </el-tooltip>

    <el-dialog :title="$t('app.toolbar.hide_column')" :visible.sync="dialogVisible" append-to-body center width="560px">
      <div class="transfer-wrapper">
        <el-transfer
          v-model="hiddenKeys"
          :data="transferData"
          :titles="[$t('app.toolbar.show_column'), $t('app.toolbar.hide_column')]"
          @change="handleHiddenChange"
        />
      </div>
      <div slot="footer" class="dialog-footer">
        <el-button @click="handleReset">{{ $t('app.toolbar.reset_column') }}</el-button>
        <el-button type="primary" @click="dialogVisible = false">{{ $t('app.button.confirm') }}</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import { applyHiddenColumns, loadColumnConfig, saveColumnConfig } from '@/utils/columnConfig'

export default {
  name: 'RightToolbar',
  props: {
    showSearch: {
      type: Boolean,
      default: true
    },
    columnKey: {
      type: String,
      default: ''
    },
    // 列定义：{ key, labelKey, visible }，组件通过修改 visible 控制列显隐
    columns: {
      type: Array,
      default() {
        return []
      }
    }
  },
  data() {
    return {
      hiddenKeys: [],
      dialogVisible: false
    }
  },
  computed: {
    transferData() {
      return this.columns.map(col => ({
        key: col.key,
        label: this.$t(col.labelKey)
      }))
    }
  },
  created() {
    const config = loadColumnConfig(this.columnKey)
    if (!config) {
      // 无持久化配置时以列定义中的 visible 初始值推导隐藏列
      const initiallyHidden = this.columns.filter(col => col.visible === false).map(col => col.key)
      this.hiddenKeys = applyHiddenColumns(this.columns, initiallyHidden)
      return
    }
    this.hiddenKeys = applyHiddenColumns(this.columns, config.hidden)
    if (config.search !== this.showSearch) {
      this.$emit('update:showSearch', config.search)
    }
  },
  methods: {
    handleToggleSearch() {
      const next = !this.showSearch
      this.$emit('update:showSearch', next)
      this.persist(next)
    },
    handleRefresh() {
      this.$emit('queryTable')
    },
    handleHiddenChange(value) {
      this.hiddenKeys = applyHiddenColumns(this.columns, value)
      this.persist(this.showSearch)
      this.$emit('columns-change', this.hiddenKeys.slice())
    },
    handleReset() {
      this.hiddenKeys = applyHiddenColumns(this.columns, [])
      this.persist(this.showSearch)
      this.$emit('columns-change', [])
    },
    persist(search) {
      saveColumnConfig(this.columnKey, { search: search, hidden: this.hiddenKeys })
    }
  }
}
</script>

<style lang="scss" scoped>
.right-tool-bar {
  display: inline-flex;
  align-items: center;
  .column-badge {
    margin-left: 10px;
    margin-right: 10px;
  }
}
.transfer-wrapper {
  text-align: center;
  // 双面板并排：穿梭框默认按钮横向排列且左右内边距较大，总宽超过弹窗内容宽时
  // 右侧“隐藏列”面板会折行到左侧面板下方，改用弹性布局并收窄按钮间距。
  ::v-deep .el-transfer {
    display: flex;
    align-items: center;
    justify-content: center;
    text-align: left;
  }
  ::v-deep .el-transfer__buttons {
    flex-shrink: 0;
    padding: 0 16px;
  }
  ::v-deep .el-transfer__button {
    display: block;
    margin: 0 auto 10px;
  }
  ::v-deep .el-transfer__button:last-child {
    margin-bottom: 0;
  }
}
</style>
