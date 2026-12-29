package org.linlinjava.litemall.admin.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.domain.LitemallBrand;
import org.linlinjava.litemall.db.domain.LitemallCategory;
import org.linlinjava.litemall.db.service.LitemallBrandService;
import org.linlinjava.litemall.db.service.LitemallCategoryService;
import org.linlinjava.litemall.db.service.LitemallGoodsService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 商品批量操作契约测试：
 * 参数非法或类目/品牌不存在时不得触达数据库更新；
 * 批量修改类目品牌时值为 0 或未提供表示该字段保持不变。
 */
public class AdminGoodsServiceTest {

    private static class StubGoodsService extends LitemallGoodsService {
        List<Integer> lastIds;
        Boolean lastIsOnSale;
        Integer lastCategoryId;
        Integer lastBrandId;
        int affected = 1;

        @Override
        public int batchUpdateOnSale(List<Integer> ids, Boolean isOnSale) {
            this.lastIds = ids;
            this.lastIsOnSale = isOnSale;
            return affected;
        }

        @Override
        public int batchUpdateCategoryAndBrand(List<Integer> ids, Integer categoryId, Integer brandId) {
            this.lastIds = ids;
            this.lastCategoryId = categoryId;
            this.lastBrandId = brandId;
            return affected;
        }
    }

    private static class StubCategoryService extends LitemallCategoryService {
        LitemallCategory existing;

        @Override
        public LitemallCategory findById(Integer id) {
            return existing != null && existing.getId().equals(id) ? existing : null;
        }
    }

    private static class StubBrandService extends LitemallBrandService {
        LitemallBrand existing;

        @Override
        public LitemallBrand findById(Integer id) {
            return existing != null && existing.getId().equals(id) ? existing : null;
        }
    }

    private AdminGoodsService service;
    private StubGoodsService goodsService;
    private StubCategoryService categoryService;
    private StubBrandService brandService;

    @BeforeEach
    public void setUp() {
        service = new AdminGoodsService();
        goodsService = new StubGoodsService();
        categoryService = new StubCategoryService();
        brandService = new StubBrandService();
        ReflectionTestUtils.setField(service, "goodsService", goodsService);
        ReflectionTestUtils.setField(service, "categoryService", categoryService);
        ReflectionTestUtils.setField(service, "brandService", brandService);
    }

    private static int errno(Object response) {
        return (Integer) ((Map<?, ?>) response).get("errno");
    }

    @Test
    public void batchSaleRejectsInvalidParameters() {
        assertEquals(401, errno(service.batchSale("{\"ids\":[],\"isOnSale\":true}")));
        assertEquals(401, errno(service.batchSale("{\"ids\":[1,2]}")));
        assertNull(goodsService.lastIds);
    }

    @Test
    public void batchSaleUpdatesSelectedGoods() {
        Object response = service.batchSale("{\"ids\":[1,2,3],\"isOnSale\":false}");
        assertEquals(0, errno(response));
        assertEquals(3, goodsService.lastIds.size());
        assertEquals(Boolean.FALSE, goodsService.lastIsOnSale);
        assertEquals(1, ((Map<?, ?>) response).get("data"));
    }

    @Test
    public void batchUpdateRejectsWhenNothingToChange() {
        assertEquals(401, errno(service.batchUpdate("{\"ids\":[1,2]}")));
        assertEquals(401, errno(service.batchUpdate("{\"ids\":[1,2],\"categoryId\":0,\"brandId\":0}")));
        assertNull(goodsService.lastIds);
    }

    @Test
    public void batchUpdateRejectsUnknownCategoryOrBrand() {
        assertEquals(402, errno(service.batchUpdate("{\"ids\":[1],\"categoryId\":99}")));
        assertEquals(402, errno(service.batchUpdate("{\"ids\":[1],\"brandId\":88}")));
        assertNull(goodsService.lastIds);
    }

    @Test
    public void batchUpdateKeepsUnspecifiedFieldUnchanged() {
        LitemallCategory category = new LitemallCategory();
        category.setId(7);
        categoryService.existing = category;

        Object response = service.batchUpdate("{\"ids\":[5,6],\"categoryId\":7,\"brandId\":0}");
        assertEquals(0, errno(response));
        assertEquals(Integer.valueOf(7), goodsService.lastCategoryId);
        assertNull(goodsService.lastBrandId);
        assertTrue(goodsService.lastIds.contains(6));
    }
}
