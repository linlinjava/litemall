var util = require('../../utils/util.js');
var api = require('../../config/api.js');

Page({
  data: {
    categoryList: [],
    currentCategory: {},
    currentSubCategoryList: {},
    scrollLeft: 0,
    scrollTop: 0,
    goodsCount: 0,
    scrollHeight: 0,
    loadError: false
  },
  onLoad: function(options) {
    this.getCatalog();
  },
  onPullDownRefresh() {
    wx.showNavigationBarLoading() //在标题栏中显示加载
    util.finishPullDownRefresh([this.getCatalog()]);
  },
  getCatalog: function() {
    //CatalogList
    let that = this;
    wx.showLoading({
      title: '加载中...',
    });
    return Promise.all([
      util.request(api.CatalogList).then(function(res) {
        wx.hideLoading();
        if (res.errno === 0) {
          that.setData({
            loadError: false,
            categoryList: res.data.categoryList,
            currentCategory: res.data.currentCategory,
            currentSubCategoryList: res.data.currentSubCategory
          });
        } else if (util.isNetworkError(res)) {
          that.setData({ loadError: true });
        }
      }),
      util.request(api.GoodsCount).then(function(res) {
        that.setData({
          goodsCount: res.data
        });
      })
    ]);
  },
  getCurrentCategory: function(id) {
    let that = this;
    util.request(api.CatalogCurrent, {
        id: id
      })
      .then(function(res) {
        that.setData({
          currentCategory: res.data.currentCategory,
          currentSubCategoryList: res.data.currentSubCategory
        });
      });
  },
  onReady: function() {
    // 页面渲染完成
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
  switchCate: function(event) {
    var that = this;
    var currentTarget = event.currentTarget;
    if (this.data.currentCategory.id == event.currentTarget.dataset.id) {
      return false;
    }

    this.getCurrentCategory(event.currentTarget.dataset.id);
  }
})