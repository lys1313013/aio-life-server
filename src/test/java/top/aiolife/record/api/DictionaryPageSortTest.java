package top.aiolife.record.api;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.record.mapper.ISysDictDataMapper;
import top.aiolife.record.pojo.query.SysDictTypeQuery;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 字典类型名称来自关联表，排序、筛选与分页须在同一查询内完成。 */
class DictionaryPageSortTest {
    @Test
    void sortsMatchingRowsByJoinedNameBeforePaging() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
        try (var connection = source.getConnection()) {
            var jdbc = new JdbcTemplate(source);
            jdbc.execute("CREATE TABLE sys_dict_type(id BIGINT, dict_name VARCHAR, dict_type VARCHAR, is_deleted INT)");
            jdbc.execute(
                    "CREATE TABLE sys_dict_data(id BIGINT, dict_type_id BIGINT, dict_label VARCHAR, sort_order INT, is_deleted INT)");
            jdbc.execute("INSERT INTO sys_dict_type VALUES (1,'Z','z',0),(2,'A','a',0)");
            jdbc.execute(
                    "INSERT INTO sys_dict_data VALUES (10,1,'fixture',0,0),(20,2,'Fixture',0,0),(30,2,'other',0,0),(40,1,'fixture',0,1)");

            var config = new MybatisConfiguration();
            config.addMapper(ISysDictDataMapper.class);
            var pagination = new MybatisPlusInterceptor();
            pagination.addInnerInterceptor(new PaginationInnerInterceptor(DbType.H2));
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setConfiguration(config);
            factory.setPlugins(pagination);
            try (var session = factory.getObject().openSession()) {
                var mapper = session.getMapper(ISysDictDataMapper.class);
                var query = new SysDictTypeQuery();
                query.setDictLabel("fixture");
                query.setSortField("dictName");
                var first = mapper.pageWithType(new Page<>(1, 1), query);
                assertEquals(2, first.getTotal());
                assertEquals("A", first.getRecords().getFirst().getDictName());
                assertEquals(
                        10L,
                        mapper.pageWithType(new Page<>(2, 1), query)
                                .getRecords()
                                .getFirst()
                                .getId());
                query.setDescending(true);
                assertEquals(
                        10L,
                        mapper.pageWithType(new Page<>(1, 1), query)
                                .getRecords()
                                .getFirst()
                                .getId());
                query.setDictType("a");
                var filtered = mapper.pageWithType(new Page<>(1, 1), query);
                assertEquals(1, filtered.getTotal());
                assertEquals("a", filtered.getRecords().getFirst().getDictType());
            }
        }
    }
}
