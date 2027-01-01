package org.linlinjava.litemall.admin.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.linlinjava.litemall.core.system.SystemConfig;
import org.linlinjava.litemall.db.service.LitemallSystemConfigService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 运费配置接口校验：免运费门槛与运费金额必须为非负数字，
 * 且仅允许修改运费相关配置项，防止负数运费造成资损或越权改写其他配置。
 */
public class AdminConfigControllerTest {

    private static class StubSystemConfigService extends LitemallSystemConfigService {
        Map<String, String> captured;

        @Override
        public void updateConfig(Map<String, String> data) {
            this.captured = data;
        }
    }

    private AdminConfigController controller;
    private StubSystemConfigService systemConfigService;

    @BeforeEach
    public void setUp() {
        controller = new AdminConfigController();
        systemConfigService = new StubSystemConfigService();
        ReflectionTestUtils.setField(controller, "systemConfigService", systemConfigService);
    }

    @SuppressWarnings("unchecked")
    private static int errno(Object response) {
        return (Integer) ((Map<String, Object>) response).get("errno");
    }

    @Test
    public void negativeFreightValuesAreRejected() {
        String body = "{\"litemall_express_freight_min\":\"-88\",\"litemall_express_freight_value\":\"-8\"}";

        assertEquals(402, errno(controller.updateExpress(body)));
        assertNull(systemConfigService.captured, "负数配置不应落库");
    }

    @Test
    public void negativeFreightThresholdIsRejected() {
        String body = "{\"litemall_express_freight_min\":\"-88\"}";

        assertEquals(402, errno(controller.updateExpress(body)));
        assertNull(systemConfigService.captured);
    }

    @Test
    public void nonNumericFreightIsRejected() {
        String body = "{\"litemall_express_freight_value\":\"abc\"}";

        assertEquals(402, errno(controller.updateExpress(body)));
        assertNull(systemConfigService.captured);
    }

    @Test
    public void nullFreightIsRejected() {
        String body = "{\"litemall_express_freight_value\":null}";

        assertEquals(402, errno(controller.updateExpress(body)));
        assertNull(systemConfigService.captured);
    }

    @Test
    public void unrelatedConfigKeyIsRejected() {
        String body = "{\"litemall_mall_name\":\"hijacked\"}";

        assertEquals(401, errno(controller.updateExpress(body)));
        assertNull(systemConfigService.captured);
    }

    @Test
    public void malformedBodyIsRejected() {
        assertEquals(401, errno(controller.updateExpress("not-json")));
        assertNull(systemConfigService.captured);
    }

    @Test
    public void validNonNegativeFreightIsAccepted() {
        String body = "{\"litemall_express_freight_min\":\"88\",\"litemall_express_freight_value\":\"8.50\"}";

        assertEquals(0, errno(controller.updateExpress(body)));
        assertEquals("88", systemConfigService.captured.get(SystemConfig.LITEMALL_EXPRESS_FREIGHT_MIN));
        assertEquals("8.50", systemConfigService.captured.get(SystemConfig.LITEMALL_EXPRESS_FREIGHT_VALUE));
    }
}
