var util = require('./util.js');
var api = require('../config/api.js');

function isCancel(res) {
  return !!(res && res.errMsg && res.errMsg.indexOf('cancel') !== -1);
}

/**
 * 统一支付流程：获取预支付参数并发起微信支付
 * options: { onSuccess, onFail, onPrepayFail }
 */
function payOrder(orderId, options) {
  options = options || {};
  util.request(api.OrderPrepay, {
    orderId: orderId
  }, 'POST').then(function(res) {
    if (res.errno !== 0) {
      if (options.onPrepayFail) {
        options.onPrepayFail(res);
      }
      return;
    }
    var payParam = res.data;
    wx.requestPayment({
      'timeStamp': payParam.timeStamp,
      'nonceStr': payParam.nonceStr,
      'package': payParam.packageValue,
      'signType': payParam.signType,
      'paySign': payParam.paySign,
      'success': function(r) {
        if (options.onSuccess) {
          options.onSuccess(r);
        }
      },
      'fail': function(r) {
        if (options.onFail) {
          options.onFail(r);
        }
      }
    });
  });
}

module.exports = {
  payOrder,
  isCancel
};
