var util = require('../../../utils/util.js');
var user = require('../../../utils/user.js');
var upload = require('../../../utils/upload.js');

var app = getApp();
Page({
  data: {
    canUseProfileForm: false,
    avatarUrl: '',
    nickName: '',
    avatarChanged: false
  },
  onLoad: function(options) {
    let that = this;
    let userInfo = wx.getStorageSync('userInfo') || {};
    that.setData({
      canUseProfileForm: wx.canIUse('button.open-type.chooseAvatar'),
      avatarUrl: userInfo.avatarUrl || '',
      nickName: userInfo.nickName || '',
      avatarChanged: false
    });
    // 已登录进入时从后端拉取真实资料预填，避免本地缓存过期或缺失
    if (wx.getStorageSync('token')) {
      user.fetchUserInfo().then(function(info) {
        that.setData({
          avatarUrl: info.avatarUrl || '',
          nickName: info.nickName || ''
        });
      }).catch(function() {});
    }
  },
  onChooseAvatar: function(e) {
    this.setData({ avatarUrl: e.detail.avatarUrl, avatarChanged: true });
  },
  onNicknameInput: function(e) {
    this.setData({ nickName: e.detail.value });
  },
  wxLogin: function() {
    let that = this;
    let nickName = (that.data.nickName || '').trim();
    let avatarUrl = that.data.avatarUrl;

    let submit = function(finalAvatarUrl) {
      let profile = {};
      if (nickName) profile.nickname = nickName;
      if (finalAvatarUrl) profile.avatar = finalAvatarUrl;
      that.doLogin({
        nickName: nickName || '微信用户',
        avatarUrl: finalAvatarUrl || '/static/images/my.png',
        gender: 0,
        language: 'zh_CN'
      }, profile);
    };

    // 仅本次新选的头像需要上传换取永久地址，预填的已绑定头像不再重复提交
    if (that.data.avatarChanged && avatarUrl) {
      upload.uploadImage(avatarUrl, {
        silent: true,
        onSuccess: submit,
        onFail: function() {
          // 上传失败则不覆盖头像，仍可更新昵称
          submit('');
        }
      });
    } else {
      submit('');
    }
  },
  doLogin: function(userInfo, profile) {
    let finish = function() {
      // 已登录或登录成功后，若填写了昵称/头像，调用 auth/profile 更新后端资料
      let keys = Object.keys(profile || {});
      if (!keys.length) {
        goBack();
        return;
      }
      user.updateProfile(profile).then(function() {
        goBack();
      }).catch(function(res) {
        util.showErrorToast((res && res.errmsg) || '资料保存失败');
        goBack();
      });
    };

    user.checkLogin().then(function() {
      finish();
    }).catch(function() {
      user.loginByWeixin(userInfo).then(function() {
        app.globalData.hasLogin = true;
        finish();
      }).catch(function() {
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
