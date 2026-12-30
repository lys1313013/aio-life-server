package top.aiolife.core;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import tools.jackson.databind.exc.InvalidNullException;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.record.mcp.req.GoalProgressUpdateMcpReq;
import top.aiolife.record.mcp.req.TaskUpdateMcpReq;
import top.aiolife.record.mcp.req.TimeRecordUpdateMcpReq;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.req.TimeRecordUpdateReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateFieldsTest {
    private final JsonMapper json = JsonConfig.apiMapper();

    @Test
    void 只记录实际属性且不接受客户端提供的标记() throws Exception {
        var omitted = json.readValue("{\"providedFields\":[\"endDate\"]}", DeviceUpdateReq.class);
        var clear = json.readValue("{\"endDate\":null}", DeviceUpdateReq.class);
        assertFalse(omitted.hasField("endDate"));
        assertTrue(clear.hasField("endDate"));
        assertNotEquals(omitted, clear);
        assertFalse(json.valueToTree(clear).has("providedFields"));
    }

    @Test
    void 实体夹具省略空属性而显式传入的空值保留() {
        var device = new DeviceEntity();
        device.setRating(0);
        var omitted = ApiRequestFixtures.request(device, DeviceUpdateReq.class);
        assertEquals(0, omitted.getRating());
        assertFalse(omitted.hasField("endDate"));
        var clear = ApiRequestFixtures.request(Collections.singletonMap("endDate", null), DeviceUpdateReq.class);
        assertTrue(clear.hasField("endDate"));
    }

    @Test
    void 转换后用请求字段覆盖映射器产生的默认标记() throws Exception {
        var input = json.readValue("{\"description\":null}", TimeRecordUpdateReq.class);
        var output = new TimeRecordReq();
        output.setExercises(null);
        output.copyProvidedFieldsFrom(input);
        assertTrue(output.hasField("description"));
        assertFalse(output.hasField("exercises"));
        input.setTitle("后续操作");
        assertFalse(output.hasField("title"));
    }

    @Test
    void 不可清空的可选字段返回参数错误并标明字段() {
        var cause = assertThrows(
                InvalidNullException.class, () -> json.readValue("{\"rating\":null}", DeviceUpdateReq.class));
        var error = new HttpMessageNotReadableException("invalid", cause, new MockHttpInputMessage(new byte[0]));
        var response = new ExceptionHandle().handleUnreadableBody(error);
        assertEquals(ResponseCodeConst.PARAM_FAIL, response.getCode());
        assertEquals("rating 不能为 null", response.getMessage());
    }

    @Test
    void 工具的非空属性可省略但不能用空值占位() throws Exception {
        assertEquals(
                0, json.readValue("{\"priority\":0}", TaskUpdateMcpReq.class).getPriority());
        assertEquals(
                "",
                json.readValue("{\"description\":\"\"}", TimeRecordUpdateMcpReq.class)
                        .getDescription());
        assertThrows(InvalidNullException.class, () -> json.readValue("{\"status\":null}", TaskUpdateMcpReq.class));
        assertThrows(InvalidNullException.class, () -> json.readValue("{\"date\":null}", TimeRecordUpdateMcpReq.class));
        assertThrows(
                InvalidNullException.class,
                () -> json.readValue("{\"currentValue\":null}", GoalProgressUpdateMcpReq.class));
    }
}
