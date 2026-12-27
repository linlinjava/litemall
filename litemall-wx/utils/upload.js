var api = require('../config/api.js');

/**
 * 统一图片上传：解析响应并做异常保护，成功后回调图片地址
 * options: { onSuccess(url), onFail(err) }
 */
function uploadImage(filePath, options) {
  options = options || {};
  function fail(err) {
    if (!options.silent) {
      wx.showModal({
        title: '错误',
        content: '上传失败',
        showCancel: false
      });
    }
    if (options.onFail) {
      options.onFail(err);
    }
  }
  wx.uploadFile({
    url: api.StorageUpload,
    filePath: filePath,
    name: 'file',
    success: function(res) {
      var data;
      try {
        data = JSON.parse(res.data);
      } catch (e) {
        fail(e);
        return;
      }
      if (data && data.errno === 0 && data.data && data.data.url) {
        if (options.onSuccess) {
          options.onSuccess(data.data.url);
        }
      } else {
        fail(data);
      }
    },
    fail: fail
  });
}

module.exports = {
  uploadImage
};
