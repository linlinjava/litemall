var util = require('../../../utils/util.js');
var api = require('../../../config/api.js');
var user = require('../../../utils/user.js');
var app = getApp();

Page({
  data: {
    userInfo: {
      nickName: '点击登录',
      avatarUrl: '/static/images/my.png'
    },
    order: {
      unpaid: 0,
      unship: 0,
      unrecv: 0,
      uncomment: 0
    },
    hasLogin: false
  },
  onLoad: function(options) {
    // 页面初始化 options为页面跳转所带来的参数
  },
  onReady: function() {

  },
  onShow: function() {
    // 等待登录态校验完成后再读取用户信息，避免异步竞态
    let that = this;
    app.getLoginReady().then(function() {
      if (app.globalData.hasLogin) {
        let userInfo = wx.getStorageSync('userInfo');
        that.setData({
          userInfo: userInfo,
          hasLogin: true
        });

        util.request(api.UserIndex).then(function(res) {
          if (res.errno === 0) {
            that.setData({
              order: res.data.order
            });
          }
        });
      } else {
        that.setData({ hasLogin: false });
      }
    });
  },
  onHide: function() {
    // 页面隐藏

  },
  onUnload: function() {
    // 页面关闭
  },
  goLogin() {
    util.navigateToLogin();
  },
  goOrder() {
    try {
      wx.setStorageSync('tab', 0);
    } catch (e) {}
    util.navigateWithAuth('/pages/ucenter/order/order');
  },
  goOrderIndex(e) {
    let tab = e.currentTarget.dataset.index
    let route = e.currentTarget.dataset.route
    try {
      wx.setStorageSync('tab', tab);
    } catch (e) {}
    util.navigateWithAuth(route);
  },
  goCoupon() {
    util.navigateWithAuth('/pages/ucenter/couponList/couponList');
  },
  goGroupon() {
    util.navigateWithAuth('/pages/groupon/myGroupon/myGroupon');
  },
  goCollect() {
    util.navigateWithAuth('/pages/ucenter/collect/collect');
  },
  goFeedback(e) {
    util.navigateWithAuth('/pages/ucenter/feedback/feedback');
  },
  goFootprint() {
    util.navigateWithAuth('/pages/ucenter/footprint/footprint');
  },
  goAddress() {
    util.navigateWithAuth('/pages/ucenter/address/address');
  },
  bindPhoneNumber: function(e) {
    if (e.detail.errMsg !== "getPhoneNumber:ok") {
      // 拒绝授权
      return;
    }

    if (!this.data.hasLogin) {
      wx.showToast({
        title: '绑定失败：请先登录',
        icon: 'none',
        duration: 2000
      });
      return;
    }

    let that = this;
    util.request(api.AuthBindPhone, {
      iv: e.detail.iv,
      encryptedData: e.detail.encryptedData
    }, 'POST').then(function(res) {
      if (res.errno === 0) {
        // 拉取后端最新用户信息（含手机号），合并进本地缓存并刷新页面
        util.request(api.AuthInfo).then(function(infoRes) {
          if (infoRes.errno === 0) {
            let userInfo = wx.getStorageSync('userInfo') || {};
            userInfo.mobile = infoRes.data.mobile;
            wx.setStorageSync('userInfo', userInfo);
            that.setData({ userInfo: userInfo });
          }
        });
        wx.showToast({
          title: '绑定手机号码成功',
          icon: 'success',
          duration: 2000
        });
      } else {
        util.showErrorToast(res.errmsg);
      }
    });
  },
  goAfterSale: function() {
    util.navigateWithAuth('/pages/ucenter/aftersaleList/aftersaleList');
  },
  aboutUs: function() {
    wx.navigateTo({
      url: '/pages/about/about'
    });
  },
  goHelp: function () {
    wx.navigateTo({
      url: '/pages/help/help'
    });
  },  
  exitLogin: function() {
    wx.showModal({
      title: '',
      confirmColor: '#b4282d',
      content: '退出登录？',
      success: function(res) {
        if (!res.confirm) {
          return;
        }

        util.request(api.AuthLogout, {}, 'POST').then(function() {
          util.clearLoginState();
          wx.reLaunch({
            url: '/pages/index/index'
          });
        });
      }
    })

  }
})