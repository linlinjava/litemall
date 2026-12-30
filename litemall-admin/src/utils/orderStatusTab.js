// 订单列表状态标签页定义
// statuses 为标签对应的 orderStatusArray 取值，空数组表示不按状态过滤（全部）
// 订单状态码：101 未付款、102/103 已取消、201 已付款（待发货）、202/203 退款、
// 301 已发货（待收货）、401/402 已收货（已完成）

export const ORDER_TABS = [
  { name: 'all', labelKey: 'mall_order.tab.all', statuses: [] },
  { name: 'unpaid', labelKey: 'mall_order.tab.unpaid', statuses: ['101'] },
  { name: 'unshipped', labelKey: 'mall_order.tab.unshipped', statuses: ['201'] },
  { name: 'shipped', labelKey: 'mall_order.tab.shipped', statuses: ['301'] },
  { name: 'completed', labelKey: 'mall_order.tab.completed', statuses: ['401', '402'] },
  { name: 'refund', labelKey: 'mall_order.tab.refund', statuses: ['202', '203'] },
  { name: 'canceled', labelKey: 'mall_order.tab.canceled', statuses: ['102', '103'] }
]

export function statusesToTabName(statuses) {
  const normalized = (statuses || []).map(String).filter(item => item !== '').sort()
  if (normalized.length === 0) {
    return 'all'
  }
  const matched = ORDER_TABS.find(tab => tab.statuses.length > 0 &&
    tab.statuses.slice().sort().join(',') === normalized.join(','))
  return matched ? matched.name : ''
}

export function tabStatuses(tabName) {
  const tab = ORDER_TABS.find(item => item.name === tabName)
  return tab ? tab.statuses.slice() : []
}
