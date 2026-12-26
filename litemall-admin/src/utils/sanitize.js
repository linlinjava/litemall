import DOMPurify from 'dompurify'

// 富文本统一净化入口。
// 数据库中的商品详情、通知、专题等内容可能包含恶意脚本（存储型 XSS），
// 渲染前必须经过 DOMPurify 过滤：剥离 script、事件处理器、危险协议等，
// 仅保留安全的 HTML 标签与属性（保留富文本排版所需的内联样式与图片）。
DOMPurify.addHook('afterSanitizeAttributes', function(node) {
  // 外链统一新窗口打开，并切断 window.opener 引用，防止反向钓鱼
  if (node.tagName === 'A' && node.getAttribute('href')) {
    node.setAttribute('target', '_blank')
    node.setAttribute('rel', 'noopener noreferrer')
  }
})

export function sanitizeHtml(dirty) {
  if (dirty === null || dirty === undefined) {
    return ''
  }
  // USE_PROFILES.html 只放行 HTML 标签，排除 SVG/MathML，缩小 mXSS 攻击面
  return DOMPurify.sanitize(String(dirty), { USE_PROFILES: { html: true }})
}

export default sanitizeHtml
