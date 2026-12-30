package top.aiolife.database;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.builder.xml.XMLIncludeTransformer;
import org.apache.ibatis.builder.xml.XMLMapperEntityResolver;
import org.apache.ibatis.parsing.XPathParser;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.record.mapper.ITimeTrackerCategoryMapper;
import top.aiolife.record.mapper.UserDictDataMapper;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.system.mapper.UserMenuHiddenMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LockQueryMappingTest {
    private static final Pattern LOCK = Pattern.compile(
            "\\b(?:FOR\\s+(?:(?:NO\\s+)?KEY\\s+)?(?:UPDATE|SHARE)|pg_(?:try_)?advisory_(?:xact_)?lock(?:_shared)?)\\b",
            Pattern.CASE_INSENSITIVE);

    @Autowired
    SqlSessionFactory sessions;

    @Test
    @Transactional
    void 同一事务重复加锁必须重新查库并保留过滤和排序(
            @Autowired JdbcTemplate jdbc,
            @Autowired UserMenuHiddenMapper menus,
            @Autowired ITimeTrackerCategoryMapper categories,
            @Autowired UserDictDataMapper dictionaries) {
        long id = IdWorker.getId();
        long other = IdWorker.getId();
        String type = "lock_test_" + id;
        jdbc.update("INSERT INTO sys_user (id, username, nickname) VALUES (?, ?, ?)", id, type, type);
        jdbc.update("INSERT INTO time_tracker_category (id, user_id) VALUES (?, ?)", id, id);
        jdbc.update("""
                INSERT INTO user_dict_data (id, dict_type, sort_order, user_id, parent_id)
                VALUES (?, ?, 20, NULL, ?), (?, ?, 10, NULL, NULL), (?, ?, 0, ?, NULL)
                """, id, type, other, other, type, IdWorker.getId(), type, id);

        assertEquals(id, menus.lockUser(id));
        assertTrue(categories.lockHierarchy().contains(id));
        var rows = dictionaries.lockPublicOrder(type);
        assertEquals(
                List.of(other, id), rows.stream().map(UserDictDataEntity::getId).toList());
        assertEquals(other, rows.getLast().getParentId());
        assertEquals(20, rows.getLast().getSortOrder());

        // JDBC 夹具不会主动清空 MyBatis 会话缓存。每次变更后立即复用相同参数。
        jdbc.update("UPDATE user_dict_data SET is_deleted = 1 WHERE id = ?", id);
        assertEquals(
                List.of(other),
                dictionaries.lockPublicOrder(type).stream()
                        .map(UserDictDataEntity::getId)
                        .toList());
        categories.lockHierarchy();
        jdbc.update("UPDATE time_tracker_category SET is_deleted = 1 WHERE id = ?", id);
        assertFalse(categories.lockHierarchy().contains(id));
        assertEquals(id, menus.lockUser(id));
        jdbc.update("UPDATE sys_user SET is_deleted = 1 WHERE id = ?", id);
        assertNull(menus.lockUser(id));
    }

    @Test
    void 所有锁查询均刷新会话缓存且不使用二级缓存() throws Exception {
        var configuration = sessions.getConfiguration();
        Set<String> locks = new TreeSet<>();
        for (var mapper : configuration.getMapperRegistry().getMappers()) {
            for (var method : mapper.getDeclaredMethods()) {
                for (var select : method.getAnnotationsByType(Select.class)) {
                    if (LOCK.matcher(String.join(" ", select.value())).find()) {
                        locks.add(mapper.getName() + "." + method.getName());
                    }
                }
            }
        }
        collectXmlLocks(configuration, locks);
        assertTrue(
                locks.containsAll(Set.of(
                        ITimeTrackerCategoryMapper.class.getName() + ".lockHierarchy",
                        UserDictDataMapper.class.getName() + ".lockPublicOrder",
                        UserMenuHiddenMapper.class.getName() + ".lockUser")),
                "关键锁查询必须存在");
        var violations = locks.stream()
                .filter(id -> {
                    var statement = configuration.getMappedStatement(id);
                    return statement.isUseCache() || !statement.isFlushCacheRequired();
                })
                .toList();
        assertTrue(violations.isEmpty(), () -> "锁查询需 useCache=false 且 flushCache=true：" + violations);
    }

    /** 展开 include，并检查动态分支里的锁，避免绑定一组示例参数时遗漏其他分支。 */
    private static void collectXmlLocks(Configuration configuration, Set<String> locks) throws Exception {
        var resolver = new PathMatchingResourcePatternResolver();
        for (var resource : resolver.getResources("classpath*:mapper/**/*.xml")) {
            try (var input = resource.getInputStream()) {
                var parser = new XPathParser(input, true, configuration.getVariables(), new XMLMapperEntityResolver());
                var namespace = parser.evalString("/mapper/@namespace");
                var assistant = new MapperBuilderAssistant(configuration, resource.getDescription());
                assistant.setCurrentNamespace(namespace);
                var includes = new XMLIncludeTransformer(configuration, assistant);
                for (var select : parser.evalNodes("/mapper/select")) {
                    includes.applyIncludes(select.getNode());
                    if (LOCK.matcher(select.getNode().getTextContent()).find()) {
                        locks.add(namespace + "." + select.getStringAttribute("id"));
                    }
                }
            }
        }
    }
}
