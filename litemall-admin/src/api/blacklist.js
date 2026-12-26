import request from '@/utils/request'

export function listBlacklist(query) {
  return request({
    url: '/blacklist/list',
    method: 'get',
    params: query
  })
}

export function readBlacklist(query) {
  return request({
    url: '/blacklist/read',
    method: 'get',
    params: query
  })
}

export function createBlacklist(data) {
  return request({
    url: '/blacklist/create',
    method: 'post',
    data
  })
}

export function updateBlacklist(data) {
  return request({
    url: '/blacklist/update',
    method: 'post',
    data
  })
}

export function releaseBlacklist(data) {
  return request({
    url: '/blacklist/release',
    method: 'post',
    data
  })
}

export function deleteBlacklist(data) {
  return request({
    url: '/blacklist/delete',
    method: 'post',
    data
  })
}
