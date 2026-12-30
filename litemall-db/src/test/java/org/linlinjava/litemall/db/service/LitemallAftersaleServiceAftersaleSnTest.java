package org.linlinjava.litemall.db.service;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallAftersaleMapper;
import org.linlinjava.litemall.db.domain.LitemallAftersaleExample;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 售后编号生成单元测试：
 * 格式为 yyyyMMddHHmmss + 6 位随机数字（20 位），判重覆盖全部售后记录（不限当前用户、含逻辑删除），
 * 冲突重试有上限，超过上限抛异常。
 */
public class LitemallAftersaleServiceAftersaleSnTest {

    private static final DateTimeFormatter PREFIX_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static class CountingMapper {
        final List<LitemallAftersaleExample> examples = new ArrayList<>();
        final int[] counts;
        int calls;

        CountingMapper(int... counts) {
            this.counts = counts;
        }

        LitemallAftersaleMapper proxy() {
            return (LitemallAftersaleMapper) Proxy.newProxyInstance(
                    LitemallAftersaleMapper.class.getClassLoader(),
                    new Class[]{LitemallAftersaleMapper.class},
                    (p, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return method.invoke(this, args);
                        }
                        if ("countByExample".equals(method.getName())) {
                            examples.add((LitemallAftersaleExample) args[0]);
                            int index = Math.min(calls, counts.length - 1);
                            calls++;
                            return (long) counts[index];
                        }
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private LitemallAftersaleService service(CountingMapper mapper) {
        LitemallAftersaleService service = new LitemallAftersaleService();
        ReflectionTestUtils.setField(service, "aftersaleMapper", mapper.proxy());
        return service;
    }

    @Test
    public void aftersaleSnIsTimestampPlusSixRandomDigits() {
        CountingMapper mapper = new CountingMapper(0);

        String before = LocalDateTime.now().format(PREFIX_FORMAT);
        String aftersaleSn = service(mapper).generateAftersaleSn();
        String after = LocalDateTime.now().format(PREFIX_FORMAT);

        assertTrue(aftersaleSn.matches("\\d{20}"), "售后编号应为 20 位数字：" + aftersaleSn);
        String prefix = aftersaleSn.substring(0, 14);
        assertTrue(prefix.compareTo(before) >= 0 && prefix.compareTo(after) <= 0,
                "售后编号前缀应为当前时间：" + aftersaleSn);
        assertEquals(1, mapper.calls);
    }

    @Test
    public void duplicateCheckIsGlobalAndIncludesDeletedAftersales() {
        CountingMapper mapper = new CountingMapper(0);

        String aftersaleSn = service(mapper).generateAftersaleSn();

        assertEquals(1, mapper.examples.size());
        List<LitemallAftersaleExample.Criterion> criteria =
                mapper.examples.get(0).getOredCriteria().get(0).getCriteria();
        // 只按 aftersale_sn 判重：不带 user_id 与 deleted 条件，与唯一索引 uk_aftersale_sn 范围一致
        assertEquals(1, criteria.size());
        assertEquals("aftersale_sn =", criteria.get(0).getCondition());
        assertEquals(aftersaleSn, criteria.get(0).getValue());
    }

    @Test
    public void collisionRetriesUntilUniqueSnIsFound() {
        CountingMapper mapper = new CountingMapper(1, 0);

        String aftersaleSn = service(mapper).generateAftersaleSn();

        assertEquals(2, mapper.calls);
        assertTrue(aftersaleSn.matches("\\d{20}"));
    }

    @Test
    public void persistentCollisionFailsAfterRetryLimit() {
        CountingMapper mapper = new CountingMapper(1);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service(mapper).generateAftersaleSn());

        assertEquals(10, mapper.calls);
        assertTrue(ex.getMessage().contains("售后编号生成失败"));
    }
}
