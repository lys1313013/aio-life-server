package top.aiolife.capture;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.capture.service.CaptureRequests;
import top.aiolife.capture.service.CaptureValues;
import top.aiolife.capture.service.PurchaseCaptureService;
import top.aiolife.capture.service.PurchaseSourceGuard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class CaptureValidationTest {
    private final ObjectMapper json = JsonMapper.builderWithJackson2Defaults().build();
    private final PurchaseCaptureService service =
            new PurchaseCaptureService(null, null, null, null, null, json, mock(PurchaseSourceGuard.class), null);

    private ObjectNode order() throws Exception {
        return (ObjectNode) json.readTree("""
                        {"platform":"jd","orderNo":"1234","sourceUrl":"https://details.jd.com/normal/item.action?orderid=1234&PassKey=PRIVATE#private","orderStatus":"paid","paidAmount":"10.01","paidAt":"2026-10-22 12:30:00","items":[{"sourceItemId":"line1","title":"模拟商品","quantity":3,"paidAmount":"10.01"}]}
                        """);
    }

    @Test
    void 私密参数被移除且保留来源身份() throws Exception {
        var out = service.normalize(order(), true);
        assertEquals(
                "https://details.jd.com/normal/item.action?orderid=1234",
                out.path("sourceUrl").asString());
        assertFalse(out.toString().contains("PRIVATE"));
    }

    @Test
    void 金额不接受浮点科学计数法负数或超精度() throws Exception {
        for (String value : new String[] {"-1", "1.001", "1e2", "999999999.99", "NaN"}) {
            var input = order();
            input.put("paidAmount", value);
            assertThrows(RuntimeException.class, () -> service.normalize(input, true));
        }
        var input = order();
        input.put("paidAmount", 10.01);
        assertThrows(RuntimeException.class, () -> service.normalize(input, true));
    }

    @Test
    void 长ID只接受字符串且可选字段区分缺省空值和错误类型() {
        var input = json.createObjectNode();
        assertNull(CaptureValues.id(input, "id", false));
        assertNull(CaptureValues.id(input.putNull("id"), "id", false));
        assertThrows(ResponseStatusException.class, () -> CaptureValues.id(input, "id", true));
        input.put("id", Long.toString(Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, CaptureValues.id(input, "id", true));
        input.put("id", Long.MAX_VALUE);
        assertThrows(ResponseStatusException.class, () -> CaptureValues.id(input, "id", true));
        input.putArray("id");
        assertThrows(ResponseStatusException.class, () -> CaptureValues.id(input, "id", false));
    }

    @Test
    void 单行多件直接采用订单实付且忽略原先的行金额() throws Exception {
        var input = order();
        var line = (ObjectNode) input.path("items").get(0);
        input.put("paidAmount", "0.00");
        assertEquals(
                "0.00", service.normalize(input, true).at("/items/0/paidAmount").asString());
        line.remove("paidAmount");
        input.put("paidAmount", "14.56");
        assertEquals(
                "14.56",
                service.normalize(input, false).at("/items/0/paidAmount").asString());
        assertEquals(
                "14.56",
                service.normalize(input, true).at("/items/0/paidAmount").asString());
        input.remove("paidAmount");
        assertThrows(ResponseStatusException.class, () -> service.normalize(input, true));
    }

    @Test
    void 仅多行订单的预览需要核对分摊合计() throws Exception {
        var input = order();
        input.remove("paidAmount");
        var single = service.preview(1L, input);
        assertFalse(single.at("/draft/items/0").has("paidAmount"));
        assertTrue(single.path("warnings").toString().contains("未识别实付金额"));
        assertFalse(single.path("warnings").toString().contains("分摊"));

        input.put("paidAmount", "10.01");
        ((ArrayNode) input.get("items"))
                .addObject()
                .put("sourceItemId", "line2")
                .put("title", "另一件商品")
                .put("quantity", 1)
                .put("paidAmount", "0.01");
        assertTrue(service.preview(1L, input).path("warnings").toString().contains("分摊"));
        input.put("paidAmount", "10.02");
        assertFalse(service.preview(1L, input).path("warnings").toString().contains("分摊"));
    }

    @Test
    void 重复商品身份和分摊不匹配被拒绝() throws Exception {
        var input = order();
        ((ArrayNode) input.get("items")).add(input.get("items").get(0).deepCopy());
        assertThrows(RuntimeException.class, () -> service.normalize(input, true));
        var other = order();
        var second = ((ArrayNode) other.get("items"))
                .addObject()
                .put("sourceItemId", "line2")
                .put("title", "另一件商品")
                .put("quantity", 1);
        assertThrows(ResponseStatusException.class, () -> service.normalize(other, true));
        second.put("paidAmount", "0.01");
        assertThrows(ResponseStatusException.class, () -> service.normalize(other, true));
        other.put("paidAmount", "10.02");
        assertEquals(
                "0.01", service.normalize(other, true).at("/items/1/paidAmount").asString());
    }

    @Test
    void 逐件尾差相加保持订单精确到分() {
        assertEquals(new BigDecimal("3.34"), PurchaseCaptureService.unitPrice(new BigDecimal("10.01"), 3, 1));
        assertEquals(new BigDecimal("3.34"), PurchaseCaptureService.unitPrice(new BigDecimal("10.01"), 3, 2));
        assertEquals(new BigDecimal("3.33"), PurchaseCaptureService.unitPrice(new BigDecimal("10.01"), 3, 3));
    }

    @Test
    void 日期必须真实且类型严格() {
        var n = json.createObjectNode().put("paidAt", "2026-02-30 12:00:00");
        assertThrows(RuntimeException.class, () -> CaptureValues.date(n, "paidAt", true));
    }

    @Test
    void 来源只能是所选平台且拒绝凭据与端口() throws Exception {
        for (String url : new String[] {
            "https://evil.example/x",
            "https://jd.com.evil.example/x",
            "https://user:pass@details.jd.com/x",
            "https://details.jd.com:8443/x",
            "http://details.jd.com/x"
        }) {
            var n = order();
            n.put("sourceUrl", url);
            assertThrows(RuntimeException.class, () -> service.normalize(n, true));
        }
    }

    @Test
    void 幂等指纹忽略对象键顺序保留数组顺序() throws Exception {
        var requests = new CaptureRequests(null, json);
        assertEquals(
                requests.hash(json.readTree("{\"a\":1,\"b\":2}")), requests.hash(json.readTree("{\"b\":2,\"a\":1}")));
        assertNotEquals(requests.hash(json.readTree("[1,2]")), requests.hash(json.readTree("[2,1]")));
    }
}
