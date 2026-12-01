package top.aiolife.export;

import top.aiolife.support.AttachmentDatabaseFixture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;

import top.aiolife.export.dataset.AttachmentDatasets;
import top.aiolife.export.dataset.ExportDataset;
import top.aiolife.export.dataset.ExportDatasetRegistry;
import top.aiolife.export.mapper.ExportDatasetMapper;
import top.aiolife.export.mapper.ExportDatasetSql;
import top.aiolife.export.mapper.SqlDatasetDefinition;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

class ExportDatasetRegistryTest extends AttachmentDatabaseFixture {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void 所有物理表必须明确登记导出或排除且秘密字段不会自动暴露() throws Exception {
        List<SqlDatasetDefinition> datasets =
                json.readValue(
                        Files.readString(Path.of("src/main/resources/export/datasets.json")),
                        new TypeReference<>() {});
        Map<String, String> excluded =
                json.readValue(
                        Files.readString(Path.of("src/main/resources/export/excluded-tables.json")),
                        new TypeReference<>() {});
        Set<String> classified = new HashSet<>(excluded.keySet());
        for (var item : datasets) {
            assertTrue(classified.add(item.table()), "Duplicate classification: " + item.table());
            assertNotNull(
                    item.columns().stream()
                            .filter(c -> c.key().equals("id"))
                            .findFirst()
                            .orElse(null));
            for (var column : item.columns())
                assertFalse(
                        Set.of(
                                        "password",
                                        "secondary_password",
                                        "access_token",
                                        "access_token_ciphertext",
                                        "api_key",
                                        "api_key_hash",
                                        "key_prefix",
                                        "salt",
                                        "card_no_ciphertext",
                                        "card_no_fingerprint",
                                        "app_secret_ciphertext",
                                        "meta_fields")
                                .contains(column.key()),
                        item.key() + "." + column.key());
        }
        var tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = current_schema() AND table_type = 'BASE TABLE'
                """, String.class);
        for (var table : tables) {
            assertTrue(classified.contains(table), "Missing classification: " + table);
        }
    }

    @Test
    void 反馈回复附件和站内消息不出现在目录且无法指定导出() throws Exception {
        var mapper = mock(ExportDatasetMapper.class);
        var registry = new ExportDatasetRegistry(json, mapper, List.of(new AttachmentDatasets(mapper)));
        var keys = registry.all().stream().map(ExportDataset::key).toList();
        for (String key : List.of("feedback", "feedback_comment", "files_feedback", "message")) {
            assertFalse(keys.contains(key), key);
            assertThrows(IllegalArgumentException.class, () -> registry.resolve(List.of("memo", key)), key);
        }
        assertTrue(keys.containsAll(List.of("memo", "files_movie")));
    }

    @Test
    void 每个业务字段都必须显式导出或说明排除原因() throws Exception {
        List<SqlDatasetDefinition> datasets =
                json.readValue(
                        Files.readString(Path.of("src/main/resources/export/datasets.json")),
                        new TypeReference<>() {});
        Map<String, Map<String, String>> excluded =
                json.readValue(
                        Files.readString(
                                Path.of("src/main/resources/export/excluded-columns.json")),
                        new TypeReference<>() {});
        for (var dataset : datasets) {
            var actual = new HashSet<>(jdbc.queryForList("""
                    SELECT column_name FROM information_schema.columns
                    WHERE table_schema = current_schema() AND table_name = ?
                    """, String.class, dataset.table()));
            Set<String> classified = new HashSet<>();
            dataset.columns().forEach(column -> classified.add(column.key()));
            var omissions = excluded.getOrDefault(dataset.table(), Map.of());
            omissions.forEach(
                    (key, reason) -> {
                        assertTrue(
                                classified.add(key),
                                "Duplicate field classification: " + dataset.table() + "." + key);
                        assertFalse(reason.isBlank());
                    });
            assertEquals(actual, classified, "Unclassified or obsolete fields: " + dataset.table());
        }
    }

    @Test
    void 关联读取绑定所有者且拒绝动态标识符注入() throws Exception {
        List<SqlDatasetDefinition> datasets =
                json.readValue(
                        Files.readString(Path.of("src/main/resources/export/datasets.json")),
                        new TypeReference<>() {});
        var link =
                datasets.stream()
                        .filter(d -> d.key().equals("device_expense"))
                        .findFirst()
                        .orElseThrow();
        String sql =
                ExportDatasetSql.select(
                        Map.of("definition", link, "ownerId", 7L, "cursor", "1", "limit", 500));
        assertEquals(3, sql.split("#\\{ownerId}", -1).length - 1);
        assertFalse(sql.contains("= 7"));
        assertTrue(sql.contains("d.is_deleted = 0"));
        assertTrue(sql.contains("d.id > #{cursor}"));
        assertThrows(
                IllegalArgumentException.class,
                () -> SqlDatasetDefinition.identifier("user; DROP TABLE user"));
    }
}
