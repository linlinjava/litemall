var api = require('../../../config/api.js');
var util = require('../../../utils/util.js');
var check = require('../../../utils/check.js');

var app = getApp();
Page({
  data: {
    mobile: '',
    code: '',
    password: '',
    confirmPassword: '',
    sendingCode: false,
    countdown: 0
  },
  onLoad: function(options) {
    // 页面初始化 options为页面跳转所带来的参数
    // 页面渲染完成

  },
  onReady: function() {

  },
  onShow: function() {
    // 页面显示

  },
  onHide: function() {
    // 页面隐藏

  },
  onUnload: function() {
    // 页面关闭
    if (this.countdownTimer) {
      clearInterval(this.countdownTimer);
    }
  },

  sendCode: function() {
    let that = this;
    if (this.data.sendingCode) {
      return false;
    }
    if (!check.isValidPhone(this.data.mobile)) {
      wx.showModal({
        title: '错误信息',
        content: '请输入正确的手机号',
        showCancel: false
      });
      return false;
    }
    util.request(api.AuthRegisterCaptcha, {
      mobile: that.data.mobile
    }, 'POST').then(function(res) {
      if (res.errno == 0) {
        wx.showModal({
          title: '发送成功',
          content: '验证码已发送',
          showCancel: false
        });
        that.startCountdown();
      } else {
        wx.showModal({
          title: '错误信息',
          content: res.errmsg,
          showCancel: false
        });
      }
    });
  },
  startCountdown: function() {
    let that = this;
    this.setData({ sendingCode: true, countdown: 60 });
    this.countdownTimer = setInterval(function() {
      let left = that.data.countdown - 1;
      if (left <= 0) {
        clearInterval(that.countdownTimer);
        that.setData({ sendingCode: false, countdown: 0 });
      } else {
        that.setData({ countdown: left });
      }
    }, 1000);
  },
  startReset: function() {
    var that = this;

    if (this.data.mobile.length == 0 || this.data.code.length == 0) {
      wx.showModal({
        title: '错误信息',
        content: '手机号和验证码不能为空',
        showCancel: false
      });
      return false;
    }

    if (!check.isValidPhone(this.data.mobile)) {
      wx.showModal({
        title: '错误信息',
        content: '请输入正确的手机号',
        showCancel: false
      });
      return false;
    }

    if (this.data.password.length < 3) {
      wx.showModal({
        title: '错误信息',
        content: '用户名和密码不得少于3位',
        showCancel: false
      });
      return false;
    }

    if (this.data.password != this.data.confirmPassword) {
      wx.showModal({
        title: '错误信息',
        content: '确认密码不一致',
        showCancel: false
      });
      return false;
    }

    util.request(api.AuthReset, {
      mobile: that.data.mobile,
      code: that.data.code,
      password: that.data.password
    }, 'POST').then(function(res) {
      if (res.errno == 0) {
        wx.navigateBack();
      } else {
        wx.showModal({
          title: '密码重置失败',
          content: res.errmsg,
          showCancel: false
        });
      }
    });
  },
  bindPasswordInput: function(e) {

    this.setData({
      password: e.detail.value
    });
  },
  bindConfirmPasswordInput: function(e) {

    this.setData({
      confirmPassword: e.detail.value
    });
  },
  bindMobileInput: function(e) {

    this.setData({
      mobile: e.detail.value
    });
  },
  bindCodeInput: function(e) {

    this.setData({
      code: e.detail.value
    });
  },
  clearInput: function(e) {
    switch (e.currentTarget.id) {
      case 'clear-password':
        this.setData({
          password: ''
        });
        break;
      case 'clear-confirm-password':
        this.setData({
          confirmPassword: ''
        });
        break;
      case 'clear-mobile':
        this.setData({
          mobile: ''
        });
        break;
      case 'clear-code':
        this.setData({
          code: ''
        });
        break;
    }
  }
})