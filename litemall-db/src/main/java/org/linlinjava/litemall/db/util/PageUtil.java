package org.linlinjava.litemall.db.util;

import com.github.pagehelper.PageHelper;

/**
 * 分页参数统一入口。
 * <p>
 * 所有走 PageHelper 的分页查询都通过这里启动分页，把页码归一化到 {@code >= 1}、
 * 每页条数限制在 {@code [1, 100]}，避免外部传入的超大 limit（甚至 0）直接落到 SQL 上。
 * limit 为 0 在 PageHelper 中表示“不分页”，这里不再保留该语义，统一按上限 100 处理。
 */
public final class PageUtil {

    /** 默认页码 */
    public static final int DEFAULT_PAGE = 1;
    /** 未指定每页条数时的默认值 */
    public static final int DEFAULT_LIMIT = 10;
    /** 每页条数上限 */
    public static final int MAX_LIMIT = 100;

    private PageUtil() {
    }

    /**
     * 归一化页码：null 或小于 1 一律按第 1 页处理。
     */
    public static int normalizePage(Integer page) {
        if (page == null || page < 1) {
            return DEFAULT_PAGE;
        }
        return page;
    }

    /**
     * 归一化每页条数：null 取默认值 10；小于 1 按 1 处理；大于 100 按 100 处理。
     */
    public static int normalizeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1) {
            return 1;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    /**
     * 以归一化后的页码与条数启动 PageHelper 分页。
     */
    public static void startPage(Integer page, Integer limit) {
        PageHelper.startPage(normalizePage(page), normalizeLimit(limit));
    }
}
