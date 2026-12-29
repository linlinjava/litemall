/**
 * 订单批量发货文本解析：
 * 每行一条，格式「订单编号,物流公司编码,物流单号」（逗号支持中英文或制表符分隔）。
 * 返回解析结果与逐行错误信息，便于界面直接提示。
 */
export function parseBatchShipLines(text) {
  const items = []
  const errors = []
  const seen = {}
  const lines = String(text || '').split(/\r?\n/)
  lines.forEach((raw, index) => {
    const line = raw.trim()
    if (!line) {
      return
    }
    const parts = line.split(/[,，\t]/).map(part => part.trim())
    if (parts.length < 3) {
      errors.push('第 ' + (index + 1) + ' 行格式不正确，应为：订单编号,物流公司编码,物流单号')
      return
    }
    const orderSn = parts[0]
    const shipChannel = parts[1]
    const shipSn = parts.slice(2).join('')
    if (!orderSn || !shipChannel || !shipSn) {
      errors.push('第 ' + (index + 1) + ' 行存在空字段')
      return
    }
    if (shipChannel.length > 63 || shipSn.length > 63) {
      errors.push('第 ' + (index + 1) + ' 行：物流公司编码或物流单号超过 63 个字符')
      return
    }
    if (seen[orderSn]) {
      errors.push('第 ' + (index + 1) + ' 行：订单编号重复 ' + orderSn)
      return
    }
    seen[orderSn] = true
    items.push({ orderSn, shipChannel, shipSn })
  })
  if (items.length === 0 && errors.length === 0) {
    errors.push('请至少输入一行发货信息')
  }
  return { items, errors }
}
