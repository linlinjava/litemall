import DOMPurify from 'dompurify'

// 富文本渲染前净化入口（服务端已做白名单净化，此处为前端纵深防御）。
// 剥离 script、事件处理器、危险协议与 SVG/MathML，仅保留安全 HTML 标签。
DOMPurify.addHook('afterSanitizeAttributes', function(node) {
  if (node.tagName === 'A' && node.getAttribute('href')) {
    node.setAttribute('target', '_blank')
    node.setAttribute('rel', 'noopener noreferrer')
  }
})

export function sanitizeHtml(dirty) {
  if (dirty === null || dirty === undefined) {
    return ''
  }
  return DOMPurify.sanitize(String(dirty), { USE_PROFILES: { html: true }})
}

export default sanitizeHtml
