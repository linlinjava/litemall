package org.linlinjava.litemall.db;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.GoodsProductMapper;
import org.linlinjava.litemall.db.dao.LitemallGoodsProductMapper;
import org.linlinjava.litemall.db.domain.LitemallGoodsProduct;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 库存原子更新：扣减带库存充足条件，库存不足时拒绝而非扣成负数。
 */
@H2SpringBootTest
public class StockTest {

    private static final Integer PRODUCT_ID = 1;

    @Autowired
    private GoodsProductMapper goodsProductMapper;
    @Autowired
    private LitemallGoodsProductMapper productMapper;

    @Test
    public void reduceStockDecreasesNumber() {
        int before = currentNumber();
        assertEquals(1, goodsProductMapper.reduceStock(PRODUCT_ID, (short) 10));
        assertEquals(before - 10, currentNumber());
    }

    @Test
    public void addStockIncreasesNumber() {
        int before = currentNumber();
        assertEquals(1, goodsProductMapper.addStock(PRODUCT_ID, (short) 10));
        assertEquals(before + 10, currentNumber());
    }

    @Test
    public void reduceStockRejectsInsufficientStock() {
        int before = currentNumber();
        short excess = (short) (before + 1);
        assertEquals(0, goodsProductMapper.reduceStock(PRODUCT_ID, excess),
                "库存不足时条件更新应影响 0 行");
        assertEquals(before, currentNumber(), "拒绝扣减后库存必须保持不变");
    }

    private int currentNumber() {
        LitemallGoodsProduct product = productMapper.selectByPrimaryKey(PRODUCT_ID);
        return product.getNumber();
    }
}