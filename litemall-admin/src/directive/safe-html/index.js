import safeHtml from './safe-html'

const install = function(Vue) {
  Vue.directive('safe-html', safeHtml)
}

if (window.Vue) {
  window['safe-html'] = safeHtml
  Vue.use(install); // eslint-disable-line
}

safeHtml.install = install
export default safeHtml
