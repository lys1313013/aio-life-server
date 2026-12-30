package top.aiolife.wardrobe;

import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.exc.InvalidNullException;
import top.aiolife.config.JsonConfig;
import top.aiolife.wardrobe.convertor.WardrobeApiConvertor;
import top.aiolife.wardrobe.pojo.req.WardrobeCategorySaveReq;
import top.aiolife.wardrobe.pojo.req.WardrobeItemSaveReq;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WardrobeUpdateFieldsTest {
    @Test
    void 非空字段可以省略但不能显式置空() throws Exception {
        var json = JsonConfig.apiMapper();
        var item = WardrobeApiConvertor.INSTANCE.fromWardrobeItemSaveReq(
                json.readValue("{\"purchasePrice\":null}", WardrobeItemSaveReq.class));
        assertTrue(item.hasField("purchasePrice"));
        assertFalse(item.hasField("season"));
        assertFalse(item.hasField("fileId"));
        for (String field : List.of("name", "isPinned", "rating", "status")) {
            assertThrows(
                    InvalidNullException.class,
                    () -> json.readValue("{\"" + field + "\":null}", WardrobeItemSaveReq.class));
        }
        assertThrows(
                InvalidNullException.class,
                () -> json.readValue("{\"name\":\"上衣\",\"sortOrder\":null}", WardrobeCategorySaveReq.class));
    }
}
