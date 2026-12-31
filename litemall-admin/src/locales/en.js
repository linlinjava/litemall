// https://element.eleme.cn/#/en-US/component/i18n
import el from 'element-ui/lib/locale/lang/en'

export default {
  ...el,
  lang: 'English',
  app: {
    menu: {
      dashboard: 'Dashboard',
      user: 'Users',
      user_user: 'Users',
      user_address: 'Addresses',
      user_collect: 'Favorites',
      user_footprint: 'Footprints',
      user_history: 'Search history',
      user_feedback: 'Feedbacks',
      mall: 'Mall',
      mall_region: 'Regions',
      mall_brand: 'Brands',
      mall_category: 'Categories',
      mall_order: 'Orders',
      mall_aftersale: 'After-sales',
      mall_issue: 'Issues',
      mall_keyword: 'Keywords',
      goods: 'Goods',
      goods_list: 'List goods',
      goods_create: 'Add goods',
      goods_edit: 'Edit goods',
      goods_comment: 'Comments',
      promotion: 'Promotion',
      promotion_ad: 'Ads',
      promotion_coupon: 'Coupons',
      promotion_coupon_detail: 'Coupon details',
      promotion_topic: 'Topics',
      promotion_topic_create: 'Create topic',
      promotion_topic_edit: 'Edit topic',
      promotion_groupon_rule: 'Groupon rules',
      promotion_groupon_activity: 'Groupon activity',
      sys: 'System',
      sys_admin: 'Admins',
      sys_notice: 'Notifications',
      sys_log: 'Logs',
      sys_role: 'Roles',
      sys_os: 'Storage',
      sys_blacklist: 'IP Blacklist',
      sys_weak_password: 'Weak Passwords',
      sys_monitor: 'Monitoring',
      config: 'Configuration',
      config_mall: 'Mall config',
      config_express: 'Freight config',
      config_order: 'Order config',
      config_wx: 'Mini-program config',
      stat: 'Statistics',
      stat_user: 'User stats',
      stat_order: 'Order stats',
      stat_goods: 'Goods stats',
      external_link: 'External links',
      external_link_tencent_cos: 'Tencent cloud storage',
      external_link_tencent_sms: 'Tencent cloud SMS',
      external_link_weixin_pay: 'WeChat Pay',
      external_link_weixin_mpkf: 'WeChat mini-program',
      external_link_alibaba_oss: 'Ali cloud storage',
      external_link_qiniu_kodo: 'Qiniu cloud storage',
      external_link_kdniao_api: 'Kdniao API',
      profile_password: 'Change password',
      profile_notice: 'Notifications'
    },
    button: {
      add: '+ Add',
      back_to_top: 'Back to top',
      batch_delete: 'Batch delete',
      batch_sale_off: 'Batch off sale',
      batch_sale_on: 'Batch on sale',
      batch_ship: 'Batch ship',
      batch_update: 'Batch update',
      cancel: 'Cancel',
      confirm: 'Confirm',
      create: 'Create',
      delete: 'Delete',
      detail: 'Details',
      download: 'Download',
      edit: 'Edit',
      permission: 'Permissions',
      remark: 'Remark',
      reply: 'Reply',
      reset: 'Reset',
      search: 'Search',
      settings: 'Settings',
      view: 'View'
    },
    tooltip: {
      back_to_top: 'Back to top'
    },
    toolbar: {
      show_search: 'Show search',
      hide_search: 'Hide search',
      refresh: 'Refresh',
      show_column: 'Visible',
      hide_column: 'Hidden columns',
      reset_column: 'Reset'
    },
    message: {
      list_loading: 'Loading...',
      success: 'Success',
      fail: 'Failed',
      export_empty: 'No data to export with the current filter',
      export_truncated: 'Result exceeds export limit; only the first {count} rows are exported. Please narrow the filter.'
    }
  },
  login: {
    page: {
      title: 'Admin login'
    },
    placeholder: {
      username: 'Admin account',
      password: 'Admin password'
    },
    button: {
      login: 'Login'
    }
  },
  navbar: {
    tooltip: {
      locale: 'Language',
      full_screen: 'Full screen',
      size_select: 'Select size',
      notice: 'Notifications'
    },
    menu: {
      home: 'Home',
      github: 'Github',
      gitee: 'Gitee',
      password: 'Change password',
      logout: 'Logout'
    }
  },
  dashboard: {
    section: {
      user_total: 'Users',
      goods_total: 'Goods',
      product_total: 'Products',
      order_total: 'Orders'
    },
    todo: {
      title: 'To-do',
      pending_ship: 'Orders to ship',
      pending_aftersale: 'Pending after-sales',
      pending_feedback: 'Unhandled feedback',
      reconciliation: 'Paid but cancelled orders',
      view: 'Handle'
    },
    trend: {
      title: 'Order trend (last 30 days)',
      orders: 'Orders',
      customers: 'Customers',
      amount: 'Amount',
      pcr: 'Average order value',
      load_failed: 'Failed to load trend data'
    }
  },
  stat: {
    text: {
      date_range_separator: 'to',
      start_time: 'Start time',
      end_time: 'End time'
    },
    table: {
      date: 'Date'
    },
    user: {
      users: 'New users'
    },
    order: {
      orders: 'Orders',
      customers: 'Customers',
      amount: 'Amount',
      pcr: 'Average order value'
    },
    goods: {
      orders: 'Orders',
      products: 'Products sold',
      amount: 'Amount'
    },
    message: {
      export_empty: 'No data to export in this range'
    }
  },
  user_user: {
    table: {
      id: 'ID',
      nickname: 'Nickname',
      avatar: 'Avatar',
      mobile: 'Mobile',
      gender: 'Gender',
      birthday: 'Birthday',
      user_level: 'Level',
      status: 'Status',
      add_time: 'Registered at',
      actions: 'Actions'
    },
    dialog: {
      edit: 'Edit user'
    },
    form: {
      username: 'Username',
      nickname: 'Nickname',
      mobile: 'Mobile',
      gender: 'Gender',
      user_level: 'Level',
      status: 'Status'
    },
    placeholder: {
      filter_username: 'Username',
      filter_user_id: 'User ID',
      filter_mobile: 'Mobile',
      filter_status: 'Status',
      filter_time_start: 'Registered from',
      filter_time_end: 'Registered to',
      gender: 'Please choose',
      user_level: 'Please choose',
      status: 'Please choose'
    }
  },
  user_address: {
    table: {
      id: 'ID',
      user_id: 'User ID',
      name: 'Name',
      tel: 'Mobile',
      address_region: 'Region',
      address_detail: 'Detail',
      is_default: 'Default'
    },
    placeholder: {
      filter_user_id: 'User ID',
      filter_name: 'Name'
    }
  },
  user_collect: {
    table: {
      id: 'ID',
      user_id: 'User ID',
      value_id: 'Item ID',
      add_time: 'Time added'
    },
    placeholder: {
      filter_user_id: 'User ID',
      filter_value_id: 'Item ID'
    }
  },
  user_footprint: {
    table: {
      id: 'ID',
      user_id: 'User ID',
      goods_id: 'Goods ID',
      add_time: 'Time added'
    },
    placeholder: {
      filter_user_id: 'User ID',
      filter_goods_id: 'Goods ID'
    }
  },
  user_history: {
    table: {
      id: 'ID',
      user_id: 'User ID',
      keyword: 'Keyword',
      add_time: 'Time added'
    },
    placeholder: {
      filter_user_id: 'User ID',
      filter_keyword: 'Keyword'
    }
  },
  user_feedback: {
    table: {
      id: 'ID',
      username: 'Username',
      mobile: 'Mobile',
      feed_type: 'Type',
      content: 'Content',
      pic_urls: 'Pictures',
      add_time: 'Time added'
    },
    placeholder: {
      filter_username: 'Username',
      filter_id: 'Feedback ID'
    }
  },
  mall_region: {
    table: {
      name: 'Name',
      type: 'Type',
      code: 'Code'
    }
  },
  mall_brand: {
    table: {
      id: 'ID',
      name: 'Name',
      pic_url: 'Picture',
      desc: 'Description',
      floor_price: 'Floor price',
      actions: 'Actions'
    },
    form: {
      name: 'Name',
      simple_desc: 'Description',
      pic_url: 'Picture',
      floor_price: 'Floor price'
    },
    placeholder: {
      filter_id: 'ID',
      filter_name: 'Name'
    }
  },
  mall_category: {
    table: {
      id: 'ID',
      name: 'Name',
      icon_url: 'Icon',
      pic_url: 'Picture',
      keywords: 'Keywords',
      desc: 'Description',
      level: 'Level',
      actions: 'Actions'
    },
    form: {
      name: 'Name',
      keywords: 'Keywords',
      level: 'Level',
      pid: 'Parent',
      icon_url: 'Icon',
      pic_url: 'Picture',
      desc: 'Description'
    },
    value: {
      level_L1: 'Level 1',
      level_L2: 'Level 2'
    }
  },
  mall_order: {
    text: {
      date_range_separator: 'to',
      expand_goods_name: 'Goods name: {goods_name}',
      expand_specifications: 'Specifications: {specifications}',
      expand_unit_price: 'Unit price: {price} 元',
      expand_number: 'Quantity: {number}',
      expand_subtotal_price: 'Subtotal: {price} 元',
      detail_consigne: '(consignee) {consignee} ',
      detail_mobile: '(mobile) {mobile} ',
      detail_address: '(address) {address} ',
      detail_price_info: '(actual){actual_price}元 = (goods){goods_price}元 + (freight){freight_price}元 - (coupon){coupon_price}元 - (integral){integral_price}元',
      detail_pay_channel: '(payment channel) {pay_channel} ',
      detail_pay_time: '(payment time) {pay_time} ',
      detail_ship_channel: '(shipment company) {ship_channel} ',
      detail_ship_sn: '(shipment SN) {ship_sn} ',
      detail_ship_time: '(shipment time) {ship_time} ',
      detail_refund_amount: '(refund amount) {refund_amount}元 ',
      detail_refund_type: '(type) {refund_type} ',
      detail_refund_content: '(content) {refund_content} ',
      detail_refund_time: '(time) {refund_time} ',
      detail_confirm_time: '(confirm time) {confirm_time} '
    },
    tab: {
      all: 'All',
      unpaid: 'Unpaid',
      unshipped: 'To ship',
      shipped: 'Shipped',
      completed: 'Completed',
      refund: 'Refund',
      canceled: 'Canceled'
    },
    table: {
      order_sn: 'Order SN',
      avatar: 'Avatar',
      user_name: 'User name',
      add_time: 'Time added',
      order_status: 'Status',
      order_price: 'Order price',
      actual_price: 'Actual price',
      pay_time: 'Time paid',
      consignee: 'Consignee',
      mobile: 'Mobile',
      ship_sn: 'Ship SN',
      ship_channel: 'Ship channel',
      pay_id: 'Payment transaction ID',
      admin_remark: 'Admin remark',
      actions: 'Actions',
      detail_goods_name: 'Name',
      detail_goods_sn: 'Goods SN',
      detail_goods_specifications: 'Specifications',
      detail_goods_price: 'Price',
      detail_goods_number: 'Quantity',
      detail_goods_pic_url: 'Picture',
      pay_goods_name: 'Name',
      pay_goods_specifications: 'Specifications',
      pay_goods_number: 'Quantity'
    },
    dialog: {
      detail: 'Details',
      pay: 'Pay',
      ship: 'Ship',
      batch_ship: 'Batch ship',
      remark: 'Order remark',
      refund: 'Refund',
      reconciliation: 'Reconciliation'
    },
    form: {
      detail_order_sn: 'Order SN',
      detail_order_status: 'Status',
      detail_user_nickname: 'User nickname',
      detail_message: 'User message',
      detail_receiving_info: 'Receipt info',
      detail_goods: 'Goods info',
      detail_price_info: 'Price info',
      detail_pay_info: 'Payment info',
      detail_ship_info: 'Shipment info',
      detail_refund_info: 'Refund info',
      detail_receipt_info: 'Receipt info',
      detail_admin_remark: 'Admin remark',
      batch_ship_input: 'Shipping info',
      remark_content: 'Remark',
      pay_old_money: 'Order amount',
      pay_new_money: 'Payment amount',
      ship_channel: 'Ship company',
      ship_sn: 'Ship SN',
      refund_money: 'Refund amount'
    },
    placeholder: {
      filter_nickname: 'Nickname',
      filter_consignee: 'Consignee',
      filter_order_sn: 'Order SN',
      filter_user_id: 'User ID',
      filter_mobile: 'Mobile',
      filter_pay_id: 'Payment transaction ID',
      filter_time_start: 'From date',
      filter_time_end: 'To date',
      filter_order_status: 'Status',
      ship_channel: 'Please choose'
    },
    message: {
      pay_confirm: 'Confirm that the current order (order number {order_sn}) has been paid offline?',
      batch_ship_tip: 'One order per line: order SN,ship channel code,ship SN (comma, Chinese comma or tab separated)',
      batch_ship_preview: '{count} lines parsed; only paid orders can be shipped',
      remark_tip: 'Internal only, up to 255 characters; saving an empty value clears the remark.',
      remark_cleared: 'Remark cleared',
      remark_saved: 'Remark saved',
      batch_ship_success: '{count} orders shipped',
      reconciliation_tip: 'The following orders are paid but cancelled. Please verify the payment records and handle the refund manually.'
    },
    button: {
      pay: 'Pay',
      ship: 'Ship',
      refund: 'Refund',
      reconciliation: 'Reconciliation',
      detail_cancel: 'Cancel',
      detail_print: 'Print'
    }
  },
  mall_aftersale: {
    section: {
      all: 'All',
      uncheck: 'Awaiting approval',
      unrefund: 'To refund'
    },
    table: {
      aftersale_sn: 'Aftersale SN',
      order_id: 'Order ID',
      user_id: 'User ID',
      type: 'Type',
      reason: 'Reason',
      amount: 'Amount',
      add_time: 'Time added',
      actions: 'Actions',
      detail_pictures: 'Pictures'
    },
    dialog: {
      detail: 'Details'
    },
    form: {
      id: 'ID',
      aftersale_sn: 'Aftersale SN',
      order_id: 'Order ID',
      amount: 'Order amount',
      status: 'Order status',
      user_id: 'User ID',
      type: 'Aftersale type',
      reason: 'Reason for refund',
      add_time: 'Time added',
      update_time: 'Time updated',
      handle_time: 'Time processed',
      pictures: 'Pictures'
    },
    value: {
      status_1: 'Applied for, pending review',
      status_2: 'Approved, pending refund',
      status_3: 'Refunded',
      status_4: 'Refund Successful',
      type_0: 'Refund without receipt',
      type_1: 'No Refund',
      type_2: 'Return Refund'
    },
    placeholder: {
      filter_aftersale_sn: 'Aftersale SN',
      filter_order_id: 'Order ID'
    },
    button: {
      batch_recept: 'Batch pass',
      batch_reject: 'Batch reject',
      recept: 'Pass',
      reject: 'Reject',
      refund: 'Refund',
      cancel: 'Cancel'
    }
  },
  mall_issue: {
    table: {
      id: 'ID',
      question: 'Question',
      answer: 'Answer',
      actions: 'Actions'
    },
    form: {
      question: 'Question',
      answer: 'Answer'
    },
    placeholder: {
      filter_question: 'Question',
      answer: 'Content'
    }
  },
  mall_keyword: {
    text: {
      yes: 'Yes',
      no: 'No'
    },
    table: {
      id: 'ID',
      keyword: 'Keyword',
      url: 'URL',
      is_hot: 'Hot',
      is_default: 'Default',
      actions: 'Actions'
    },
    form: {
      keyword: 'Keyword',
      url: 'URL',
      is_hot: 'Hot',
      is_default: 'Default'
    },
    placeholder: {
      filter_keyword: 'Keyword',
      filter_url: 'URL',
      is_hot: 'Please choose',
      is_default: 'Please choose'
    },
    value: {
      is_hot_true: 'Hot',
      is_hot_false: 'Ordinary',
      is_default_true: 'Default',
      is_default_false: 'Non default'
    }
  },
  goods_list: {
    table: {
      id: 'ID',
      name: 'Name',
      pic_url: 'Picture',
      share_url: 'Share',
      detail: 'Detail',
      counter_price: 'Counter price',
      retail_price: 'Retail price',
      is_new: 'New',
      is_hot: 'Hot',
      is_on_sale: 'On sale',
      actions: 'Actions',
      goods_sn: 'Goods SN',
      gallery: 'Gallery',
      brief: 'Description',
      unit: 'Unit',
      keywords: 'Keywords',
      category_id: 'Category',
      brand_id: 'Brand'
    },
    dialog: {
      detail: 'Details',
      batch_update: 'Batch update category and brand'
    },
    form: {
      category: 'Category',
      brand: 'Brand',
      keep_unchanged: 'Keep unchanged'
    },
    message: {
      batch_update_tip: 'Only filled fields are modified; empty or "keep unchanged" fields stay as they are.',
      batch_update_confirm: 'Update the selected {count} goods?',
      batch_sale_confirm: 'Set the selected {count} goods to {action}?',
      batch_sale_on: 'on sale',
      batch_sale_off: 'off sale',
      batch_update_need_field: 'Please choose a category or a brand to update',
      batch_update_success: '{count} goods updated',
      select_required: 'Please select goods first'
    },
    value: {
      is_new_true: 'New',
      is_new_false: 'Not new',
      is_hot_true: 'Hot',
      is_hot_false: 'Ordinary',
      is_on_sale_true: 'On sale',
      is_on_sale_false: 'Not on sale'
    },
    placeholder: {
      filter_goods_id: 'Goods ID',
      filter_goods_sn: 'Goods SN',
      filter_name: 'Goods name',
      filter_category: 'Category',
      filter_brand: 'Brand',
      filter_on_sale: 'On sale status',
      filter_price_min: 'Min price',
      filter_price_max: 'Max price'
    }
  },
  goods_edit: {
    section: {
      goods: 'Goods',
      specifications: 'Specifications',
      products: 'Products',
      attributes: 'Attributes'
    },
    table: {
      specification_name: 'Name',
      specification_value: 'Value',
      specification_pic_url: 'Picture',
      specification_actions: 'Actions',
      product_specifications: 'Specifications',
      product_price: 'Price',
      product_number: 'Quantity',
      product_url: 'Picture',
      product_actions: 'Actions',
      attribute_name: 'Name',
      attribute_value: 'Value',
      attribute_actions: 'Actions'
    },
    dialog: {
      create_specification: 'Specification',
      create_product: 'Product',
      create_attribute: 'Attribute',
      edit_specification: 'Specification',
      edit_product: 'Product',
      edit_attribute_add: 'Add attribute',
      edit_attribute_edit: 'Edit attribute'
    },
    form: {
      id: 'ID',
      goods_sn: 'Goods SN',
      name: 'Name',
      counter_price: 'Counter price',
      is_new: 'New',
      is_hot: 'Hot',
      is_on_sale: 'On sale',
      pic_url: 'Picture',
      gallery: 'Gallery',
      unit: 'Unit',
      keywords: 'Keywords',
      category_id: 'Category',
      brand_id: 'Brand',
      brief: 'Description',
      detail: 'Detail',
      specification_name: 'Name',
      specification_value: 'Value',
      specification_pic_url: 'Picture',
      product_specifications: 'Specifications',
      product_price: 'Price',
      product_number: 'Quantity',
      product_url: 'Picture',
      attribute_name: 'Name',
      attribute_value: 'Value'
    },
    value: {
      is_new_true: 'New',
      is_new_false: 'Not new',
      is_hot_true: 'Hot',
      is_hot_false: 'Ordinary',
      is_on_sale_true: 'On sale',
      is_on_sale_false: 'Not on sale',
      multiple_spec_true: 'Multiple',
      multiple_spec_false: 'Single'
    },
    placeholder: {
      unit: '件 / 个 / 盒'
    },
    button: {
      publish: 'Publish',
      edit: 'Edit'
    }
  },
  goods_comment: {
    table: {
      user_id: 'User ID',
      value_id: 'Item ID',
      star: 'Rating',
      content: 'Content',
      pic_urls: 'Pictures',
      add_time: 'Time added',
      actions: 'Actions'
    },
    dialog: {
      reply: 'Reply'
    },
    form: {
      content: 'Content'
    },
    placeholder: {
      filter_user_id: 'User ID',
      filter_value_id: 'Item ID'
    }
  },
  promotion_ad: {
    table: {
      id: 'ID',
      name: 'Name',
      content: 'Content',
      url: 'Picture',
      position: 'Position',
      link: 'Link',
      enabled: 'Enabled',
      actions: 'Actions'
    },
    form: {
      name: 'Name',
      content: 'Content',
      url: 'Picture',
      position: 'Position',
      link: 'Link',
      enabled: 'Enabled'
    },
    value: {
      position_1: 'Home',
      enabled_true: 'On',
      enabled_false: 'Off'
    },
    placeholder: {
      filter_name: 'Name',
      filter_content: 'Content',
      position: 'Please choose',
      enabled: 'Please choose'
    },
    help: {
      url: 'Only jpg/png files can be uploaded and do not exceed 1024kb'
    }
  },
  promotion_coupon: {
    text: {
      days: 'days',
      to_time: 'to',
      units: 'units',
      coupon_min: 'Available for {min}元 spent',
      coupon_discount: 'Reduced by {discount}元',
      unlimited: 'Unlimited'
    },
    table: {
      id: 'ID',
      name: 'Name',
      desc: 'Description',
      tag: 'Tag',
      min: 'Min spend',
      discount: 'Discount',
      limit: 'Limit/user',
      goods_type: 'Goods type',
      type: 'Coupon type',
      total: 'Quantity',
      status: 'Status',
      actions: 'Actions',
      category_name: 'Name',
      category_actions: 'Actions',
      goods_name: 'Name',
      goods_sn: 'Goods SN',
      goods_actions: 'Actions'
    },
    form: {
      name: 'Name',
      desc: 'Description',
      tag: 'Tag',
      min: 'Min spend',
      discount: 'Discount',
      limit: 'Limit/user',
      type: 'Coupon type',
      total: 'Quantity',
      time_type: 'Validity period',
      goods_type: 'Goods type'
    },
    value: {
      time_type_0: 'Relative time',
      time_type_1: 'Absolute time',
      goods_type_0: 'All',
      goods_type_1: 'By category',
      goods_type_2: 'By goods'
    },
    placeholder: {
      filter_name: 'Name',
      filter_type: 'Coupon type',
      filter_status: 'Status',
      start_time: 'Select date',
      end_time: 'Select date',
      category: 'Select category',
      goods: 'Goods name / Goods ID'
    }
  },
  promotion_coupon_detail: {
    text: {
      coupon_min: 'Available for {min}元 spent',
      coupon_discount: 'Reduced by {discount}元',
      unlimited: 'Unlimited'
    },
    table: {
      name: 'Name',
      desc: 'Description',
      tag: 'Tag',
      type: 'Coupon type',
      min: 'Min spend',
      discount: 'Discount',
      limit: 'Limit/user',
      status: 'Status',
      goods_type: 'Goods type',
      time_scope: 'Validity period',
      code: 'Code',
      total: 'Quantity',
      id: 'ID',
      user_id: 'User ID',
      add_time: 'Time added',
      use_status: 'Use status',
      order_id: 'Order ID',
      used_time: 'Time used'
    },
    placeholder: {
      filter_user_id: 'User ID',
      filter_status: 'Status'
    }
  },
  promotion_topic: {
    table: {
      title: 'Title',
      subtitle: 'Subtitle',
      pic_url: 'Picture',
      content: 'Content',
      price: 'Price',
      read_count: 'Read count',
      actions: 'Actions'
    },
    dialog: {
      content_detail: 'Content detail'
    },
    placeholder: {
      filter_title: 'Title',
      filter_subtitle: 'Subtitle',
      filter_sort: 'Sort by'
    }
  },
  promotion_topic_edit: {
    table: {
      goods_id: 'ID',
      goods_pic_url: 'Picture',
      goods_name: 'Name',
      goods_brief: 'Description',
      goods_actions: 'Actions',
      search_goods_id: 'ID',
      search_goods_pic_url: 'Picture',
      search_goods_name: 'Name'
    },
    dialog: {
      add_goods: 'Add goods'
    },
    form: {
      title: 'Title',
      subtitle: 'Subtitle',
      pic_url: 'Picture',
      content: 'Content',
      price: 'Price',
      read_count: 'Read count',
      goods: 'Goods'
    },
    placeholder: {
      search_goods_sn: 'Goods SN',
      search_name: 'Name'
    },
    button: {
      goods_create: 'Add'
    }
  },
  promotion_groupon_rule: {
    table: {
      id: 'ID',
      goods_id: 'Goods ID',
      goods_name: 'Goods name',
      pic_url: 'Picture',
      discount: 'Discount',
      discount_member: 'Min buy quantity',
      status: 'Status',
      expire_time: 'Expire time',
      actions: 'Actions'
    },
    form: {
      goods_id: 'Goods ID',
      discount: 'Discount',
      discount_member: 'Min buy quantity',
      expire_time: 'Expire time'
    },
    placeholder: {
      filter_goods_id: 'Goods ID',
      expire_time: 'Select date'
    }
  },
  promotion_groupon_activity: {
    table: {
      order_id: 'Order ID',
      user_id: 'User ID',
      groupon_order_id: 'Order ID',
      groupon_user_id: 'User ID',
      subgroupons_length: 'Number used',
      rules_discount: 'Discount',
      rules_discount_member: 'Min buy quantity',
      groupon_share_url: 'Picture',
      rules_add_time: 'Time added',
      rules_expire_time: 'Expire time'
    },
    placeholder: {
      filter_groupon_rule_id: 'Rule ID'
    }
  },
  sys_admin: {
    table: {
      id: 'ID',
      username: 'Username',
      avatar: 'Avatar',
      role_ids: 'Roles',
      actions: 'Actions'
    },
    form: {
      username: 'Username',
      password: 'Password',
      avatar: 'Avatar',
      role_ids: 'Roles',
      reset_username: 'Username',
      new_password: 'New password',
      confirm_password: 'Confirm password'
    },
    dialog: {
      reset_password: 'Reset password'
    },
    button: {
      reset_password: 'Reset password'
    },
    placeholder: {
      filter_username: 'Username',
      role_ids: 'Please choose'
    }
  },
  sys_notice: {
    table: {
      title: 'Title',
      content: 'Content',
      add_time: 'Time added',
      admin_id: 'Admin ID',
      actions: 'Actions'
    },
    dialog: {
      content_detail: 'Content detail'
    },
    form: {
      title: 'Title',
      content: 'Content'
    },
    placeholder: {
      filter_title: 'Title',
      filter_content: 'Content'
    }
  },
  sys_log: {
    table: {
      admin: 'Admin',
      ip: 'IP address',
      add_time: 'Time added',
      type: 'Type',
      action: 'Action',
      status: 'Status',
      result: 'Result',
      comment: 'Comment'
    },
    placeholder: {
      filter_name: 'Admin',
      filter_ip: 'IP address',
      filter_type: 'Operation type',
      filter_status: 'Operation status',
      filter_time_start: 'From time',
      filter_time_end: 'To time'
    },
    value: {
      status_success: 'Success',
      status_error: 'Error',
      type_0: 'General',
      type_1: 'Security',
      type_2: 'Order',
      type_3: 'Other'
    }
  },
  sys_role: {
    table: {
      name: 'Name',
      desc: 'Description',
      actions: 'Actions'
    },
    dialog: {
      permission: 'Permissions'
    },
    form: {
      name: 'Name',
      desc: 'Description'
    },
    placeholder: {
      filter_name: 'Name'
    }
  },
  sys_os: {
    table: {
      key: 'Key',
      name: 'Name',
      type: 'Type',
      size: 'size',
      url: 'Picture',
      url_link: 'Link',
      actions: 'Actions'
    },
    dialog: {
      create: 'Create',
      update: 'Update'
    },
    form: {
      name: 'Name'
    },
    placeholder: {
      filter_key: 'Key',
      filter_name: 'Name'
    },
    button: {
      upload: 'Upload'
    }
  },
  sys_blacklist: {
    table: {
      id: 'ID',
      ip: 'IP address',
      type: 'Ban type',
      status: 'Status',
      reason: 'Reason',
      expire_time: 'Expire time',
      add_time: 'Time added',
      actions: 'Actions'
    },
    value: {
      type_auto: 'SQL injection auto-ban',
      type_manual: 'Manual ban',
      status_banned: 'Banned',
      status_released: 'Released',
      permanent: 'Permanent'
    },
    form: {
      ip: 'IP address',
      reason: 'Reason',
      expire_time: 'Expire time'
    },
    placeholder: {
      filter_ip: 'IP address',
      filter_type: 'Ban type',
      filter_status: 'Status',
      reason: 'Defaults to manual ban',
      expire_time: 'Leave empty for permanent ban'
    },
    dialog: {
      create: 'Add ban',
      update: 'Edit ban duration',
      detail: 'Ban detail'
    },
    detail: {
      url: 'Trigger URL',
      params: 'Trigger params'
    },
    button: {
      detail: 'Detail',
      release: 'Release'
    },
    text: {
      create_success: 'Ban added',
      update_success: 'Ban duration updated',
      release_success: 'Released',
      delete_success: 'Deleted',
      release_confirm: 'Release this IP? It will be able to access the system immediately',
      delete_confirm: 'Delete this ban record? The ban on this IP will be lifted as well'
    }
  },
  sys_weak_password: {
    table: {
      id: 'ID',
      password: 'Weak password',
      add_time: 'Time added',
      actions: 'Actions'
    },
    form: {
      password: 'Weak password'
    },
    placeholder: {
      filter_password: 'Weak password keyword',
      batch: 'One weak password per line; empty lines and duplicates are skipped',
      check_password: 'Password to check'
    },
    dialog: {
      create: 'Add weak password',
      update: 'Edit weak password',
      batch: 'Batch add weak passwords',
      check: 'Weak password check'
    },
    button: {
      batch_create: 'Batch add',
      check: 'Check',
      do_check: 'Check now'
    },
    text: {
      create_success: 'Added',
      update_success: 'Updated',
      delete_success: 'Deleted',
      delete_confirm: 'Delete this weak password? Registration and password change will no longer reject it',
      batch_empty: 'Please enter at least one weak password',
      batch_success: '{count} added, duplicates skipped',
      check_result: 'Result',
      check_weak: 'Found in weak password dictionary, do not use',
      check_strong: 'Not in weak password dictionary'
    }
  },
  monitor: {
    title: 'Monitoring',
    section: {
      alerts: 'Alerts',
      alerts_desc: '{count} rules currently firing',
      overview: 'Runtime status',
      overview_desc: 'Current snapshot of process and system resources',
      business: 'Business metrics',
      business_desc: 'Success and failure counts of key flows',
      http: 'HTTP requests (by URI)',
      http_desc: '{count} endpoints in total',
      http_truncated: 'Top {shown} by request count, {total} endpoints in total',
      executors: 'Thread pools',
      executors_desc: 'Async task executor status'
    },
    toolbar: {
      last_refresh: 'Last refreshed: {time}',
      never_refreshed: 'Not refreshed yet',
      auto_refresh: 'Auto refresh (10s)',
      refresh: 'Refresh'
    },
    overview: {
      uptime: 'Uptime',
      server_time: 'Server time {time}',
      server_time_unknown: 'Server time unavailable',
      heap: 'Heap memory',
      heap_detail: 'Used {used} / Max {max}',
      gc: 'GC {count} runs · {pause} ms paused',
      threads: 'Threads',
      threads_detail: 'Peak {peak} · Daemon {daemon}',
      tomcat_threads: 'Tomcat busy {busy} / current {current} / max {max}',
      http: 'HTTP requests',
      http_4xx: '4xx {count}',
      http_5xx: '5xx {count}',
      http_latency: 'P95 {p95} · P99 {p99}',
      cpu_count: '{count} CPUs',
      process_cpu: 'Process CPU {percent}',
      system_cpu: 'System CPU {percent}',
      disk: 'Disk free {free} / Total {total}'
    },
    alerts: {
      level_critical: 'Critical',
      level_warning: 'Warning',
      since: 'since {time}',
      none: 'No alerts'
    },
    db_pool: {
      title: 'DB connection pool',
      detail: 'Active {active} / Max {max}',
      idle_detail: 'Idle {idle} / Min {minIdle}',
      waiting: 'Waiting threads {count}'
    },
    unit: {
      day: '{n}d',
      hour: '{n}h',
      minute: '{n}m',
      second: '{n}s'
    },
    business: {
      order_submit: 'Order submit',
      pay_notify: 'Payment notify',
      refund: 'Refund',
      order_timeout_cancel: 'Unpaid timeout cancel',
      rate_limit: 'Rate limit blocks',
      scheduled_job: 'Scheduled jobs',
      success: 'Success',
      fail: 'Failed',
      rejected: 'Rejected',
      skipped: 'Skipped',
      error: 'Error',
      global: 'Global',
      sensitive: 'Sensitive APIs'
    },
    job_table: {
      task: 'Job',
      success: 'Success',
      fail: 'Failed'
    },
    job: {
      order_unconfirm: 'Auto confirm orders',
      order_comment: 'Auto comment orders',
      coupon_expired: 'Expire coupons',
      db_backup: 'Database backup'
    },
    http_table: {
      uri: 'URI',
      method: 'Method',
      count: 'Requests',
      errors_5xx: '5xx errors',
      avg_millis: 'Avg latency (ms)',
      p95_millis: 'P95 (ms)',
      p99_millis: 'P99 (ms)'
    },
    executor_table: {
      name: 'Name',
      active: 'Active threads',
      queued: 'Queued tasks',
      pool_size: 'Pool size',
      max_pool_size: 'Max pool size'
    },
    empty: 'No data',
    message: {
      load_failed: 'Failed to load metrics: {detail}',
      refresh_failed: 'Refresh failed: {detail}, showing last successful data',
      unknown_error: 'Unknown error'
    }
  },
  config_mall: {
    form: {
      mall_name: 'Name',
      mall_address: 'Address',
      mall_coordinates: 'Coordinates',
      mall_phone: 'Phone',
      mall_qq: 'QQ'
    },
    placeholder: {
      mall_longitude: 'Longitude',
      mall_latitude: 'Latitude'
    }
  },
  config_express: {
    form: {
      freight_min: 'Min spend for free delivery',
      freight_value: 'Delivery fee'
    }
  },
  config_order: {
    text: {
      minutes: 'minutes',
      days: 'days'
    },
    form: {
      unpaid: 'Timeout after order creation',
      unconfirm: 'Overdue after shipment',
      comment: 'Overdue after confirming receipt'
    },
    help: {
      unpaid: 'The order is automatically canceled if the user does not pay',
      unconfirm: 'No confirmation of receipt, then the order is automatically confirmed for receipt',
      comment: 'If the product is not evaluated, it will be disqualified'
    }
  },
  config_wx: {
    section: {
      home: 'Home',
      other: 'Other'
    },
    form: {
      index_new: 'Number of new goods shown',
      index_hot: 'Number of hot goods shown',
      index_brand: 'Number of brands shown',
      index_topic: 'Number of topics shown',
      catlog_list: 'Number of categories shown',
      catlog_goods: 'Number of goods shown',
      share: 'Product sharing function'
    }
  },
  profile_notice: {
    text: {
      read: '已读',
      unread: '未读',
      admin_time: 'Notified by {admin} at {time}:'
    },
    section: {
      unread: 'Unread',
      read: 'Read',
      all: 'All'
    },
    table: {
      notice_title: 'Title',
      add_time: 'Time added',
      read_time: 'Time read',
      actions: 'Actions'
    },
    placeholder: {
      filter_title: 'Title'
    },
    button: {
      batch_read: 'Batch read',
      read: 'Read'
    }
  },
  profile_password: {
    form: {
      old_password: 'Old password',
      new_password: 'New password',
      new_password_2: 'Confirm password'
    }
  }
}
