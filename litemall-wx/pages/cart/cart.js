var util = require('../../utils/util.js');
var api = require('../../config/api.js');
var user = require('../../utils/user.js');

var app = getApp();

Page({
  data: {
    cartGoods: [],
    cartTotal: {
      "goodsCount": 0,
      "goodsAmount": 0.00,
      "checkedGoodsCount": 0,
      "checkedGoodsAmount": 0.00
    },
    isEditCart: false,
    checkedAllStatus: true,
    editCartList: [],
    hasLogin: false,
    loadError: false
  },
  onLoad: function(options) {
    // 页面初始化 options为页面跳转所带来的参数
  },
  onReady: function() {
    // 页面渲染完成
  },
  onPullDownRefresh() {
    wx.showNavigationBarLoading() //在标题栏中显示加载
    util.finishPullDownRefresh([this.getCartList()]);
  },
  onShow: function() {
    // 等待登录态校验完成后再决定是否拉取购物车，避免异步竞态
    var that = this;
    app.getLoginReady().then(function() {
      that.setData({
        hasLogin: app.globalData.hasLogin
      });
      if (app.globalData.hasLogin) {
        that.getCartList();
      }
    });
  },
  onHide: function() {
    // 页面隐藏
  },
  onUnload: function() {
    if (this.numberTimers) {
      Object.keys(this.numberTimers).forEach(key => clearTimeout(this.numberTimers[key]));
      this.numberTimers = {};
    }
  },
  goLogin() {
    util.navigateToLogin();
  },
  getCartList: function() {
    let that = this;
    return util.request(api.CartList).then(function(res) {
      if (res.errno === 0) {
        that.setData({
          loadError: false,
          cartGoods: res.data.cartList,
          cartTotal: res.data.cartTotal
        });

        that.setData({
          checkedAllStatus: that.isCheckedAll()
        });
      } else if (util.isNetworkError(res)) {
        that.setData({ loadError: true });
      }
    });
  },
  isCheckedAll: function() {
    //判断购物车商品已全选
    return this.data.cartGoods.every(function(element, index, array) {
      if (element.checked == true) {
        return true;
      } else {
        return false;
      }
    });
  },
  checkedItem: function(event) {
    let itemIndex = event.target.dataset.itemIndex;
    let that = this;

    let productIds = [];
    productIds.push(that.data.cartGoods[itemIndex].productId);
    if (!this.data.isEditCart) {
      util.request(api.CartChecked, {
        productIds: productIds,
        isChecked: that.data.cartGoods[itemIndex].checked ? 0 : 1
      }, 'POST').then(function(res) {
        if (res.errno === 0) {
          that.setData({
            cartGoods: res.data.cartList,
            cartTotal: res.data.cartTotal
          });
        }

        that.setData({
          checkedAllStatus: that.isCheckedAll()
        });
      });
    } else {
      //编辑状态
      let tmpCartData = this.data.cartGoods.map(function(element, index, array) {
        if (index == itemIndex) {
          element.checked = !element.checked;
        }

        return element;
      });

      that.setData({
        cartGoods: tmpCartData,
        checkedAllStatus: that.isCheckedAll(),
        'cartTotal.checkedGoodsCount': that.getCheckedGoodsCount()
      });
    }
  },
  getCheckedGoodsCount: function() {
    let checkedGoodsCount = 0;
    this.data.cartGoods.forEach(function(v) {
      if (v.checked === true) {
        checkedGoodsCount += v.number;
      }
    });
    return checkedGoodsCount;
  },
  checkedAll: function() {
    let that = this;

    if (!this.data.isEditCart) {
      var productIds = this.data.cartGoods.map(function(v) {
        return v.productId;
      });
      util.request(api.CartChecked, {
        productIds: productIds,
        isChecked: that.isCheckedAll() ? 0 : 1
      }, 'POST').then(function(res) {
        if (res.errno === 0) {
          that.setData({
            cartGoods: res.data.cartList,
            cartTotal: res.data.cartTotal
          });
        }

        that.setData({
          checkedAllStatus: that.isCheckedAll()
        });
      });
    } else {
      //编辑状态
      let checkedAllStatus = that.isCheckedAll();
      let tmpCartData = this.data.cartGoods.map(function(v) {
        v.checked = !checkedAllStatus;
        return v;
      });

      that.setData({
        cartGoods: tmpCartData,
        checkedAllStatus: that.isCheckedAll(),
        'cartTotal.checkedGoodsCount': that.getCheckedGoodsCount()
      });
    }

  },
  editCart: function() {
    var that = this;
    if (this.data.isEditCart) {
      this.getCartList();
      this.setData({
        isEditCart: !this.data.isEditCart
      });
    } else {
      //编辑状态
      let tmpCartList = this.data.cartGoods.map(function(v) {
        v.checked = false;
        return v;
      });
      this.setData({
        editCartList: this.data.cartGoods,
        cartGoods: tmpCartList,
        isEditCart: !this.data.isEditCart,
        checkedAllStatus: that.isCheckedAll(),
        'cartTotal.checkedGoodsCount': that.getCheckedGoodsCount()
      });
    }

  },
  updateCart: function(itemIndex, productId, goodsId, number, id, prevNumber) {
    let that = this;
    util.request(api.CartUpdate, {
      productId: productId,
      goodsId: goodsId,
      number: number,
      id: id
    }, 'POST').then(function(res) {
      if (res.errno === 0) {
        // 服务端只返回 ok，重新拉取以同步总价与件数
        that.getCartList();
      } else {
        // 库存不足等校验失败时回滚本地数量
        if (that.data.cartGoods[itemIndex]) {
          that.setData({
            ['cartGoods[' + itemIndex + '].number']: prevNumber
          });
        }
        util.showErrorToast(res.errmsg);
        that.getCartList();
      }
    });
  },
  changeNumber: function(event, delta) {
    let itemIndex = Number(event.target.dataset.itemIndex);
    let cartItem = this.data.cartGoods[itemIndex];
    if (!cartItem) {
      return;
    }
    let number = cartItem.number + delta;
    if (number < 1) {
      number = 1;
    } else if (number > 999) {
      util.showErrorToast('单次最多购买999件');
      return;
    }
    if (number === cartItem.number) {
      return;
    }
    let prevNumber = cartItem.number;
    this.setData({
      ['cartGoods[' + itemIndex + '].number']: number
    });
    // 同一商品 300ms 防抖，避免连点产生并发请求
    if (!this.numberTimers) {
      this.numberTimers = {};
    }
    if (this.numberTimers[itemIndex]) {
      clearTimeout(this.numberTimers[itemIndex]);
    }
    this.numberTimers[itemIndex] = setTimeout(() => {
      delete this.numberTimers[itemIndex];
      this.updateCart(itemIndex, cartItem.productId, cartItem.goodsId, number, cartItem.id, prevNumber);
    }, 300);
  },
  cutNumber: function(event) {
    this.changeNumber(event, -1);
  },
  addNumber: function(event) {
    this.changeNumber(event, 1);
  },
  checkoutOrder: function() {
    //获取已选择的商品
    let that = this;

    var checkedGoods = this.data.cartGoods.filter(function(element, index, array) {
      if (element.checked == true) {
        return true;
      } else {
        return false;
      }
    });

    if (checkedGoods.length <= 0) {
      return false;
    }

    // storage中设置了cartId，则是购物车购买
    try {
      wx.setStorageSync('cartId', 0);
      wx.navigateTo({
        url: '/pages/checkout/checkout'
      })
    } catch (e) {}

  },
  deleteCart: function() {
    //获取已选择的商品
    let that = this;

    let productIds = this.data.cartGoods.filter(function(element, index, array) {
      if (element.checked == true) {
        return true;
      } else {
        return false;
      }
    });

    if (productIds.length <= 0) {
      return false;
    }

    productIds = productIds.map(function(element, index, array) {
      if (element.checked == true) {
        return element.productId;
      }
    });


    util.request(api.CartDelete, {
      productIds: productIds
    }, 'POST').then(function(res) {
      if (res.errno === 0) {
        let cartList = res.data.cartList.map(v => {
          v.checked = false;
          return v;
        });

        that.setData({
          cartGoods: cartList,
          cartTotal: res.data.cartTotal
        });
      }

      that.setData({
        checkedAllStatus: that.isCheckedAll()
      });
    });
  }
})