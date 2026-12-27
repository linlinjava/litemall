var user = require('./utils/user.js');

App({
  onLaunch: function() {
    this.checkLogin();
    const updateManager = wx.getUpdateManager();
    updateManager.onUpdateReady(function() {
      wx.showModal({
        title: '更新提示',
        content: '新版本已经准备好，是否重启应用？',
        success: function(res) {
          if (res.confirm) {
            // 新的版本已经下载好，调用 applyUpdate 应用新版本并重启
            updateManager.applyUpdate()
          }
        }
      })
    })
  },
  onShow: function(options) {
    this.checkLogin();
  },
  checkLogin: function() {
    var that = this;
    this.globalData.loginReady = user.checkLogin().then(function() {
      that.globalData.hasLogin = true;
      return true;
    }).catch(function() {
      that.globalData.hasLogin = false;
      return false;
    });
    return this.globalData.loginReady;
  },
  getLoginReady: function() {
    if (!this.globalData.loginReady) {
      return this.checkLogin();
    }
    return this.globalData.loginReady;
  },
  globalData: {
    hasLogin: false,
    loginReady: null
  }
})