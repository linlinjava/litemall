package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallGoods;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理端商品列表查询（AdminGoodsController.list -> LitemallGoodsService.querySelective）的安全回归测试：
 * 1. goodsId / goodsSn / name 在 MyBatis Example 中按预编译参数绑定，注入特征按字面量匹配；
 * 2. sort / order 经服务层白名单复核，非法排序值不会进入 ${orderByClause}。
 */
@H2SpringBootTest
public class LitemallGoodsQuerySelectiveTest {

    @Autowired
    private LitemallGoodsService goodsService;

    private final List<Integer> createdGoodsIds = new ArrayList<>();

    @AfterEach
    public void cleanUp() {
        for (Integer id : createdGoodsIds) {
            goodsService.deleteById(id);
        }
        createdGoodsIds.clear();
    }

    private LitemallGoods insertGoods(String goodsSn, String name) {
        LitemallGoods goods = new LitemallGoods();
        goods.setGoodsSn(goodsSn);
        goods.setName(name);
        goods.setIsOnSale(true);
        goods.setDeleted(false);
        goodsService.add(goods);
        createdGoodsIds.add(goods.getId());
        return goods;
    }

    private List<LitemallGoods> query(Integer goodsId, String goodsSn, String name,
                                      String sort, String order) {
        return goodsService.querySelective(goodsId, goodsSn, name, null, null, null,
                null, null, 1, 50, sort, order);
    }

    @Test
    public void goodsSnAndNameAreBoundAsParametersAndCannotInjectSql() {
        LitemallGoods goods = insertGoods("SQLI-GOODS-TEST-1", "注入测试商品");

        assertEquals(1, query(null, goods.getGoodsSn(), null, "add_time", "desc").size());
        assertEquals(0, query(null, "' OR '1'='1", null, "add_time", "desc").size());
        assertEquals(0, query(null, null, "x%' OR 1=1 --", "add_time", "desc").size());
        assertEquals(0, query(null, null, "' UNION SELECT 1", "add_time", "desc").size());
        assertEquals(1, query(goods.getId(), goods.getGoodsSn(), "注入测试", "add_time", "desc").size());
    }

    @Test
    public void maliciousSortOrOrderIsIgnored() {
        LitemallGoods goods = insertGoods("SQLI-GOODS-TEST-2", "排序注入测试商品");

        List<LitemallGoods> injectedSort = query(null, goods.getGoodsSn(), null,
                "add_time desc; drop table litemall_goods", "desc");
        assertEquals(1, injectedSort.size(), "非法排序值不得进入 SQL，也不应影响查询");
        assertEquals(goods.getId(), injectedSort.get(0).getId());

        List<LitemallGoods> injectedOrder = query(null, goods.getGoodsSn(), null,
                "id", "desc; select 1");
        assertEquals(1, injectedOrder.size(), "非法排序方向不得进入 SQL");
        assertTrue(query(null, goods.getGoodsSn(), null, "add_time", "desc").size() == 1,
                "商品表应完好且查询继续可用");
    }
}
