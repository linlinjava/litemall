package org.linlinjava.litemall.db;

import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.db.dao.LitemallSystemMapper;
import org.linlinjava.litemall.db.domain.LitemallSystem;
import org.linlinjava.litemall.db.testsupport.H2SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Mapper 写操作返回值契约：影响行数必须真实反映写入结果，
 * 业务层依赖该返回值做乐观锁与条件更新判定。
 */
@H2SpringBootTest
public class MapperReturnTest {

    @Autowired
    private LitemallSystemMapper systemMapper;

    @Test
    public void writeOperationsReturnAffectedRows() {
        LitemallSystem system = new LitemallSystem();
        system.setKeyName("test-system-key");
        system.setKeyValue("test-system-value");
        assertEquals(1, systemMapper.insertSelective(system));
        assertNotNull(system.getId(), "insertSelective 应回填自增主键");

        assertEquals(1, systemMapper.deleteByPrimaryKey(system.getId()));
        // 记录已删除，更新不应影响任何行
        assertEquals(0, systemMapper.updateByPrimaryKey(system));
    }
}