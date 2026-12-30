package top.aiolife.relationship;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import top.aiolife.relationship.service.impl.RelationshipServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 关系模块基本测试
 */
class RelationshipServiceTest {

    @Test
    void 关联人物不存在时返回中文提示() {
        var driver = mock(Driver.class);
        var session = mock(Session.class);
        when(driver.session()).thenReturn(session);
        when(session.run(anyString(), anyMap())).thenReturn(mock(Result.class));
        var service = new RelationshipServiceImpl(null, null, driver);
        var error = assertThrows(
                IllegalArgumentException.class, () -> service.createRelationship(null, 1L, "source", "target"));
        assertEquals("关联的人物不存在或无权操作", error.getMessage());
    }

    @Test
    void testIdGeneration() {
        // 测试 UUID 生成
        String id = UUID.randomUUID().toString();
        assertNotNull(id);
        assertEquals(36, id.length());
    }

    @Test
    void testLocalDateTimeFormatting() {
        // 测试日期格式化
        LocalDateTime now = LocalDateTime.now();
        String formatted = now.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        assertNotNull(formatted);
        assertTrue(formatted.contains("-"));
    }

    @Test
    void testMapCreation() {
        // 测试 Map 构建
        Map<String, Object> map = new HashMap<>();
        map.put("id", "test-id");
        map.put("name", "张三");
        map.put("age", 25);

        assertEquals("test-id", map.get("id"));
        assertEquals("张三", map.get("name"));
        assertEquals(25, map.get("age"));
    }
}
