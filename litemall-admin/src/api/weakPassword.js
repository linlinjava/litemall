import request from '@/utils/request'

export function listWeakPassword(query) {
  return request({
    url: '/weakPassword/list',
    method: 'get',
    params: query
  })
}

export function readWeakPassword(query) {
  return request({
    url: '/weakPassword/read',
    method: 'get',
    params: query
  })
}

export function createWeakPassword(data) {
  return request({
    url: '/weakPassword/create',
    method: 'post',
    data
  })
}

export function updateWeakPassword(data) {
  return request({
    url: '/weakPassword/update',
    method: 'post',
    data
  })
}

export function deleteWeakPassword(data) {
  return request({
    url: '/weakPassword/delete',
    method: 'post',
    data
  })
}

export function batchCreateWeakPassword(data) {
  return request({
    url: '/weakPassword/batchCreate',
    method: 'post',
    data
  })
}

export function checkWeakPassword(data) {
  return request({
    url: '/weakPassword/check',
    method: 'post',
    data
  })
}
