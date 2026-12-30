import request from '@/utils/request'

export function metrics() {
  return request({
    url: '/monitor/metrics',
    method: 'get'
  })
}
