import axios from 'axios'
import { Message, MessageBox } from 'element-ui'
import store from '@/store'
import { getToken } from '@/utils/auth'

axios.defaults.withCredentials = true

const DEFAULT_TIMEOUT = 15000
const pendingRequestKeys = []
let alertShowing = false

const ERRNO_MESSAGES = {
  502: '系统内部错误，请联系管理员维护',
  503: '请求业务目前未支持',
  504: '更新数据已经失效，请刷新页面重新操作',
  505: '更新失败，请再尝试一次',
  506: '没有操作权限，请联系管理员授权'
}

function isMutatingMethod(method) {
  return ['post', 'put', 'delete', 'patch'].indexOf(method) >= 0
}

function buildRequestKey(config) {
  const method = (config.method || 'get').toLowerCase()
  let data = ''
  try {
    data = typeof config.data === 'string' ? config.data : JSON.stringify(config.data || '')
  } catch (e) {
    data = ''
  }
  return method + '|' + config.url + '|' + JSON.stringify(config.params || {}) + '|' + data
}

function releasePending(config) {
  if (config && config.__pendingKey) {
    const index = pendingRequestKeys.indexOf(config.__pendingKey)
    if (index >= 0) {
      pendingRequestKeys.splice(index, 1)
    }
    config.__pendingKey = undefined
  }
}

function showAlertOnce(message) {
  if (alertShowing) {
    return
  }
  alertShowing = true
  MessageBox.alert(message, '错误', {
    confirmButtonText: '确定',
    type: 'error'
  }).then(() => {
    alertShowing = false
  }).catch(() => {
    alertShowing = false
  })
}

// create an axios instance
const service = axios.create({
  baseURL: process.env.VUE_APP_BASE_API, // api 的 base_url
  timeout: DEFAULT_TIMEOUT // 默认 15 秒，单次请求可通过 config.timeout 覆盖
})

// request interceptor
service.interceptors.request.use(
  config => {
    if (store.getters.token) {
      // 让每个请求携带token-- ['X-Litemall-Admin-Token']为自定义key 请根据实际情况自行修改
      config.headers['X-Litemall-Admin-Token'] = getToken()
    }
    const method = (config.method || 'get').toLowerCase()
    if (isMutatingMethod(method)) {
      const key = buildRequestKey(config)
      if (pendingRequestKeys.indexOf(key) >= 0) {
        // 弱网/连点场景：同一写请求在途时拦截重复提交，交由调用方按业务错误提示
        const error = new Error('duplicate request blocked')
        error.silent = true
        error.data = { errmsg: '操作正在处理中，请勿重复提交' }
        return Promise.reject(error)
      }
      pendingRequestKeys.push(key)
      config.__pendingKey = key
    }
    return config
  },
  error => {
    return Promise.reject(error)
  }
)

// response interceptor
service.interceptors.response.use(
  response => {
    releasePending(response.config)
    const res = response.data

    if (res.errno === 501) {
      showAlertOnce('系统未登录，请重新登录')
      store.dispatch('FedLogOut').then(() => {
        location.reload()
      })
      return Promise.reject('error')
    }
    if (ERRNO_MESSAGES[res.errno]) {
      showAlertOnce(ERRNO_MESSAGES[res.errno])
      return Promise.reject('error')
    }
    if (res.errno !== 0) {
      // 非5xx的错误属于业务错误，留给具体页面处理
      return Promise.reject(response)
    }
    return response
  },
  error => {
    if (error && error.config) {
      releasePending(error.config)
    }
    if (error && error.silent) {
      return Promise.reject(error)
    }
    if (error && typeof error.message === 'string' && error.message.indexOf('timeout of') >= 0) {
      Message({
        message: '请求超时，请稍后重试',
        type: 'error',
        duration: 5 * 1000
      })
      return Promise.reject(error)
    }
    Message({
      message: (error && error.response && error.response.data && error.response.data.errmsg) || '登录连接超时（后台不能连接，请联系系统管理员）',
      type: 'error',
      duration: 5 * 1000
    })
    return Promise.reject(error)
  }
)

export { buildRequestKey }
export default service
