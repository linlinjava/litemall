var api = require('../config/api.js');

var navigatingToLogin = false;

function formatTime(date) {
  var year = date.getFullYear()
  var month = date.getMonth() + 1
  var day = date.getDate()

  var hour = date.getHours()
  var minute = date.getMinutes()
  var second = date.getSeconds()


  return [year, month, day].map(formatNumber).join('-') + ' ' + [hour, minute, second].map(formatNumber).join(':')
}

function formatNumber(n) {
  n = n.toString()
  return n[1] ? n : '0' + n
}

function clearLoginState() {
  try {
    var app = getApp();
    if (app && app.globalData) {
      app.globalData.hasLogin = false;
    }
  } catch (e) {
    // 忽略 App 实例获取异常
  }
  try {
    ['userInfo', 'token', 'cartId', 'couponId', 'userCouponId', 'grouponRulesId', 'grouponLinkId'].forEach(function(key) {
      wx.removeStorageSync(key);
    });
  } catch (e) {
    // 忽略存储清理异常
  }
}

function navigateToLogin() {
  var pages = getCurrentPages();
  var loginIndex = -1;
  for (var i = 0; i < pages.length; i++) {
    if (pages[i].route === 'pages/auth/login/login') {
      loginIndex = i;
      break;
    }
  }
  if (loginIndex >= 0) {
    if (loginIndex < pages.length - 1) {
      wx.navigateBack({ delta: pages.length - 1 - loginIndex });
    }
    return;
  }
  if (navigatingToLogin) {
    return;
  }
  navigatingToLogin = true;
  wx.navigateTo({
    url: '/pages/auth/login/login',
    complete: function() {
      navigatingToLogin = false;
    }
  });
}

/**
 * 统一封装微信 request：收敛登录过期、网络异常与错误提示
 * 统一 resolve 业务响应对象（异常时为 { errno: -1, errmsg }），避免 Promise 悬空或未捕获拒绝
 */
function request(url, data = {}, method = "GET") {
  // 过滤 undefined/null，避免被序列化为 "undefined" 字符串导致后端 Integer 参数转换失败
  var cleanData = {};
  Object.keys(data || {}).forEach(function(key) {
    if (data[key] !== undefined && data[key] !== null) {
      cleanData[key] = data[key];
    }
  });
  return new Promise(function(resolve) {
    wx.request({
      url: url,
      data: cleanData,
      method: method,
      header: {
        'Content-Type': 'application/json',
        'X-Litemall-Token': wx.getStorageSync('token') || ''
      },
      success: function(res) {
        if (res.statusCode == 200 && res.data && typeof res.data === 'object') {
          if (res.data.errno == 501) {
            clearLoginState();
            navigateToLogin();
            resolve({ errno: 501, errmsg: res.data.errmsg || '请先登录' });
          } else {
            resolve(res.data);
          }
          return;
        }
        var msg = (res.errMsg && res.errMsg !== 'request:ok') ? res.errMsg : '服务异常，请稍后重试';
        showErrorToast(msg);
        resolve({ errno: -1, errmsg: msg });
      },
      fail: function(err) {
        var msg = (err && err.errMsg) || '网络异常，请稍后重试';
        showErrorToast(msg);
        resolve({ errno: -1, errmsg: msg });
      }
    })
  });
}

function redirect(url) {
  wx.redirectTo({
    url: url
  });
}

function finishPullDownRefresh(promises) {
  Promise.all(promises || []).then(function() {
    wx.hideNavigationBarLoading();
    wx.stopPullDownRefresh();
  });
}

function navigateWithAuth(url) {
  var app = getApp();
  if (app && app.globalData && app.globalData.hasLogin) {
    wx.navigateTo({ url: url });
  } else {
    navigateToLogin();
  }
}

function isNetworkError(res) {
  return !!(res && res.errno === -1);
}

// 兼容 wx.getSystemInfo 拆分后的新 API，低版本基础库回退到旧接口
function getWindowInfo() {
  return wx.canIUse('getWindowInfo') ? wx.getWindowInfo() : wx.getSystemInfoSync();
}

function getDeviceInfo() {
  return wx.canIUse('getDeviceInfo') ? wx.getDeviceInfo() : wx.getSystemInfoSync();
}

function showErrorToast(msg) {
  wx.showToast({
    title: msg,
    image: '/static/images/icon_error.png'
  })
}

module.exports = {
  formatTime,
  request,
  redirect,
  showErrorToast,
  clearLoginState,
  navigateToLogin,
  finishPullDownRefresh,
  navigateWithAuth,
  isNetworkError,
  getWindowInfo,
  getDeviceInfo
}