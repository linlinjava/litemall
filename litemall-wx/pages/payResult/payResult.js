var util = require('../../utils/util.js');
var pay = require('../../utils/pay.js');

var app = getApp();
Page({
  data: {
    status: false,
    orderId: 0
  },
  onLoad: function(options) {
    // 页面初始化 options为页面跳转所带来的参数
    this.setData({
      orderId: options.orderId,
      status: options.status === '1' ? true : false
    })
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

  },
  payOrder() {
    let that = this;
    pay.payOrder(that.data.orderId, {
      onSuccess: function() {
        that.setData({ status: true });
      },
      onFail: function(res) {
        util.showErrorToast(pay.isCancel(res) ? '已取消支付' : '支付失败');
      }
    });
  }
})