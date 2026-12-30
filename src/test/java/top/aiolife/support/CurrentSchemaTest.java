package top.aiolife.support;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrentSchemaTest {
    @Test
    void table_采集表包含完整来源定位且不重复已有列() throws IOException {
        for (String table : List.of("device", "wardrobe_item")) {
            String sql = CurrentSchema.table(table);
            for (String column : List.of(
                    "source_platform", "source_order_id", "source_product_id", "source_item_id", "source_unit_index")) {
                long definitions = Pattern.compile("(?m)^\\s*\"" + column + "\"\\s")
                        .matcher(sql)
                        .results()
                        .count();
                assertEquals(1, definitions, table + "." + column);
            }
            assertTrue(sql.toLowerCase(Locale.ROOT).contains("\"source_item_id\" varchar(128)"));
            assertTrue(sql.toLowerCase(Locale.ROOT).contains("\"source_unit_index\" integer"));
            assertTrue(sql.indexOf("\"source_product_id\"") < sql.indexOf("\"source_item_id\""));
            assertTrue(sql.indexOf("\"source_item_id\"") < sql.indexOf("\"source_unit_index\""));
        }
    }

    @Test
    void table_建表定义包含当前字典字段() throws IOException {
        String wardrobe = CurrentSchema.table("wardrobe_item");
        assertTrue(wardrobe.contains("\"remark\""));
        assertFalse(wardrobe.contains("\"memo\""));

        String dictionary = CurrentSchema.table("sys_dict_data");
        assertTrue(dictionary.contains("\"sort_order\""));
        assertTrue(dictionary.contains("\"is_enabled\" SMALLINT DEFAULT 1 NOT NULL"));
        assertTrue(dictionary.contains("\"dict_type_id\""));
        assertFalse(dictionary.contains("\"dict_code\""));
        assertFalse(dictionary.contains("\"dict_id\""));
        assertFalse(dictionary.contains("\"dict_sort\""));
        assertFalse(dictionary.contains("\"dict_type\""));
        assertFalse(dictionary.contains("\"status\""));
        assertFalse(dictionary.contains("\"source_item_id\""));

        String dictionaryType = CurrentSchema.table("sys_dict_type");
        assertTrue(Pattern.compile("(?m)^  \"id\" BIGINT(?: CONSTRAINT \"[^\"]+\")? NOT NULL,")
                .matcher(dictionaryType)
                .find());
        assertFalse(dictionaryType.contains("\"dict_id\""));
    }

    @Test
    void h2Table_保留新增列且只移除表选项() throws IOException {
        String sql = CurrentSchema.h2Table("device");
        assertTrue(sql.contains("\"source_item_id\""));
        assertTrue(sql.contains("\"source_unit_index\""));
        assertTrue(sql.contains("PRIMARY KEY (\"id\")"));
        assertFalse(sql.contains("ENGINE="));
    }

    @Test
    void table_应用时长与起止列改名() throws IOException {
        String record = CurrentSchema.table("time_record");
        assertTrue(record.contains("\"start_minute\""));
        assertTrue(record.contains("\"end_minute\""));
        assertTrue(record.contains("\"duration_minutes\""));
        assertFalse(record.contains("\"start_time\""));

        String video = CurrentSchema.table("b_video");
        assertTrue(video.contains("\"duration_seconds\""));
        assertTrue(video.contains("\"watched_duration_seconds\""));
        assertFalse(video.contains("\"watched_duration\""));

        assertTrue(CurrentSchema.table("event_record").contains("\"duration_minutes\""));
    }

    @Test
    void table_用户表不包含历史头像指针() throws IOException {
        String user = CurrentSchema.table("sys_user");
        assertFalse(user.contains("\"avatar_file_id\""));
        assertTrue(user.contains("\"nickname\""));
        assertTrue(user.contains("\"email\""));
        assertFalse(CurrentSchema.h2Table("sys_user").contains("\"avatar_file_id\""));
    }

    @Test
    void table_无条件建表语句同样属于当前结构() throws IOException {
        String sql = CurrentSchema.table("device_expense");
        assertTrue(sql.startsWith("CREATE TABLE \"device_expense\""));
        assertTrue(sql.contains("\"expense_id\" BIGINT NOT NULL"));
    }
}
