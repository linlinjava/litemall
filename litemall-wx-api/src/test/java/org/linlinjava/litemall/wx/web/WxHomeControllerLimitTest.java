package org.linlinjava.litemall.wx.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.db.domain.LitemallAd;
import org.linlinjava.litemall.db.domain.LitemallBrand;
import org.linlinjava.litemall.db.domain.LitemallCategory;
import org.linlinjava.litemall.db.domain.LitemallCoupon;
import org.linlinjava.litemall.db.domain.LitemallGoods;
import org.linlinjava.litemall.db.domain.LitemallTopic;
import org.linlinjava.litemall.db.service.LitemallAdService;
import org.linlinjava.litemall.db.service.LitemallBrandService;
import org.linlinjava.litemall.db.service.LitemallCategoryService;
import org.linlinjava.litemall.db.service.LitemallCouponService;
import org.linlinjava.litemall.db.service.LitemallGoodsService;
import org.linlinjava.litemall.db.service.LitemallTopicService;
import org.linlinjava.litemall.wx.service.WxGrouponRuleService;
import org.linlinjava.litemall.wx.vo.GrouponRuleVo;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 首页展示数量配置边界单元测试：
 * 配置的展示数量为 0 时不应把 0 传给 PageHelper（其 0 表示不分页即展示全部），
 * 而应返回空列表；配置为正数时按配置数量查询。
 * 依赖以手写替身注入，不依赖数据库与 Spring 上下文。
 */
public class WxHomeControllerLimitTest {

    private static class StubAdService extends LitemallAdService {
        @Override
        public List<LitemallAd> queryIndex() {
            return new ArrayList<>();
        }
    }

    private static class StubCouponService extends LitemallCouponService {
        @Override
        public List<LitemallCoupon> queryList(int offset, int limit) {
            return new ArrayList<>();
        }
    }

    private static class StubGrouponService extends WxGrouponRuleService {
        @Override
        public List<GrouponRuleVo> queryList(Integer page, Integer size) {
            return new ArrayList<>();
        }
    }

    private static class StubGoodsService extends LitemallGoodsService {
        final AtomicInteger newCalls = new AtomicInteger();
        final AtomicInteger hotCalls = new AtomicInteger();
        final AtomicInteger categoryCalls = new AtomicInteger();
        volatile int newLimit = -1;
        volatile int hotLimit = -1;
        volatile int categoryLimit = -1;
        List<LitemallGoods> result = new ArrayList<>();

        @Override
        public List<LitemallGoods> queryByNew(int offset, int limit) {
            newCalls.incrementAndGet();
            newLimit = limit;
            return result;
        }

        @Override
        public List<LitemallGoods> queryByHot(int offset, int limit) {
            hotCalls.incrementAndGet();
            hotLimit = limit;
            return result;
        }

        @Override
        public List<LitemallGoods> queryByCategory(List<Integer> catList, int offset, int limit) {
            categoryCalls.incrementAndGet();
            categoryLimit = limit;
            return result;
        }
    }

    private static class StubBrandService extends LitemallBrandService {
        final AtomicInteger calls = new AtomicInteger();
        volatile int lastLimit = -1;
        List<LitemallBrand> result = new ArrayList<>();

        @Override
        public List<LitemallBrand> query(Integer page, Integer limit) {
            calls.incrementAndGet();
            lastLimit = limit;
            return result;
        }
    }

    private static class StubTopicService extends LitemallTopicService {
        final AtomicInteger calls = new AtomicInteger();
        volatile int lastLimit = -1;
        List<LitemallTopic> result = new ArrayList<>();

        @Override
        public List<LitemallTopic> queryList(int offset, int limit) {
            calls.incrementAndGet();
            lastLimit = limit;
            return result;
        }
    }

    private static class StubCategoryService extends LitemallCategoryService {
        final AtomicInteger l1Calls = new AtomicInteger();
        volatile int lastLimit = -1;
        List<LitemallCategory> l1List = new ArrayList<>();
        List<LitemallCategory> l2List = new ArrayList<>();

        @Override
        public List<LitemallCategory> queryChannel() {
            return new ArrayList<>();
        }

        @Override
        public List<LitemallCategory> queryL1WithoutRecommend(int offset, int limit) {
            l1Calls.incrementAndGet();
            lastLimit = limit;
            return l1List;
        }

        @Override
        public List<LitemallCategory> queryByPid(Integer pid) {
            return l2List;
        }
    }

