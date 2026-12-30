package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import jakarta.validation.Validation;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.record.mapper.IThoughtMapper;
import top.aiolife.record.pojo.entity.ThoughtEntity;
import top.aiolife.record.pojo.req.ThoughtSaveReq;
import top.aiolife.record.service.impl.ThoughtServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ThoughtRemarkTest {
    @Test
    void 创建查询修改与清空备注并保留局部更新语义() throws Exception {
        var ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:thought_remark;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
        try (var connection = ds.getConnection();
                var validation = Validation.buildDefaultValidatorFactory()) {
            var jdbc = new JdbcTemplate(ds);
            jdbc.execute("""
                    CREATE TABLE thought(id BIGINT PRIMARY KEY, user_id BIGINT, content TEXT NOT NULL,
                      remark TEXT NOT NULL DEFAULT '', is_pinned INT, hidden_content INT,
                      create_user BIGINT, update_user BIGINT, create_time TIMESTAMP, update_time TIMESTAMP,
                      is_deleted INT DEFAULT 0)
                    """);
            var config = new MybatisConfiguration();
            config.setMapUnderscoreToCamelCase(true);
            config.addMapper(IThoughtMapper.class);
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(ds);
            factory.setConfiguration(config);
            var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(IThoughtMapper.class);
            var create = new ThoughtCreationService(mapper, validation.getValidator());
            var service = new ThoughtServiceImpl(mapper);

            var request = new ThoughtSaveReq();
            assertThrows(IllegalArgumentException.class, () -> create.create(7, request));
            request.setContent("正文");
            create.create(7, request);
            assertEquals("", jdbc.queryForObject("SELECT remark FROM thought", String.class));

            request.setIsPinned(1);
            request.setRemark("第一行\n第二行");
            create.create(7, request);
            var pinned = service.listPinnedForUser(7).getFirst();
            assertEquals(request.getRemark(), pinned.getRemark());
            assertEquals(7L, pinned.getCreateUser());
            var update = new ThoughtEntity();
            update.setIsPinned(0);
            service.updateForUser(7, pinned.getId(), update);
            assertEquals(request.getRemark(), mapper.selectById(pinned.getId()).getRemark());

            update.setRemark("修改备注");
            service.updateForUser(7, pinned.getId(), update);
            assertEquals("修改备注", mapper.selectById(pinned.getId()).getRemark());
            update.setRemark("");
            assertThrows(IllegalArgumentException.class, () -> service.updateForUser(8, pinned.getId(), update));
            assertEquals("修改备注", mapper.selectById(pinned.getId()).getRemark());
            service.updateForUser(7, pinned.getId(), update);
            assertEquals("", mapper.selectById(pinned.getId()).getRemark());
        }
    }
}
