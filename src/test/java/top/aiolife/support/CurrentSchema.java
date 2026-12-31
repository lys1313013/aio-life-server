package top.aiolife.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** PostgreSQL 基线提供测试夹具的建表定义，业务测试自行准备所需数据。 */
public final class CurrentSchema {
    private CurrentSchema() {}

    private static final Path MIGRATIONS = Path.of("sql/migrations");
    private static final Path BASELINE = MIGRATIONS.resolve("V20261110_01__postgresql_schema.sql");
    private static final String CONSOLIDATED_THROUGH = "20261120_01";

    public static String baselineDdl() throws IOException {
        return Files.readString(BASELINE);
    }

    public static String table(String name) throws IOException {
        var table = Pattern.compile("(?ms)^CREATE TABLE \"" + Pattern.quote(name) + "\" \\(\\n.*?^\\);")
                .matcher(baselineDdl());
        if (!table.find()) {
            throw new IllegalArgumentException("基线缺少表：" + name);
        }
        return table.group();
    }

    public static void initializePostgresFixture(JdbcTemplate jdbc) throws IOException {
        // 与 Flyway 一样按脚本开启事务，确保锁表、回填和结构变更在同一事务中完成。
        var transaction = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        String baseline = baselineDdl();
        transaction.executeWithoutResult(status -> jdbc.execute(baseline));
        try (var paths = Files.list(MIGRATIONS)) {
            for (var path : paths.filter(file -> file.getFileName().toString().matches("V\\d.*\\.sql"))
                    .sorted()
                    .toList()) {
                String filename = path.getFileName().toString();
                String version = filename.substring(1, filename.indexOf("__"));
                if (version.compareTo(CONSOLIDATED_THROUGH) > 0) {
                    String migration = Files.readString(path);
                    transaction.executeWithoutResult(status -> {
                        // 测试基线只含 DDL，补齐菜单移除脚本校验的两条种子，迁移后恢复空目录。
                        boolean removeMenu = version.equals("20261230_02") || version.equals("20261231_02");
                        if (removeMenu) {
                            jdbc.execute("""
                                    INSERT INTO sys_menu(id, parent_id, name, path, component, roles) VALUES
                                      (1900, NULL, 'System', '/system', 'BasicLayout', 'admin')
                                    """);
                            String insert = "INSERT INTO sys_menu(id,parent_id,name,path,component,roles) VALUES ";
                            if (version.equals("20261230_02")) {
                                jdbc.execute(
                                        insert
                                                + "(1903,1900,'UserDictAdmin','/system/user-dict','system/user-dict/index','admin')");
                            } else {
                                jdbc.execute(
                                        insert
                                                + "(1911,1900,'MembershipProviderAdmin','/system/membership-providers','system/membership-providers/index','admin')");
                            }
                        }
                        jdbc.execute(migration);
                        if (removeMenu) {
                            jdbc.update("DELETE FROM sys_menu WHERE id = 1900");
                        }
                    });
                }
            }
        }
    }

    public static String h2Table(String name) throws IOException {
        return table(name)
                .replace(" COLLATE \"pg_catalog\".\"C\"", "")
                .replace(" COLLATE \"C\"", "")
                .replace(") STORED", ")");
    }
}