    private WxHomeController controller;
    private StubGoodsService goodsService;
    private StubBrandService brandService;
    private StubTopicService topicService;
    private StubCategoryService categoryService;

    @BeforeEach
    @SuppressWarnings("unchecked")
    public void setUp() {
        controller = new WxHomeController();
        goodsService = new StubGoodsService();
        brandService = new StubBrandService();
        topicService = new StubTopicService();
        categoryService = new StubCategoryService();
        ReflectionTestUtils.setField(controller, "adService", new StubAdService());
        ReflectionTestUtils.setField(controller, "couponService", new StubCouponService());
        ReflectionTestUtils.setField(controller, "grouponService", new StubGrouponService());
        ReflectionTestUtils.setField(controller, "goodsService", goodsService);
        ReflectionTestUtils.setField(controller, "brandService", brandService);
        ReflectionTestUtils.setField(controller, "topicService", topicService);
        ReflectionTestUtils.setField(controller, "categoryService", categoryService);
    }

    private void configLimits(String value) {
        Map<String, String> configs = new HashMap<>();
        configs.put(SystemConfig.LITEMALL_WX_INDEX_NEW, value);
        configs.put(SystemConfig.LITEMALL_WX_INDEX_HOT, value);
        configs.put(SystemConfig.LITEMALL_WX_INDEX_BRAND, value);
        configs.put(SystemConfig.LITEMALL_WX_INDEX_TOPIC, value);
        configs.put(SystemConfig.LITEMALL_WX_INDEX_CATLOG_LIST, value);
        configs.put(SystemConfig.LITEMALL_WX_INDEX_CATLOG_GOODS, value);
        SystemConfig.setConfigs(configs);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> indexData() {
        Map<String, Object> response = (Map<String, Object>) controller.index(null);
        return (Map<String, Object>) response.get("data");
    }

    @Test
    public void zeroLimitReturnsEmptyListsInsteadOfAll() {
        configLimits("0");

        Map<String, Object> data = indexData();

        assertTrue(((List<?>) data.get("newGoodsList")).isEmpty());
        assertTrue(((List<?>) data.get("hotGoodsList")).isEmpty());
        assertTrue(((List<?>) data.get("brandList")).isEmpty());
        assertTrue(((List<?>) data.get("topicList")).isEmpty());
        assertTrue(((List<?>) data.get("floorGoodsList")).isEmpty());

        assertEquals(0, goodsService.newCalls.get());
        assertEquals(0, goodsService.hotCalls.get());
        assertEquals(0, goodsService.categoryCalls.get());
        assertEquals(0, brandService.calls.get());
        assertEquals(0, topicService.calls.get());
        assertEquals(0, categoryService.l1Calls.get());
    }

    @Test
    public void positiveLimitQueriesWithConfiguredSize() {
        configLimits("2");

        LitemallCategory l1 = new LitemallCategory();
        l1.setId(1);
        l1.setName("手机");
        LitemallCategory l2 = new LitemallCategory();
        l2.setId(11);
        categoryService.l1List = Collections.singletonList(l1);
        categoryService.l2List = Collections.singletonList(l2);
        goodsService.result = Collections.singletonList(new LitemallGoods());
        brandService.result = Collections.singletonList(new LitemallBrand());
        topicService.result = Collections.singletonList(new LitemallTopic());

        Map<String, Object> data = indexData();

        assertEquals(1, goodsService.newCalls.get());
        assertEquals(2, goodsService.newLimit);
        assertEquals(1, goodsService.hotCalls.get());
        assertEquals(2, goodsService.hotLimit);
        assertEquals(1, goodsService.categoryCalls.get());
        assertEquals(2, goodsService.categoryLimit);
        assertEquals(1, brandService.calls.get());
        assertEquals(2, brandService.lastLimit);
        assertEquals(1, topicService.calls.get());
        assertEquals(2, topicService.lastLimit);
        assertEquals(1, categoryService.l1Calls.get());
        assertEquals(2, categoryService.lastLimit);

        assertEquals(1, ((List<?>) data.get("newGoodsList")).size());
        assertEquals(1, ((List<?>) data.get("brandList")).size());
        assertEquals(1, ((List<?>) data.get("floorGoodsList")).size());
        Map<String, Object> floor = (Map<String, Object>) ((List<?>) data.get("floorGoodsList")).get(0);
        assertEquals(1, ((List<?>) floor.get("goodsList")).size());
    }
}
