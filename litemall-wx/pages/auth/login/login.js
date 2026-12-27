var util = require('../../../utils/util.js');
var user = require('../../../utils/user.js');
var upload = require('../../../utils/upload.js');

var app = getApp();
Page({
  data: {
    canUseProfileForm: false,
    avatarUrl: '',
    nickName: ''
  },
  onLoad: function(options) {
    this.setData({
      canUseProfileForm: wx.canIUse('button.open-type.chooseAvatar')
    });
  },
  onChooseAvatar: function(e) {
    this.setData({ avatarUrl: e.detail.avatarUrl });
  },
  onNicknameInput: function(e) {
    this.setData({ nickName: e.detail.value });
  },
  wxLogin: function() {
    let that = this;
    let nickName = (that.data.nickName || '').trim() || '微信用户';
    let avatarUrl = that.data.avatarUrl;
    let doLogin = function(url) {
      that.doLogin({
        nickName: nickName,
        avatarUrl: url || '/static/images/my.png',
        gender: 0,
        language: 'zh_CN'
      });
    };
    // chooseAvatar 返回的是本地临时路径，需上传换取永久地址，失败时回退默认头像
    if (avatarUrl && (avatarUrl.indexOf('http://tmp/') === 0 || avatarUrl.indexOf('wxfile://') === 0)) {
      upload.uploadImage(avatarUrl, {
        silent: true,
        onSuccess: doLogin,
        onFail: function() {
          doLogin('');
        }
      });
    } else {
      doLogin(avatarUrl);
    }
  },
  doLogin: function(userInfo) {
    user.checkLogin().then(() => {
      // 已登录直接返回，避免停在登录页无响应
      goBack();
    }).catch(() => {
      user.loginByWeixin(userInfo).then(() => {
        app.globalData.hasLogin = true;
        goBack();
      }).catch(() => {
        app.globalData.hasLogin = false;
        util.showErrorToast('微信登录失败');
      });
    });
  },
  accountLogin: function() {
    wx.navigateTo({
      url: "/pages/auth/accountLogin/accountLogin"
    });
  }
});

function goBack() {
  var pages = getCurrentPages();
  if (pages.length > 1) {
    wx.navigateBack({ delta: 1 });
  } else {
    wx.switchTab({ url: '/pages/index/index' });
  }
}
