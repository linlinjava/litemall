/**
 * 导出工具：分页拉取筛选结果全集，避免只能导出当前页。
 */

/**
 * 按页拉取全部数据。
 *
 * @param {Function} fetchPage 接收 { page, limit }，返回 Promise<{ list, total }>
 * @param {Object} options { limit 默认 100，max 默认 10000 }
 * @returns {Promise<{ rows: Array, total: number, truncated: boolean }>}
 */
export async function fetchAllPages(fetchPage, options = {}) {
  const limit = options.limit || 100
  const max = options.max || 10000
  const rows = []
  let page = 1
  let total = 0
  let guard = 0
  while (rows.length < max && guard < 500) {
    guard += 1
    const result = await fetchPage({ page, limit })
    const list = (result && result.list) || []
    total = (result && typeof result.total === 'number') ? result.total : rows.length + list.length
    rows.push.apply(rows, list)
    if (list.length === 0 || list.length < limit || rows.length >= total) {
      break
    }
    page += 1
  }
  const truncated = rows.length >= max && rows.length < total && total > max
  return { rows: rows.slice(0, max), total, truncated }
}

/**
 * 把行数据映射为导出列并写出 xlsx。
 *
 * @param {Function} excel Export2Excel 模块
 * @param {Array} tHeader 表头
 * @param {Array} rows 行数据
 * @param {Array} filterVal 取值字段
 * @param {String} filename 文件名（不带扩展名）
 */
export function exportRowsToExcel(excel, tHeader, rows, filterVal, filename) {
  const data = rows.map(row => filterVal.map(field => {
    const value = row[field]
    return value === undefined || value === null ? '' : value
  }))
  excel.export_json_to_excel({
    header: tHeader,
    data,
    filename
  })
}
