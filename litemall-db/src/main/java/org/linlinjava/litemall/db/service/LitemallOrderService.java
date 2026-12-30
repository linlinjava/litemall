package org.linlinjava.litemall.db.service;

import com.github.pagehelper.Page;
import org.linlinjava.litemall.db.util.PageUtil;
import org.linlinjava.litemall.db.dao.LitemallOrderMapper;
import org.linlinjava.litemall.db.dao.OrderMapper;
import org.linlinjava.litemall.db.domain.LitemallOrder;
import org.linlinjava.litemall.db.domain.LitemallOrderExample;
import org.linlinjava.litemall.db.domain.OrderVo;
import org.linlinjava.litemall.db.util.OrderUtil;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.Resource;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class LitemallOrderService {
    @Resource
    private LitemallOrderMapper litemallOrderMapper;
    @Resource
    private OrderMapper orderMapper;

    public int add(LitemallOrder order) {
        order.setAddTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        return litemallOrderMapper.insertSelective(order);
    }

    public int count(Integer userId) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andUserIdEqualTo(userId).andDeletedEqualTo(false);
        return (int) litemallOrderMapper.countByExample(example);
    }

    public LitemallOrder findById(Integer orderId) {
        return litemallOrderMapper.selectByPrimaryKey(orderId);
    }

    /**
     * 悲观锁读取订单（SELECT ... FOR UPDATE）。
     * 必须在 @Transactional 方法内调用，行锁随事务结束释放。
     */
    public LitemallOrder selectByIdForUpdate(Integer orderId) {
        return litemallOrderMapper.selectByIdForUpdate(orderId);
    }

    public LitemallOrder findById(Integer userId, Integer orderId) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andIdEqualTo(orderId).andUserIdEqualTo(userId).andDeletedEqualTo(false);
        return litemallOrderMapper.selectOneByExample(example);
    }

    /** 订单号前缀：精确到秒，配合 6 位随机数字保证全局唯一。 */
    private static final DateTimeFormatter ORDER_SN_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final int ORDER_SN_RANDOM_LENGTH = 6;
    private static final int ORDER_SN_MAX_RETRY = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private String getRandomNum(Integer num) {
        String base = "0123456789";
        StringBuffer sb = new StringBuffer();
        for (int i = 0; i < num; i++) {
            int number = RANDOM.nextInt(base.length());
            sb.append(base.charAt(number));
        }
        return sb.toString();
    }

    /**
     * 订单号是否已存在：全局判重，且包含逻辑删除记录（与唯一索引 uk_order_sn 的覆盖范围一致）。
     */
    public int countByOrderSn(String orderSn) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andOrderSnEqualTo(orderSn);
        return (int) litemallOrderMapper.countByExample(example);
    }

    /**
     * 生成全局唯一订单号：yyyyMMddHHmmss + 6 位随机数字，共 20 位。
     * 20 位在微信支付 out_trade_no 的 32 位限制内；
     * 判重范围为全部订单而非仅当前用户，连续冲突超过重试上限时抛异常，由唯一索引 uk_order_sn 兜底。
     */
    public String generateOrderSn() {
        String prefix = LocalDateTime.now().format(ORDER_SN_TIME_FORMATTER);
        for (int i = 0; i < ORDER_SN_MAX_RETRY; i++) {
            String orderSn = prefix + getRandomNum(ORDER_SN_RANDOM_LENGTH);
            if (countByOrderSn(orderSn) == 0) {
                return orderSn;
            }
        }
        throw new IllegalStateException("订单号生成失败：连续 " + ORDER_SN_MAX_RETRY + " 次与已有订单号冲突");
    }

    public List<LitemallOrder> queryByOrderStatus(Integer userId, List<Short> orderStatus, Integer page, Integer limit, String sort, String order) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.setOrderByClause(LitemallOrder.Column.addTime.desc());
        LitemallOrderExample.Criteria criteria = example.or();
        criteria.andUserIdEqualTo(userId);
        if (orderStatus != null) {
            criteria.andOrderStatusIn(orderStatus);
        }
        criteria.andDeletedEqualTo(false);
        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            example.setOrderByClause(sort + " " + order);
        }

        PageUtil.startPage(page, limit);
        return litemallOrderMapper.selectByExample(example);
    }

    /**
     * 查询用户待评价订单：指定订单状态且仍有待评价订单商品（comments > 0）。
     * 全部商品评价完成或评价超期后 comments 为 0，不再属于待评价订单。
     */
    public List<LitemallOrder> queryUncommentByOrderStatus(Integer userId, List<Short> orderStatus, Integer page, Integer limit, String sort, String order) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.setOrderByClause(LitemallOrder.Column.addTime.desc());
        LitemallOrderExample.Criteria criteria = example.or();
        criteria.andUserIdEqualTo(userId);
        if (orderStatus != null) {
            criteria.andOrderStatusIn(orderStatus);
        }
        criteria.andCommentsGreaterThan((short) 0);
        criteria.andDeletedEqualTo(false);
        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            example.setOrderByClause(sort + " " + order);
        }

        PageUtil.startPage(page, limit);
        return litemallOrderMapper.selectByExample(example);
    }

    public List<LitemallOrder> querySelective(Integer userId, String orderSn, LocalDateTime start, LocalDateTime end, List<Short> orderStatusArray, Integer page, Integer limit, String sort, String order) {
        LitemallOrderExample example = new LitemallOrderExample();
        LitemallOrderExample.Criteria criteria = example.createCriteria();

        if (userId != null) {
            criteria.andUserIdEqualTo(userId);
        }
        if (!StringUtils.isEmpty(orderSn)) {
            criteria.andOrderSnEqualTo(orderSn);
        }
        if(start != null){
            criteria.andAddTimeGreaterThanOrEqualTo(start);
        }
        if(end != null){
            criteria.andAddTimeLessThanOrEqualTo(end);
        }
        if (orderStatusArray != null && orderStatusArray.size() != 0) {
            criteria.andOrderStatusIn(orderStatusArray);
        }
        criteria.andDeletedEqualTo(false);

        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            example.setOrderByClause(sort + " " + order);
        }

        PageUtil.startPage(page, limit);
        return litemallOrderMapper.selectByExample(example);
    }

    public int updateWithOptimisticLocker(LitemallOrder order) {
        LocalDateTime preUpdateTime = order.getUpdateTime();
        order.setUpdateTime(LocalDateTime.now());
        return orderMapper.updateWithOptimisticLocker(preUpdateTime, order);
    }

    public int updateSelective(LitemallOrder order) {
        return litemallOrderMapper.updateByPrimaryKeySelective(order);
    }


    public void deleteById(Integer id) {
        litemallOrderMapper.logicalDeleteByPrimaryKey(id);
    }

    public int count() {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andDeletedEqualTo(false);
        return (int) litemallOrderMapper.countByExample(example);
    }

    /**
     * 按 id 游标分批查询未支付订单（id &gt; lastId，按 id 升序，最多 limit 条）。
     * <p>
     * 供启动恢复任务逐批加载，避免一次性把全部未支付订单读入内存；
     * 用游标而非页号分页：PageHelper 开启分页合理化后，页号超过末页会重复返回最后一页，
     * 按页号遍历容易在“总数恰为页大小整数倍”时死循环。
     */
    public List<LitemallOrder> queryUnpaidAfterId(int lastId, int limit) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andIdGreaterThan(lastId)
                .andOrderStatusEqualTo(OrderUtil.STATUS_CREATE)
                .andDeletedEqualTo(false);
        example.setOrderByClause("id asc");
        PageUtil.startPage(1, limit);
        return litemallOrderMapper.selectByExample(example);
    }

    public List<LitemallOrder> queryUnconfirm(int days) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expired = now.minusDays(days);
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andOrderStatusEqualTo(OrderUtil.STATUS_SHIP).andShipTimeLessThan(expired).andDeletedEqualTo(false);
        return litemallOrderMapper.selectByExample(example);
    }

    public LitemallOrder findBySn(String orderSn) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andOrderSnEqualTo(orderSn).andDeletedEqualTo(false);
        return litemallOrderMapper.selectOneByExample(example);
    }

    /**
     * 对账查询：已取消但存在支付交易号的订单（"已支付被取消"异常单）。
     * 此类订单支付事实以支付平台为准，需人工对账后退款，不做自动处理。
     */
    public List<LitemallOrder> queryPaidButCancelled() {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andPayIdIsNotNull().andPayIdNotEqualTo("")
                .andOrderStatusIn(Arrays.asList(OrderUtil.STATUS_CANCEL, OrderUtil.STATUS_AUTO_CANCEL, OrderUtil.STATUS_ADMIN_CANCEL))
                .andDeletedEqualTo(false);
        example.setOrderByClause("update_time desc");
        return litemallOrderMapper.selectByExample(example);
    }

    public Map<Object, Object> orderInfo(Integer userId) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andUserIdEqualTo(userId).andDeletedEqualTo(false);
        List<LitemallOrder> orders = litemallOrderMapper.selectByExampleSelective(example, LitemallOrder.Column.orderStatus, LitemallOrder.Column.comments);

        int unpaid = 0;
        int unship = 0;
        int unrecv = 0;
        int uncomment = 0;
        for (LitemallOrder order : orders) {
            if (OrderUtil.isCreateStatus(order)) {
                unpaid++;
            } else if (OrderUtil.isPayStatus(order)) {
                unship++;
            } else if (OrderUtil.isShipStatus(order)) {
                unrecv++;
            } else if (OrderUtil.isConfirmStatus(order) || OrderUtil.isAutoConfirmStatus(order)) {
                // 待评价数量以未评价订单商品数为准，全部评价完成后为 0
                Short comments = order.getComments();
                if (comments != null && comments > 0) {
                    uncomment += comments;
                }
            } else {
                // do nothing
            }
        }

        Map<Object, Object> orderInfo = new HashMap<Object, Object>();
        orderInfo.put("unpaid", unpaid);
        orderInfo.put("unship", unship);
        orderInfo.put("unrecv", unrecv);
        orderInfo.put("uncomment", uncomment);
        return orderInfo;

    }

    public List<LitemallOrder> queryComment(int days) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expired = now.minusDays(days);
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andCommentsGreaterThan((short) 0).andConfirmTimeLessThan(expired).andDeletedEqualTo(false);
        return litemallOrderMapper.selectByExample(example);
    }

    public void updateAftersaleStatus(Integer orderId, Short statusReject) {
        LitemallOrder order = new LitemallOrder();
        order.setId(orderId);
        order.setAftersaleStatus(statusReject);
        order.setUpdateTime(LocalDateTime.now());
        litemallOrderMapper.updateByPrimaryKeySelective(order);
    }


    public Map<String, Object> queryVoSelective(String nickname, String consignee, String orderSn,
                                               Integer userId, String mobile, String payId,
                                               LocalDateTime start, LocalDateTime end,
                                               List<Short> orderStatusArray, Integer page, Integer limit,
                                               String sort, String order) {
        Map<String, Object> q = new HashMap<>(16);
        q.put("nickname", nickname);
        q.put("consignee", consignee);
        q.put("orderSn", orderSn);
        q.put("userId", userId);
        q.put("mobile", mobile);
        q.put("payId", payId);
        q.put("start", start);
        q.put("end", end);
        q.put("orderStatusArray", orderStatusArray);

        String orderByClause = null;
        if (!StringUtils.isEmpty(sort) && !StringUtils.isEmpty(order)) {
            orderByClause = "o." + sort + " " + order + ", o.id desc ";
        }

        PageUtil.startPage(page, limit);
        Page<Map> list1 = (Page) orderMapper.getOrderIds(q, orderByClause);
        List<Integer> ids = new ArrayList<>();
        for (Map map : list1) {
            Integer id = (Integer) map.get("id");
            ids.add(id);
        }

        List<OrderVo> list2 = new ArrayList<>();
        if (!ids.isEmpty()) {
            q.put("ids", ids);
            list2 = orderMapper.getOrderList(q, orderByClause);
        }
        Map<String, Object> data = new HashMap<String, Object>(5);
        data.put("list", list2);
        data.put("total", list1.getTotal());
        data.put("page", list1.getPageNum());
        data.put("limit", list1.getPageSize());
        data.put("pages", list1.getPages());
        return data;
    }

    public int countByStatus(Short orderStatus) {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andOrderStatusEqualTo(orderStatus).andDeletedEqualTo(false);
        return (int) litemallOrderMapper.countByExample(example);
    }

    public int countPaidButCancelled() {
        LitemallOrderExample example = new LitemallOrderExample();
        example.or().andPayIdIsNotNull().andPayIdNotEqualTo("")
                .andOrderStatusIn(Arrays.asList(OrderUtil.STATUS_CANCEL, OrderUtil.STATUS_AUTO_CANCEL, OrderUtil.STATUS_ADMIN_CANCEL))
                .andDeletedEqualTo(false);
        return (int) litemallOrderMapper.countByExample(example);
    }
}
