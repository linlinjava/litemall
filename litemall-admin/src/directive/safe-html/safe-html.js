import { sanitizeHtml } from '@/utils/sanitize'

// v-safe-html：v-html 的安全替代。
// 绑定值先经 DOMPurify 净化再写入 innerHTML，防止存储型 XSS。
function render(el, value) {
  el.innerHTML = sanitizeHtml(value)
}

export default {
  bind(el, binding) {
    render(el, binding.value)
  },
  update(el, binding) {
    if (binding.value !== binding.oldValue) {
      render(el, binding.value)
    }
  }
}
