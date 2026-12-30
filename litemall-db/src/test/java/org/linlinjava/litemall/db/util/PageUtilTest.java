package org.linlinjava.litemall.db.util;

import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 分页参数归一化单元测试：页码下限 1，每页条数范围 [1, 100]。
 */
public class PageUtilTest {

    @AfterEach
    public void clearPage() {
        PageHelper.clearPage();
    }

    @Test
    public void normalizePageClampsLowerBound() {
        assertEquals(1, PageUtil.normalizePage(null));
        assertEquals(1, PageUtil.normalizePage(0));
        assertEquals(1, PageUtil.normalizePage(-1));
        assertEquals(1, PageUtil.normalizePage(1));
        assertEquals(5, PageUtil.normalizePage(5));
    }

    @Test
    public void normalizeLimitClampsRange() {
        assertEquals(PageUtil.DEFAULT_LIMIT, PageUtil.normalizeLimit(null));
        assertEquals(1, PageUtil.normalizeLimit(0));
        assertEquals(1, PageUtil.normalizeLimit(-1));
        assertEquals(1, PageUtil.normalizeLimit(1));
        assertEquals(20, PageUtil.normalizeLimit(20));
        assertEquals(100, PageUtil.normalizeLimit(100));
        assertEquals(100, PageUtil.normalizeLimit(101));
        assertEquals(100, PageUtil.normalizeLimit(100000));
    }

    @Test
    public void startPageNormalizesPageNumAndPageSize() {
        PageUtil.startPage(0, 100000);
        Page<?> page = PageHelper.getLocalPage();
        assertEquals(1, page.getPageNum());
        assertEquals(100, page.getPageSize());

        PageUtil.startPage(-1, -1);
        page = PageHelper.getLocalPage();
        assertEquals(1, page.getPageNum());
        assertEquals(1, page.getPageSize());

        PageUtil.startPage(3, 20);
        page = PageHelper.getLocalPage();
        assertEquals(3, page.getPageNum());
        assertEquals(20, page.getPageSize());
    }
}
