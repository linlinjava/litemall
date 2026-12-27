/**
 * 用户相关服务
 */
const util = require('../utils/util.js');
const api = require('../config/api.js');


/**
 * Promise封装wx.checkSession
 */
function checkSession() {
  return new Promise(function(resolve, reject) {
    wx.checkSession({
      success: function() {
        resolve(true);
      },
      fail: function() {
        reject(false);
      }
    })
  });
}

/**
 * Promise封装wx.login
 */
function login() {
  return new Promise(function(resolve, reject) {
    wx.login({
      success: function(res) {
        if (res.code) {
          resolve(res);
        } else {
          reject(res);
        }
      },
      fail: function(err) {
        reject(err);
      }
    });
  });
}

/**
 * 调用微信登录
 */
function loginByWeixin(userInfo) {

  return new Promise(function(resolve, reject) {
    return login().then((res) => {
      //登录远程服务器
      util.request(api.AuthLoginByWeixin, {
        code: res.code,
        userInfo: userInfo
      }, 'POST').then(res => {
        if (res.errno === 0) {
          wx.setStorageSync('token', res.data.token);
          wx.setStorageSync('userInfo', res.data.userInfo);
          // 后端 login_by_weixin 回显的是请求传入的 userInfo，需从 auth/info 拉取真实资料覆盖
          fetchUserInfo().catch(function() {}).then(function() {
            resolve(res);
          });
        } else {
          reject(res);
        }
      }).catch((err) => {
        reject(err);
      });
    }).catch((err) => {
      reject(err);
    })
  });
}

/**
 * 从后端拉取当前用户真实资料并同步到本地缓存
 * auth/info 返回 { nickName, avatar, gender, mobile }，本地统一使用 avatarUrl 字段
 */
function fetchUserInfo() {
  return util.request(api.AuthInfo, {}, 'GET').then(function(res) {
    if (res.errno !== 0) {
      return Promise.reject(res);
    }
    let data = res.data || {};
    let userInfo = wx.getStorageSync('userInfo') || {};
    userInfo.nickName = data.nickName;
    userInfo.avatarUrl = data.avatar;
    userInfo.gender = data.gender;
    userInfo.mobile = data.mobile;
    wx.setStorageSync('userInfo', userInfo);
    return userInfo;
  });
}

/**
 * 判断用户是否登录
 */
function checkLogin() {
  return new Promise(function(resolve, reject) {
    if (wx.getStorageSync('userInfo') && wx.getStorageSync('token')) {
      checkSession().then(() => {
        resolve(true);
      }).catch(() => {
        reject(false);
      });
    } else {
      reject(false);
    }
  });
}

/**
 * 更新用户资料（头像、昵称、性别），并同步本地缓存
 */
function updateProfile(profile) {
  return util.request(api.AuthProfile, profile, 'POST').then(function(res) {
    if (res.errno === 0) {
      let userInfo = wx.getStorageSync('userInfo') || {};
      if (profile.avatar) {
        userInfo.avatarUrl = profile.avatar;
      }
      if (profile.nickname) {
        userInfo.nickName = profile.nickname;
      }
      if (profile.gender !== undefined) {
        userInfo.gender = profile.gender;
      }
      wx.setStorageSync('userInfo', userInfo);
      return res;
    }
    return Promise.reject(res);
  });
}

module.exports = {
  loginByWeixin,
  checkLogin,
  updateProfile,
  fetchUserInfo,
};