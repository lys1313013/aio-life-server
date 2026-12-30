package top.aiolife.capture;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.capture.service.CaptureRequests;
import top.aiolife.capture.service.CaptureSecurity;
import top.aiolife.capture.service.PurchaseCaptureService;
import top.aiolife.capture.service.PurchaseSourceGuard;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.wardrobe.mapper.WardrobeItemMapper;
import top.aiolife.wardrobe.pojo.entity.WardrobeItemEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TaobaoProductCaptureTest {
    private final JsonMapper json = JsonMapper.builderWithJackson2Defaults().build();
    private final IDeviceMapper devices = mock(IDeviceMapper.class);
    private final WardrobeItemMapper wardrobe = mock(WardrobeItemMapper.class);
    private final CaptureRequests requests = mock(CaptureRequests.class);
    private final PurchaseCaptureService service = new PurchaseCaptureService(
            devices,
            mock(RecordImageService.class),
            wardrobe,
            new CaptureSecurity(null, null, null),
            requests,
            json,
            new PurchaseSourceGuard(null, null, null, null),
            null);

    private ObjectNode product() {
        return (ObjectNode) json.readTree("""
                {"platform":"taobao","sourceUrl":"https://detail.tmall.com/item.htm?id=90071992547409939",
                 "orderStatus":"unknown","items":[{"sourceItemId":"item","sku":"90071992547409939",
                 "title":"测试商品","quantity":1}]}
                """);
    }

    private void commit(ObjectNode product, String kind) {
        var request = json.createObjectNode().put("idempotencyKey", "test").put("amountConfirmed", true);
        request.set("order", product);
        request.putArray("assets")
                .addObject()
                .put("kind", kind)
                .put("sourceItemId", "item")
                .put("unitIndex", 1);
        when(requests.finish(isNull(), any())).thenAnswer(call -> call.getArgument(1));
        assertEquals(1, service.commit(1L, request).path("createdCount").intValue());
    }

    @Test
    void productWithoutPriceOrOrderKeepsOnlyProductSource() {
        assertFalse(service.preview(1L, product()).path("draft").has("orderNo"));
        doAnswer(call -> {
                    WardrobeItemEntity row = call.getArgument(0);
                    assertNull(row.getPurchasePrice());
                    assertNull(row.getSourceOrderId());
                    assertNull(row.getSourceItemId());
                    assertNull(row.getSourceUnitIndex());
                    assertEquals("90071992547409939", row.getSourceProductId());
                    row.setId(51L);
                    return 1;
                })
                .when(wardrobe)
                .insert(any(WardrobeItemEntity.class));
        commit(product(), "wardrobe");
    }

    @Test
    void deviceAllowsExplicitZeroAndPurchaseDate() {
        var input = product().put("paidAmount", "0.00").put("paidAt", "2026-01-02 00:00:00");
        ((ObjectNode) input.path("items").get(0)).put("paidAmount", "0.00");
        doAnswer(call -> {
                    DeviceEntity row = call.getArgument(0);
                    assertNull(row.getSourceOrderId());
                    assertEquals("taobao", row.getSourcePlatform());
                    assertEquals(new BigDecimal("0.00"), row.getPurchasePrice());
                    assertEquals(LocalDate.of(2026, 1, 2), row.getPurchaseDate());
                    row.setId(52L);
                    return 1;
                })
                .when(devices)
                .insert(any(DeviceEntity.class));
        commit(input, "device");
    }

    @Test
    void 生活用品拒绝无效日期周期状态和其他入口的字段() {
        for (var fields : new ObjectNode[] {
            json.createObjectNode().put("status", "0"),
            json.createObjectNode().put("status", 4),
            json.createObjectNode().put("typeId", 123),
            json.createObjectNode().put("categoryId", "123"),
            json.createObjectNode().put("startDate", "2026-02-29"),
            json.createObjectNode().put("replacementDays", 0),
            json.createObjectNode().put("afterOpenMonths", 1201),
            json.createObjectNode().put("name", "长".repeat(101))
        }) {
            var request = json.createObjectNode().put("idempotencyKey", "test").put("amountConfirmed", true);
            request.set("order", product());
            request.putArray("assets")
                    .addObject()
                    .put("kind", "household")
                    .put("sourceItemId", "item")
                    .put("unitIndex", 1)
                    .set("fields", fields);
            assertThrows(ResponseStatusException.class, () -> service.commit(1L, request), fields.toString());
        }
    }

    @Test
    void onlyOneMatchingProductCanOmitOrderId() {
        for (String url : new String[] {
            "https://trade.tmall.com/detail/orderDetail.htm",
            "https://detail.tmall.com/item.htm?id=99",
            "https://item.taobao.com/item.htm?id=90071992547409939&track=value",
            "https://detail.tmall.com.invalid/item.htm?id=90071992547409939"
        }) {
            assertThrows(
                    ResponseStatusException.class,
                    () -> service.normalize(product().put("sourceUrl", url), true));
        }
        var two = product();
        ((ObjectNode) two.path("items").get(0)).put("quantity", 2);
        assertThrows(ResponseStatusException.class, () -> service.normalize(two, true));
        assertThrows(
                ResponseStatusException.class, () -> service.normalize(product().put("orderNo", "123"), true));
        assertThrows(
                ResponseStatusException.class, () -> service.normalize(product().put("paidAmount", "0"), true));
    }
}
