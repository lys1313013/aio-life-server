package top.aiolife.migration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 只连接测试自行创建的 PostgreSQL；不读取任何业务库连接。 */
class PostgresqlMigrationIT {
    @TempDir
    Path temporary;

    @Test
    void 初始化重复迁移增量事务回滚和结构预检() throws Exception {
        try (var container = new GenericContainer<>("postgres:18-alpine")
                .withEnv("POSTGRES_PASSWORD", "isolated-fixture")
                .withEnv("POSTGRES_DB", "fixture")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))
                .withStartupTimeout(Duration.ofMinutes(2))) {
            container.start();
            String url = "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/fixture";
            Path root = TestProject.copy(temporary);
            var configuration = Flyway.configure()
                    .dataSource(url, "postgres", "isolated-fixture")
                    .locations("filesystem:" + root.resolve("sql/migrations"))
                    .validateMigrationNaming(true)
                    .placeholderReplacement(false)
                    .callbacks(new MigrationGuard());
            var flyway = configuration.load();
            var pending = flyway.info().pending();
            assertTrue(pending.length > 0, "项目应包含可执行迁移");
            var latestVersion = pending[pending.length - 1].getVersion();
            assertNotNull(latestVersion);
            var beforeRemark = Flyway.configure()
                    .configuration(configuration)
                    .target("20261125.01")
                    .load();
            int beforeCount = beforeRemark.migrate().migrationsExecuted;
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-fixture");
                    var statement = connection.createStatement()) {
                statement.execute("INSERT INTO thought(id,user_id,content) VALUES (21,1,'模拟闪念'),(22,1,'无事件')");
                statement.execute("""
                        INSERT INTO thought_rela_event(id,thought_id,content,create_time,is_deleted) VALUES
                        (32,21,'第二条','2026-10-01',0),(31,21,'第一条','2026-10-01',0),
                        (30,21,'第三条','2026-10-02',0),(33,21,'已删除','2026-10-03',1)
                        """);
            }
            var titleQueue = Flyway.configure()
                    .configuration(configuration)
                    .target("20261201.01")
                    .load();
            int titleQueueCount = titleQueue.migrate().migrationsExecuted;
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-fixture");
                    var statement = connection.createStatement()) {
                statement.execute("""
                        INSERT INTO movie(id,user_id,type,title,douban_title_fetch_at,douban_title_fetch_attempts)
                        VALUES (81,1,1,'已有片名',CURRENT_TIMESTAMP,2)
                        """);
                statement.execute("""
                        INSERT INTO read_record(id,user_id,type,title,douban_title_fetch_at,douban_title_fetch_attempts)
                        VALUES (82,1,1,'已有书名',CURRENT_TIMESTAMP,3)
                        """);
            }
            var beforeLog = Flyway.configure()
                    .configuration(configuration)
                    .target("20261217.01")
                    .load();
            int beforeLogCount = beforeLog.migrate().migrationsExecuted;
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-fixture");
                    var statement = connection.createStatement()) {
                statement.execute("""
                        INSERT INTO sys_user(id, username, nickname, extra_data) VALUES
                        (91,'unchanged','甲','{}'),
                        (92,'renamed','乙','{"usernameChange":{"year":2026,"count":2},"other":{"nested":[1,true]}}'),
                        (93,'other','丙','{"usernameChange":{"year":2025,"count":3}}'),
                        (94,'untouched','丁','{"theme":"dark"}')
                        """);
                assertThrows(Exception.class, flyway::migrate);
                assertNull(SchemaSnapshot.rows(connection, "SELECT to_regclass('username_change_log')")
                        .getFirst()
                        .getFirst());
                assertEquals(
                        "2",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT extra_data #>> '{usernameChange,count}' FROM sys_user WHERE id=92")
                                .getFirst()
                                .getFirst());
                statement.execute("""
                        UPDATE sys_user SET extra_data='{"usernameChange":{"year":2025,"count":1}}' WHERE id=93
                        """);
            }
            var beforeWardrobe = Flyway.configure()
                    .configuration(configuration)
                    .target("20261219.01")
                    .load();
            int beforeWardrobeCount = beforeWardrobe.migrate().migrationsExecuted;
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-fixture");
                    var statement = connection.createStatement()) {
                statement.execute("INSERT INTO wardrobe_category(id,name,user_id,parent_id) VALUES(901,'个人分类',91,1)");
                int beforeHousehold = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.02")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                statement.execute(
                        "INSERT INTO user_dict_data(id,user_id,dict_type,dict_label) VALUES(917,91,'device_type','相机')");
                int beforeHouseholdIcon = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.04")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                assertEquals(
                        "lucide:shopping-bag",
                        SchemaSnapshot.rows(connection, "SELECT meta->>'icon' FROM sys_menu WHERE path='/household'")
                                .getFirst()
                                .getFirst());
                int beforeDeviceIcon = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.05")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                assertEquals(
                        "mdi:monitor-dashboard",
                        SchemaSnapshot.rows(
                                        connection, "SELECT meta->>'icon' FROM sys_menu WHERE path='/my-hub/device'")
                                .getFirst()
                                .getFirst());
                String deviceAttributes = """
                        SELECT meta - 'icon', COALESCE(icon_color, ''), visible_clients
                        FROM sys_menu WHERE path='/my-hub/device' AND is_deleted=0
                        """;
                assertEquals(
                        1,
                        statement.executeUpdate(
                                "UPDATE sys_menu SET icon_color='#6084B6' WHERE path='/my-hub/device' AND is_deleted=0"));
                var originalDevice = SchemaSnapshot.rows(connection, deviceAttributes);
                int beforeDeviceColor = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.06")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                assertEquals(
                        "svg:device-desktop-phone",
                        SchemaSnapshot.rows(
                                        connection, "SELECT meta->>'icon' FROM sys_menu WHERE path='/my-hub/device'")
                                .getFirst()
                                .getFirst());
                assertEquals(originalDevice, SchemaSnapshot.rows(connection, deviceAttributes));
                int beforeWechatRules = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.07")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                statement.execute("INSERT INTO user_dict_data(id,dict_type,dict_label) VALUES(918,'exp_type','模拟交通')");
                int beforeConditions = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.08")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                statement.execute("""
                        INSERT INTO user_dict_data(id,dict_type,dict_label,is_enabled) VALUES
                          (919,'exp_type','交通出行',1), (920,'exp_type','餐饮美食',0);
                        INSERT INTO wechat_bill_rule(id,keyword,expense_type_id,create_user,create_time,update_user,update_time,is_deleted)
                        VALUES (99,'高德打车',918,1,now(),1,now(),0),(100,'滴滴代驾',918,1,now(),1,now(),1)
                        """);
                int beforePin = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.11")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                for (String table : List.of("device", "wardrobe_item")) {
                    statement.execute("INSERT INTO " + table + "(id,user_id,name) VALUES(9921,1,'保留原记录')");
                }
                int beforeFinanceIcons = Flyway.configure()
                        .configuration(configuration)
                        .target("20261219.12")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                String financeAttributes = """
                        SELECT path, meta - 'icon', visible_clients, roles FROM sys_menu
                        WHERE path LIKE '/finance/%' ORDER BY path
                        """;
                String bankCard =
                        "SELECT to_jsonb(m) - 'search_keywords' FROM sys_menu m WHERE path='/finance/bank-cards'";
                var originalFinance = SchemaSnapshot.rows(connection, financeAttributes);
                var originalBankCard = SchemaSnapshot.rows(connection, bankCard);
                int beforeAchievements = Flyway.configure()
                        .configuration(configuration)
                        .target("20261220.01")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                String records = """
                        SELECT id, CASE WHEN id = 1510 THEN meta - 'icon' ELSE meta END
                        FROM sys_menu WHERE parent_id = 1500 AND id <> 1513 ORDER BY id
                        """;
                var originalRecords = SchemaSnapshot.rows(connection, records);
                int beforeRefund = Flyway.configure()
                        .configuration(configuration)
                        .target("20261220.02")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                statement.execute("""
                        INSERT INTO expense(id,user_id,expense_type_id,pay_type_id,expense_time,transaction_amount,bookkeeping_amount,remark)
                        VALUES (9922,1,81,1,now(),60,42.50,'保留手工调整')
                        """);
                int beforeMembershipPin = Flyway.configure()
                        .configuration(configuration)
                        .target("20261220.04")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                statement.execute("""
                        INSERT INTO membership_record(id,user_id,name,expiry_date,monthly_amount,auto_renew)
                        VALUES (9923,1,'已有订阅','2027-01-01',12.50,1)
                        """);
                int beforeMessageVisibility = Flyway.configure()
                        .configuration(configuration)
                        .target("20261220.05")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                statement.execute("""
                        INSERT INTO message(id,sender_id,receiver_id,type,title,is_read,is_deleted) VALUES
                          (9924,91,92,1,'保留私信',1,0), (9925,NULL,92,0,'已删除通知',0,1)
                        """);
                int beforeWear = Flyway.configure()
                        .configuration(configuration)
                        .target("20261220.07")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                assertEquals(originalRecords, SchemaSnapshot.rows(connection, records));
                assertEquals(
                        List.of(List.of("1510", "1500", "ph:trophy-duotone", "#C17A19")),
                        SchemaSnapshot.rows(connection, """
                                SELECT id, parent_id, meta->>'icon', icon_color
                                FROM sys_menu WHERE path='/my-hub/honor' AND is_deleted=0
                                """));
                statement.execute("""
                        INSERT INTO user_achievement(id,user_id,badge_code,progress,checked_at,unlocked_at,create_user,update_user)
                        VALUES (9926,91,'02',10,now(),now(),91,91)
                        """);
                int beforeRecordIcons = Flyway.configure()
                        .configuration(configuration)
                        .target("20261220.08")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                String recordAttributes = """
                        SELECT id, path, parent_id, roles, visible_clients, icon_color,
                               CASE WHEN path IN ('/record/anniversary','/my-hub/honor','/record/read','/record/movie',
                                                  '/record/password')
                                    THEN meta - 'icon' ELSE meta END
                        FROM sys_menu WHERE parent_id=1500 AND id <> 1514 ORDER BY id
                        """;
                var originalAttributes = SchemaSnapshot.rows(connection, recordAttributes);
                int beforeAdminCategories = Flyway.configure()
                        .configuration(configuration)
                        .target("20261224.01")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                String categoryRoutes = """
                        SELECT id, path, parent_id, roles, visible_clients, component, meta - 'hideInMenu'
                        FROM sys_menu WHERE id IN (1304,1903,1913) AND is_deleted=0 ORDER BY id
                        """;
                var originalCategories = SchemaSnapshot.rows(connection, categoryRoutes);
                statement.execute("""
                        INSERT INTO user_menu_hidden(id,user_id,menu_id)
                        VALUES (1,91,1304),(2,91,1903),(3,92,1913),(4,91,1904)
                        """);
                int beforePositiveIds = Flyway.configure()
                        .configuration(configuration)
                        .target("20261229.05")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                assertEquals(
                        List.of(List.of("unchanged", "0"), List.of("renamed", "2"), List.of("other", "1")),
                        SchemaSnapshot.rows(connection, """
                                SELECT u.username, COUNT(l.id) FROM sys_user u
                                LEFT JOIN username_change_log l ON l.user_id=u.id AND l.create_user=u.id
                                  AND l.change_year=CASE WHEN u.id=93 THEN 2025 ELSE 2026 END
                                  AND l.old_username IS NULL AND l.new_username IS NULL AND l.change_time IS NULL
                                WHERE u.id IN (91,92,93) GROUP BY u.id ORDER BY u.id
                                """));
                verifyIdUpgrade(
                        connection,
                        Flyway.configure()
                                .configuration(configuration)
                                .target("20261230.01")
                                .load());
                var removeMenu = Flyway.configure()
                        .configuration(configuration)
                        .target("20261230.02")
                        .load();
                String otherMenus = "SELECT * FROM sys_menu WHERE id <> 1903 ORDER BY id";
                var beforeRemoval = SchemaSnapshot.rows(connection, otherMenus);
                statement.execute("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES (99003,91,1903)");
                assertThrows(FlywayException.class, removeMenu::migrate);
                assertEquals(originalCategories, SchemaSnapshot.rows(connection, categoryRoutes));
                statement.execute("DELETE FROM user_secondary_lock_menu WHERE id=99003");
                assertEquals(1, removeMenu.migrate().migrationsExecuted);
                assertEquals(0, removeMenu.migrate().migrationsExecuted);
                statement.execute("""
                        INSERT INTO user_third_party_account(id,user_id,platform,access_token_ciphertext)
                        VALUES (99004,91,'weread','fixture-token')
                        """);
                var bindingStatus = Flyway.configure()
                        .configuration(configuration)
                        .target("20261230.03")
                        .load();
                assertEquals(1, bindingStatus.migrate().migrationsExecuted);
                assertEquals(0, bindingStatus.migrate().migrationsExecuted);
                assertEquals(List.of(List.of("1", "fixture-token")), SchemaSnapshot.rows(connection, """
                                SELECT is_enabled, access_token_ciphertext FROM user_third_party_account WHERE id=99004
                                """));
                assertThrows(
                        SQLException.class,
                        () -> statement.execute("UPDATE user_third_party_account SET is_enabled=2 WHERE id=99004"));
                statement.execute("DELETE FROM user_third_party_account WHERE id=99004");
                assertEquals(beforeRemoval, SchemaSnapshot.rows(connection, otherMenus));
                assertTrue(SchemaSnapshot.rows(
                                connection, "SELECT id FROM sys_menu WHERE id=1903 OR path='/system/user-dict'")
                        .isEmpty());
                int beforeProviderRemoval = Flyway.configure()
                        .configuration(configuration)
                        .target("20261231.01")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                var removeProviderMenu = Flyway.configure()
                        .configuration(configuration)
                        .target("20261231.02")
                        .load();
                String unrelatedMenus = "SELECT * FROM sys_menu WHERE id <> 1911 ORDER BY id";
                var preservedMenus = SchemaSnapshot.rows(connection, unrelatedMenus);
                statement.execute("INSERT INTO user_quick_nav(id,user_id,menu_id) VALUES (99005,91,1911)");
                statement.execute("INSERT INTO user_menu_hidden(id,user_id,menu_id) VALUES (99006,92,1911)");
                statement.execute("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES (99007,91,1911)");
                assertThrows(FlywayException.class, removeProviderMenu::migrate);
                assertEquals(List.of(List.of("1911")), SchemaSnapshot.rows(connection, """
                                SELECT m.id FROM sys_menu m JOIN user_quick_nav q ON q.menu_id=m.id
                                JOIN user_menu_hidden h ON h.menu_id=m.id WHERE m.id=1911
                                """));
                statement.execute("DELETE FROM user_secondary_lock_menu WHERE id=99007");
                assertEquals(1, removeProviderMenu.migrate().migrationsExecuted);
                assertEquals(0, removeProviderMenu.migrate().migrationsExecuted);
                assertEquals(preservedMenus, SchemaSnapshot.rows(connection, unrelatedMenus));
                assertTrue(SchemaSnapshot.rows(connection, """
                                SELECT id FROM sys_menu WHERE id=1911 OR path='/system/membership-providers'
                                UNION ALL SELECT id FROM user_quick_nav WHERE menu_id=1911
                                UNION ALL SELECT id FROM user_menu_hidden WHERE menu_id=1911
                                """).isEmpty());
                verifyDictionaryMenus(
                        connection,
                        Flyway.configure()
                                .configuration(configuration)
                                .target("20261231.03")
                                .load());
                assertEquals(List.of(List.of("1304"), List.of("1913")), SchemaSnapshot.rows(connection, """
                                SELECT id FROM sys_menu WHERE parent_id=1900 AND is_deleted=0
                                  AND roles='admin' AND visible_clients=3 AND meta->'hideInMenu'='true'::jsonb
                                ORDER BY id
                                """));
                int beforeFixed = Flyway.configure()
                        .configuration(configuration)
                        .target("20261231.04")
                        .load()
                        .migrate()
                        .migrationsExecuted;
                verifyFixedEntries(
                        connection,
                        Flyway.configure()
                                .configuration(configuration)
                                .target("20261231.05")
                                .load());
                assertEquals(
                        pending.length,
                        beforeCount
                                + titleQueueCount
                                + beforeLogCount
                                + beforeWardrobeCount
                                + beforeHousehold
                                + beforeHouseholdIcon
                                + beforeDeviceIcon
                                + beforeDeviceColor
                                + beforeWechatRules
                                + beforeConditions
                                + beforePin
                                + beforeFinanceIcons
                                + beforeAchievements
                                + beforeRefund
                                + beforeMembershipPin
                                + beforeMessageVisibility
                                + beforeWear
                                + beforeRecordIcons
                                + beforeAdminCategories
                                + beforePositiveIds
                                + beforeProviderRemoval
                                + beforeFixed
                                + 6
                                + flyway.migrate().migrationsExecuted);
                assertEquals(
                        List.of(List.of("1904")),
                        SchemaSnapshot.rows(
                                connection, "SELECT menu_id FROM user_menu_hidden WHERE user_id IN (91,92)"));
                assertEquals(originalAttributes, SchemaSnapshot.rows(connection, recordAttributes));
                assertEquals(
                        List.of(List.of("1514", "3", "my-hub/daily-status/index", "每日状态", "ph:calendar-dot-duotone")),
                        SchemaSnapshot.rows(connection, """
                                SELECT id, visible_clients, component, meta->>'title', meta->>'icon'
                                FROM sys_menu WHERE path='/record/daily-status' AND is_deleted=0 AND roles IS NULL
                                  AND parent_id=1500
                                """));
                assertEquals(
                        List.of(
                                List.of("/my-hub/honor", "ph:trophy-bold"),
                                List.of("/record/anniversary", "lucide:calendar-heart"),
                                List.of("/record/movie", "svg:watch-display-play"),
                                List.of("/record/password", "tabler:lock-password"),
                                List.of("/record/read", "mdi:book-open-page-variant-outline")),
                        SchemaSnapshot.rows(connection, """
                                SELECT path, meta->>'icon' FROM sys_menu
                                WHERE path IN ('/record/anniversary','/my-hub/honor','/record/read','/record/movie',
                                               '/record/password')
                                  AND is_deleted=0 ORDER BY path COLLATE "C"
                                """));
                assertEquals(
                        List.of(List.of("02", "10", "0")),
                        SchemaSnapshot.rows(
                                connection,
                                "SELECT badge_code, progress, is_worn FROM user_achievement WHERE id=9926"));
                assertEquals(
                        List.of(List.of("保留私信", "1", "0", "0", "0"), List.of("已删除通知", "0", "1", "0", "0")),
                        SchemaSnapshot.rows(connection, """
                                SELECT title,is_read,is_deleted,sender_hidden,receiver_hidden
                                FROM message WHERE id IN (9924,9925) ORDER BY id
                                """));
                for (String flag : List.of("sender_hidden", "receiver_hidden")) {
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> statement.execute("UPDATE message SET " + flag + "=2 WHERE id=9924"))
                                    .getSQLState());
                }
                assertEquals(
                        List.of(List.of("已有订阅", "12.50", "1", "0")),
                        SchemaSnapshot.rows(
                                connection,
                                "SELECT name,monthly_amount,auto_renew,is_pinned FROM membership_record WHERE id=9923"));
                assertEquals(1, statement.executeUpdate("UPDATE membership_record SET is_pinned=1 WHERE id=9923"));
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> statement.execute(
                                                "UPDATE membership_record SET is_pinned=2 WHERE id=9923"))
                                .getSQLState());
                assertEquals(
                        List.of(List.of("60.00", "42.50", "保留手工调整")),
                        SchemaSnapshot.rows(
                                connection,
                                "SELECT transaction_amount,bookkeeping_amount,remark FROM expense WHERE id=9922 AND refund_amount IS NULL"));
                assertEquals(
                        List.of(List.of("[]")),
                        SchemaSnapshot.rows(connection, "SELECT tag_ids::text FROM expense WHERE id=9922"));
                for (String invalid : List.of("{}", "[1]", "[null]", "[\"01\"]", "[[\"1\"]]")) {
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> statement.execute(
                                                    "UPDATE expense SET tag_ids='" + invalid + "' WHERE id=9922"))
                                    .getSQLState());
                }
                statement.execute("UPDATE expense SET refund_amount=60 WHERE id=9922");
                for (String invalid : List.of("-0.01", "60.01")) {
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> statement.execute(
                                                    "UPDATE expense SET refund_amount=" + invalid + " WHERE id=9922"))
                                    .getSQLState());
                }
                assertEquals(
                        List.of(List.of("1")),
                        SchemaSnapshot.rows(connection, "SELECT pay_type_id FROM expense WHERE id=9922"));
                assertEquals(
                        "23502",
                        assertThrows(
                                        SQLException.class,
                                        () -> statement.execute("UPDATE expense SET pay_type_id=NULL WHERE id=9922"))
                                .getSQLState());
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> statement.execute("UPDATE expense SET pay_type_id=0 WHERE id=9922"))
                                .getSQLState());
                statement.execute("DELETE FROM expense WHERE id=9922");
                assertEquals(
                        List.of(List.of("1513", "3", "my-hub/achievement/index", "成就图鉴", "ph:star-duotone")),
                        SchemaSnapshot.rows(connection, """
                                SELECT id, visible_clients, component, meta->>'title', meta->>'icon'
                                FROM sys_menu WHERE path='/profile/achievement' AND is_deleted=0 AND roles IS NULL
                                  AND parent_id IS NULL AND meta @> '{"hideInMenu":true}'
                                """));
                String award =
                        "INSERT INTO user_achievement (id,user_id,badge_code,progress,checked_at,create_user,update_user) "
                                + "VALUES (1,91,'01',0,now(),91,91)";
                statement.execute(award);
                assertEquals(
                        "23505",
                        assertThrows(SQLException.class, () -> statement.execute(award.replace("(1,91", "(2,91")))
                                .getSQLState());
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> statement.execute("UPDATE user_achievement SET seen_at=now() WHERE id=1"))
                                .getSQLState());
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> statement.execute("UPDATE user_achievement SET is_worn=1 WHERE id=1"))
                                .getSQLState());
                statement.execute("UPDATE user_achievement SET is_worn=1 WHERE id=9926");
                assertEquals(
                        "23505",
                        assertThrows(
                                        SQLException.class,
                                        () -> statement.execute(
                                                "UPDATE user_achievement SET unlocked_at=now(), is_worn=1 WHERE id=1"))
                                .getSQLState());
                statement.execute("DELETE FROM user_achievement WHERE id IN (1,9926)");
                String day =
                        "INSERT INTO achievement_day (id,user_id,platform,account_key,activity_date,activity_count,create_user,update_user) "
                                + "VALUES (1,91,'leetcode','account1',current_date,1,91,91)";
                statement.execute(day);
                assertEquals(
                        "23505",
                        assertThrows(SQLException.class, () -> statement.execute(day.replace("(1,91", "(2,91")))
                                .getSQLState());
                statement.execute(day.replace("(1,91", "(2,91").replace("account1", "account2"));
                statement.execute("DELETE FROM achievement_day WHERE id IN (1,2)");
                assertEquals(originalFinance, SchemaSnapshot.rows(connection, financeAttributes));
                assertEquals(originalBankCard, SchemaSnapshot.rows(connection, bankCard));
                assertEquals(
                        "true",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT (search_keywords ? '信用卡')::text FROM sys_menu WHERE path='/finance/bank-cards'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        List.of(
                                List.of("/finance/dashboard", "tabler:chart-donut-filled", "#7961D6"),
                                List.of("/finance/expense", "svg:finance-sack-minus", "#E07148"),
                                List.of("/finance/import", "svg:finance-bill-in", "#507FDC"),
                                List.of("/finance/income", "svg:finance-sack-plus", "#CE900C")),
                        SchemaSnapshot.rows(connection, """
                                SELECT path, meta->>'icon', icon_color FROM sys_menu
                                WHERE path IN ('/finance/dashboard','/finance/expense','/finance/import','/finance/income')
                                  AND is_deleted=0 ORDER BY path
                                """));
                for (String table : List.of("device", "wardrobe_item")) {
                    if ("wardrobe_item".equals(table)) {
                        assertEquals(
                                "1",
                                SchemaSnapshot.rows(connection, "SELECT status FROM wardrobe_item WHERE id=9921")
                                        .getFirst()
                                        .getFirst());
                        statement.execute("UPDATE wardrobe_item SET status='4' WHERE id=9921");
                        assertEquals(
                                "23514",
                                assertThrows(
                                                SQLException.class,
                                                () -> statement.execute(
                                                        "UPDATE wardrobe_item SET status='5' WHERE id=9921"))
                                        .getSQLState());
                    }
                    String read = "SELECT name,is_pinned,rating FROM " + table + " WHERE id=9921";
                    assertEquals(List.of(List.of("保留原记录", "0", "0")), SchemaSnapshot.rows(connection, read));
                    String update = "UPDATE " + table + " SET ";
                    statement.execute(update + "is_pinned=1,rating=5 WHERE id=9921");
                    for (String invalid : List.of("rating=-1", "rating=6", "is_pinned=2")) {
                        assertEquals(
                                "23514",
                                assertThrows(
                                                SQLException.class,
                                                () -> statement.execute(update + invalid + " WHERE id=9921"))
                                        .getSQLState());
                    }
                    assertEquals(List.of(List.of("保留原记录", "1", "5")), SchemaSnapshot.rows(connection, read));
                    statement.execute(update + "is_pinned=0,rating=0 WHERE id=9921");
                    assertEquals(List.of(List.of("保留原记录", "0", "0")), SchemaSnapshot.rows(connection, read));
                }
                assertEquals(
                        List.of(List.of("/system", "admin", "3", "system/wechat-bill-rules/index")),
                        SchemaSnapshot.rows(connection, """
                                SELECT p.path,m.roles,m.visible_clients,m.component
                                FROM sys_menu m JOIN sys_menu p ON p.id=m.parent_id
                                WHERE m.path='/system/wechat-bill-rules' AND m.is_deleted=0
                                """));
                assertEquals(
                        "模拟交通",
                        SchemaSnapshot.rows(connection, "SELECT dict_label FROM user_dict_data WHERE id=918")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        List.of(List.of("99", "918", "", "", "0"), List.of("100", "918", "", "", "1")),
                        SchemaSnapshot.rows(connection, """
                            SELECT id,expense_type_id,goods_keyword,transaction_type_keyword,is_deleted
                            FROM wechat_bill_rule WHERE keyword IN ('高德打车','滴滴代驾') ORDER BY id
                            """));
                assertEquals(
                        List.of(List.of("58")),
                        SchemaSnapshot.rows(
                                connection, "SELECT count(*) FROM wechat_bill_rule WHERE expense_type_id=919"));
                assertTrue(SchemaSnapshot.rows(connection, "SELECT id FROM wechat_bill_rule WHERE expense_type_id=920")
                        .isEmpty());
                assertEquals(List.of(List.of("919")), SchemaSnapshot.rows(connection, """
                            SELECT expense_type_id FROM wechat_bill_rule WHERE keyword='美团'
                              AND goods_keyword='乘车' AND transaction_type_keyword='商户消费'
                            """));
                try (var result = statement.executeQuery("""
                        INSERT INTO wechat_bill_rule(id, keyword, expense_type_id, create_user, update_user)
                        VALUES (101, '模拟审计时间', 918, 1, 1)
                        RETURNING create_time = LOCALTIMESTAMP, update_time = LOCALTIMESTAMP
                        """)) {
                    assertTrue(result.next());
                    assertTrue(result.getBoolean(1), "规则创建时间应默认为当前事务时间");
                    assertTrue(result.getBoolean(2), "规则更新时间应默认为当前事务时间");
                }
                assertEquals(List.of(List.of("svg:device-desktop-phone", "3")), SchemaSnapshot.rows(connection, """
                        SELECT meta->>'icon', visible_clients FROM sys_menu
                        WHERE path='/my-hub/device' AND is_deleted=0 AND icon_color IS NULL
                        """));
                assertTrue(SchemaSnapshot.rows(connection, """
                        SELECT id FROM sys_menu WHERE id IN (1303,1304,1508,1913,2000,2301,2304,9007199254740993)
                        """).isEmpty());
                assertEquals(
                        "相机",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT dict_label FROM user_dict_data WHERE id=917 AND parent_id IS NULL")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "口腔护理", SchemaSnapshot.rows(connection, """
                        SELECT p.dict_label FROM user_dict_data c JOIN user_dict_data p ON c.parent_id=p.id
                        WHERE c.dict_type='household_type' AND c.dict_label='牙膏' AND p.parent_id IS NULL
                        """).getFirst().getFirst());
                assertEquals(
                        List.of(List.of("3", "生活用品", "svg:household", "#687BD1")),
                        SchemaSnapshot.rows(connection, """
                                SELECT visible_clients, meta->>'title', meta->>'icon', icon_color
                                FROM sys_menu WHERE path='/household' AND is_deleted=0
                                """));
                assertEquals(
                        "个人分类",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT name FROM wardrobe_category WHERE user_id=91 AND parent_id=1")
                                .getFirst()
                                .getFirst());
            }
            assertEquals(latestVersion, flyway.info().current().getVersion());
            assertEquals(0, flyway.migrate().migrationsExecuted);
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-fixture")) {
                var snapshot = SchemaSnapshot.read(connection);
                assertEquals(
                        "已有片名",
                        SchemaSnapshot.rows(connection, "SELECT title FROM movie WHERE id=81")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "已有书名",
                        SchemaSnapshot.rows(connection, "SELECT title FROM read_record WHERE id=82")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "0", SchemaSnapshot.rows(connection, """
                        SELECT count(*) FROM information_schema.columns
                        WHERE table_schema=current_schema() AND table_name IN ('movie','read_record')
                          AND column_name IN ('douban_title_fetch_at','douban_title_fetch_attempts')
                        """).getFirst().getFirst());
                assertNull(SchemaSnapshot.rows(connection, "SELECT to_regclass('idx_movie_douban_title_fetch_due')")
                        .getFirst()
                        .getFirst());
                assertNull(
                        SchemaSnapshot.rows(connection, "SELECT to_regclass('idx_read_record_douban_title_fetch_due')")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "第一条\n第二条\n第三条",
                        SchemaSnapshot.rows(connection, "SELECT remark FROM thought WHERE id=21")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "",
                        SchemaSnapshot.rows(connection, "SELECT remark FROM thought WHERE id=22")
                                .getFirst()
                                .getFirst());
                assertNull(SchemaSnapshot.rows(connection, "SELECT to_regclass('thought_rela_event')")
                        .getFirst()
                        .getFirst());
                assertEquals(
                        "user_tag",
                        SchemaSnapshot.rows(connection, "SELECT to_regclass('user_tag')::text")
                                .getFirst()
                                .getFirst());
                assertEquals(List.of(List.of("92", "2"), List.of("93", "1")), SchemaSnapshot.rows(connection, """
                        SELECT user_id, COUNT(*) FROM username_change_log
                        WHERE user_id IN (92,93) AND create_user=user_id AND id>0
                        GROUP BY user_id ORDER BY user_id
                        """));
                assertEquals(
                        "4", SchemaSnapshot.rows(connection, """
                        SELECT COUNT(*) FROM sys_user
                        WHERE (id IN (91,93) AND extra_data='{}'::jsonb)
                           OR (id=92 AND extra_data='{"other":{"nested":[1,true]}}'::jsonb)
                           OR (id=94 AND extra_data='{"theme":"dark"}'::jsonb)
                        """).getFirst().getFirst());
                try (var statement = connection.createStatement()) {
                    var invalidExtension = assertThrows(
                            SQLException.class,
                            () -> statement.execute("UPDATE sys_user SET extra_data='[]' WHERE id=91"));
                    assertEquals("23514", invalidExtension.getSQLState());
                    var missingDetails = assertThrows(SQLException.class, () -> statement.execute("""
                            INSERT INTO username_change_log(id,user_id,create_user,change_year) VALUES (1,91,91,2026)
                            """));
                    assertEquals("23502", missingDetails.getSQLState());
                }
                assertTrue(snapshot.sections().get("columns").stream()
                        .allMatch(c -> c.get(9) != null && !c.get(9).isBlank()));
                assertEquals(
                        "0",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT count(*) FROM information_schema.columns WHERE table_schema=current_schema() AND table_name='sys_dict_data' AND column_name='dict_type'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "1",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT count(*) FROM information_schema.columns WHERE table_schema=current_schema() AND table_name='sys_dict_type' AND column_name='id'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "1",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT count(*) FROM information_schema.columns WHERE table_schema=current_schema() AND table_name='sys_dict_data' AND column_name='dict_type_id'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "0",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT count(*) FROM information_schema.columns WHERE table_schema=current_schema() AND table_name IN ('sys_dict_data','sys_dict_type') AND column_name IN ('dict_code','dict_id')")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "2",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT count(*) FROM sys_menu WHERE path IN ('/query/workbench','/query/models')")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "0",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT visible_clients & 2 FROM sys_menu WHERE path='/query/models'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        List.of(
                                List.of("/coding/csdn", "csdn"),
                                List.of("/coding/github", "github"),
                                List.of("/coding/leetcode", "leetcode"),
                                List.of("/record/weread", "weread")),
                        SchemaSnapshot.rows(connection, """
                        SELECT path, meta ->> 'requiredBindingPlatform' FROM sys_menu
                        WHERE meta ? 'requiredBindingPlatform'
                        ORDER BY path
                        """));
                assertEquals(
                        "lucide:code-2",
                        SchemaSnapshot.rows(connection, "SELECT meta ->> 'icon' FROM sys_menu WHERE path='/coding'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        List.of(List.of("tabler:run", "#4D9470", "运动", "false")), SchemaSnapshot.rows(connection, """
                        SELECT meta ->> 'icon', icon_color, meta ->> 'title', meta ->> 'backTop'
                        FROM sys_menu WHERE path = '/record/exercise' AND is_deleted = 0
                        """));
                assertEquals(
                        "31",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM sys_region WHERE parent_code IS NULL")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        List.of(
                                List.of("Typora", "typora"),
                                List.of("滴答清单", "dida365"),
                                List.of("Obsidian", "obsidian"),
                                List.of("Notion", "notion")),
                        SchemaSnapshot.rows(connection, """
                        SELECT name, code FROM membership_provider
                        WHERE category='tool' AND icon_key=code AND is_enabled=1 AND is_deleted=0
                          AND code IN ('typora','dida365','obsidian','notion')
                        ORDER BY sort_order, id
                        """));
                assertEquals(
                        "3196",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM university")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "500",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM ranking_list_item WHERE is_deleted=0")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "109",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM query_schema_relation WHERE is_deleted=0")
                                .getFirst()
                                .getFirst());
                Path contract = temporary.resolve("contract.json");
                SchemaContract.write(contract, root, latestVersion.getVersion(), connection);
                SchemaContract.read(contract, root).check(connection);
                SchemaContract.write(
                        Path.of(System.getProperty("schema.reportDirectory", "target/schema"))
                                .resolve("schema-contract.json"),
                        MigrationProject.root(),
                        latestVersion.getVersion(),
                        connection);
                try (var statement = connection.createStatement()) {
                    statement.execute("INSERT INTO sys_menu(id,name,path) VALUES(9001,'探针A','/CollationProbe')");
                    statement.execute("INSERT INTO sys_menu(id,name,path) VALUES(9002,'探针B','/collationprobe')");
                    statement.execute(
                            "INSERT INTO sys_config(id,config_key,config_value) VALUES(9003,'CollationProbe','upper')");
                    statement.execute(
                            "INSERT INTO sys_config(id,config_key,config_value) VALUES(9004,'collationprobe','lower')");
                }
                assertEquals(
                        "1",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM sys_menu WHERE path='/CollationProbe'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "1",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM sys_menu WHERE path='/collationprobe'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "1",
                        SchemaSnapshot.rows(connection, "SELECT count(*) FROM sys_menu WHERE path LIKE '/collation%'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "upper",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT config_value FROM sys_config WHERE config_key='CollationProbe'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "lower",
                        SchemaSnapshot.rows(
                                        connection,
                                        "SELECT config_value FROM sys_config WHERE config_key='collationprobe'")
                                .getFirst()
                                .getFirst());
                try (var statement = connection.createStatement()) {
                    statement.execute("INSERT INTO goal(id,user_id,title) VALUES(101,1,'fixture')");
                }
                String fixtureVersion = latestVersion.getVersion().replace('.', '_');
                Files.writeString(
                        root.resolve("sql/migrations/V" + fixtureVersion + "_1__fixture.sql"),
                        "ALTER TABLE goal ADD COLUMN test_value integer DEFAULT 7; COMMENT ON COLUMN goal.test_value IS '测试字段';");
                assertEquals(1, configuration.load().migrate().migrationsExecuted);
                assertEquals(
                        "7",
                        SchemaSnapshot.rows(connection, "SELECT test_value FROM goal WHERE id=101")
                                .getFirst()
                                .getFirst());
                Files.writeString(
                        root.resolve("sql/migrations/V" + fixtureVersion + "_2__failure.sql"),
                        "CREATE TABLE rolled_back(id bigint); SELECT 1/0;");
                assertThrows(Exception.class, () -> configuration.load().migrate());
                assertNull(SchemaSnapshot.rows(connection, "SELECT to_regclass('rolled_back')")
                        .getFirst()
                        .getFirst());
                assertEquals(
                        "fixture",
                        SchemaSnapshot.rows(connection, "SELECT title FROM goal WHERE id=101")
                                .getFirst()
                                .getFirst());
                assertThrows(Exception.class, () -> SchemaContract.read(contract, root));
            }
        }
    }

    private static void verifyFixedEntries(Connection connection, Flyway upgrade) throws SQLException {
        try (var sql = connection.createStatement()) {
            // 重建的 API Key 菜单使用长 ID，所有关联都必须跟随实际菜单。
            sql.execute("UPDATE sys_menu SET id=9007199254740993 WHERE id=2304");
            String retained =
                    "SELECT * FROM sys_menu WHERE id NOT IN (1303,1304,1508,1913,2000,2301,9007199254740993,2300) ORDER BY id";
            var others = SchemaSnapshot.rows(connection, retained);
            for (String table : List.of("user_quick_nav", "user_menu_hidden", "user_secondary_lock_menu")) {
                sql.execute("INSERT INTO " + table + "(id,user_id,menu_id) SELECT 100000+id,94,id FROM sys_menu "
                        + "WHERE id IN (1303,1304,1508,1913,2000,2301,9007199254740993,2201,1900)");
            }
            sql.execute("UPDATE sys_menu SET component='custom/index' WHERE id=9007199254740993");
            assertThrows(FlywayException.class, upgrade::migrate);
            sql.execute("UPDATE sys_menu SET component='mcp/api-keys/index' WHERE id=9007199254740993");
            sql.execute("UPDATE sys_menu SET redirect='/message' WHERE id=1904");
            assertThrows(FlywayException.class, upgrade::migrate);
            assertEquals(List.of(List.of("9")), SchemaSnapshot.rows(connection, """
                    SELECT count(*) FROM user_secondary_lock_menu WHERE user_id=94
                    """));
            sql.execute("UPDATE sys_menu SET redirect=NULL WHERE id=1904");
            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(0, upgrade.migrate().migrationsExecuted);
            assertEquals(others, SchemaSnapshot.rows(connection, retained));
            for (String table : List.of("user_quick_nav", "user_menu_hidden", "user_secondary_lock_menu")) {
                assertEquals(
                        List.of(List.of("1900"), List.of("2201")),
                        SchemaSnapshot.rows(
                                connection, "SELECT menu_id FROM " + table + " WHERE user_id=94 ORDER BY menu_id"));
            }
            assertEquals(List.of(List.of("数据查询")), SchemaSnapshot.rows(connection, """
                    SELECT meta->>'title' FROM sys_menu WHERE id=2300
                    """));
        }
    }

    private static void verifyDictionaryMenus(Connection connection, Flyway upgrade) throws SQLException {
        try (var sql = connection.createStatement()) {
            String otherMenus = "SELECT * FROM sys_menu WHERE id NOT IN (1800,1801,1802) ORDER BY id";
            String dictionaries = """
                    SELECT id, name, path, component, roles, visible_clients, meta, icon_color, search_keywords
                    FROM sys_menu WHERE id IN (1801,1802) AND is_deleted=0 ORDER BY id
                    """;
            var unchanged = SchemaSnapshot.rows(connection, otherMenus);
            var original = SchemaSnapshot.rows(connection, dictionaries);
            sql.execute("INSERT INTO user_quick_nav(id,user_id,menu_id) VALUES (99008,93,1800),(99009,93,1801)");
            sql.execute("INSERT INTO user_menu_hidden(id,user_id,menu_id) VALUES (99010,93,1800),(99011,93,1802)");
            sql.execute(
                    "INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES (99012,93,1800),(99013,93,1801)");
            assertThrows(FlywayException.class, upgrade::migrate);
            assertEquals(List.of(List.of("1800"), List.of("1800")), SchemaSnapshot.rows(connection, """
                    SELECT parent_id FROM sys_menu WHERE id IN (1801,1802)
                    """));
            sql.execute("UPDATE user_secondary_lock_menu SET is_deleted=1 WHERE id=99012");
            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(0, upgrade.migrate().migrationsExecuted);
            assertEquals(unchanged, SchemaSnapshot.rows(connection, otherMenus));
            assertEquals(original, SchemaSnapshot.rows(connection, dictionaries));
            assertEquals(List.of(List.of("1801", "5"), List.of("1802", "6")), SchemaSnapshot.rows(connection, """
                    SELECT id, sort_order FROM sys_menu WHERE parent_id=1900 AND id IN (1801,1802) ORDER BY sort_order
                    """));
            assertTrue(SchemaSnapshot.rows(connection, """
                    SELECT id FROM sys_menu WHERE id=1800 OR path='/config' OR parent_id=1800
                    UNION ALL SELECT id FROM user_secondary_lock_menu WHERE menu_id=1800
                    UNION ALL SELECT id FROM user_quick_nav WHERE menu_id=1800
                    UNION ALL SELECT id FROM user_menu_hidden WHERE menu_id=1800
                    """).isEmpty());
            assertEquals(List.of(List.of("1801", "1802", "1801")), SchemaSnapshot.rows(connection, """
                    SELECT q.menu_id, h.menu_id, l.menu_id FROM user_quick_nav q
                    JOIN user_menu_hidden h USING (user_id) JOIN user_secondary_lock_menu l USING (user_id)
                    WHERE q.user_id=93 AND l.is_deleted=0
                    """));
        }
    }

    private static void verifyIdUpgrade(Connection connection, Flyway upgrade) throws SQLException {
        try (var sql = connection.createStatement()) {
            var legacy = SchemaSnapshot.rows(connection, "SELECT * FROM username_change_log ORDER BY id");
            var missing = assertThrows(FlywayException.class, upgrade::migrate);
            assertTrue(missing.getMessage().contains("username_change_log"), missing::getMessage);
            assertEquals(legacy, SchemaSnapshot.rows(connection, "SELECT * FROM username_change_log ORDER BY id"));

            // 仅测试夹具提供已知明细。迁移本身不能猜测旧账号，也不能删除既有年度次数。
            assertEquals(3, sql.executeUpdate("""
                    UPDATE username_change_log SET id=-id, old_username='before_' || user_id,
                      new_username='after_' || user_id, change_time=make_date(change_year,1,1)
                    WHERE id<0 AND user_id IN (92,93)
                    """));
            var details = SchemaSnapshot.rows(connection, "SELECT * FROM username_change_log ORDER BY id");
            sql.execute(
                    "INSERT INTO device(id,user_id,name,is_deleted,create_user,update_user) VALUES (8123,0,'已删除设备',1,0,0)");
            var invalid = assertThrows(FlywayException.class, upgrade::migrate);
            assertTrue(invalid.getMessage().contains("ck_device_user_id_positive"), invalid::getMessage);
            assertEquals("0", SchemaSnapshot.rows(connection, """
                    SELECT count(*) FROM pg_constraint
                    WHERE conrelid='achievement_day'::regclass AND conname='ck_achievement_day_id_positive'
                    """).getFirst().getFirst());
            assertEquals(1, sql.executeUpdate("UPDATE device SET user_id=91 WHERE id=8123 AND user_id=0"));

            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(0, upgrade.migrate().migrationsExecuted);
            assertEquals(details, SchemaSnapshot.rows(connection, "SELECT * FROM username_change_log ORDER BY id"));
            assertEquals(
                    List.of(List.of("91", "0", "0", "1")),
                    SchemaSnapshot.rows(
                            connection, "SELECT user_id,create_user,update_user,is_deleted FROM device WHERE id=8123"));
            for (String invalidValue :
                    List.of("id=0", "id=-1", "user_id=0", "user_id=-1", "create_user=-1", "update_user=-1")) {
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.execute("UPDATE device SET " + invalidValue + " WHERE id=8123"))
                                .getSQLState(),
                        invalidValue);
            }
            for (String invalidValue : List.of("id=-1", "new_username=old_username", "change_year=2024")) {
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.execute(
                                                "UPDATE username_change_log SET " + invalidValue + " WHERE user_id=93"))
                                .getSQLState());
            }
            for (String column : List.of("old_username", "new_username", "change_time")) {
                assertEquals(
                        "23502",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.execute(
                                                "UPDATE username_change_log SET " + column + "=NULL WHERE user_id=93"))
                                .getSQLState());
            }
        }
    }

    @Test
    void 未知非空结构必须拒绝且不能自动登记() throws Exception {
        try (var container = new GenericContainer<>("postgres:18-alpine")
                .withEnv("POSTGRES_PASSWORD", "isolated-fixture")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))) {
            container.start();
            String url = "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/postgres";
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-fixture")) {
                connection.createStatement().execute("CREATE TABLE unknown(id bigint)");
            }
            var flyway = Flyway.configure()
                    .dataSource(url, "postgres", "isolated-fixture")
                    .locations("filesystem:" + MigrationProject.root().resolve("sql/migrations"))
                    .validateMigrationNaming(true)
                    .callbacks(new MigrationGuard())
                    .load();
            assertThrows(Exception.class, flyway::migrate);
            assertThrows(Exception.class, flyway::baseline);
        }
    }
}
