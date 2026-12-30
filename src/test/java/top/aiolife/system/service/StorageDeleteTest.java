package top.aiolife.system.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.config.MinioConfig;
import top.aiolife.core.lock.StorageObjectLock;
import top.aiolife.system.mapper.StorageFileReferenceMapper;
import top.aiolife.system.mapper.StorageObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** 真正执行关联 SQL；MinIO 使用 Mock，测试不会删除用户的文件。 */
class StorageDeleteTest {
    JdbcTemplate jdbc;
    MinioClient minio;
    StorageAdminService service;

    @BeforeEach
    void setup() throws Exception {
        var ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(ds);
        top.aiolife.support.AttachmentTestFixtures.create(jdbc);
        var config = new MinioConfig();
        config.setBucketName("business");
        minio = mock(MinioClient.class);
        var mybatis = new MybatisConfiguration();
        mybatis.addMapper(StorageFileReferenceMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(ds);
        factory.setConfiguration(mybatis);
        var session = new SqlSessionTemplate(factory.getObject());
        service = new StorageAdminService(
                config,
                mock(StorageListClient.class),
                minio,
                new StorageFileReferenceGuard(
                        session.getMapper(StorageFileReferenceMapper.class), mock(StorageObjectMapper.class)),
                mock(StorageObjectLock.class));
    }

    void record(String name, Long owner, String type, Long bizId, int deleted) {
        jdbc.update("UPDATE storage_object SET object_key=? WHERE id=11", name);
        jdbc.update(
                "INSERT INTO attachment(id,file_key,file_name,user_id,biz_type,biz_id,is_deleted) VALUES(?,?,?,?,?,?,?)",
                987654321012345678L,
                "11111111-1111-4111-8111-111111111111",
                name,
                owner,
                type,
                bizId,
                deleted);
    }

    @Test
    void 当前对象键有关联时禁止删除() {
        record("7/honor/a.jpg", 7L, "honor_record", 99L, 0);
        var error = assertThrows(ResponseStatusException.class, () -> service.delete("7/honor/a.jpg"));
        assertEquals(409, error.getStatusCode().value());
        assertTrue(error.getReason().contains("11111111-1111-4111-8111-111111111111"));
        assertFalse(error.getReason().contains("987654321012345678"));
        verifyNoInteractions(minio);
    }

    @Test
    void 未绑定业务和已软删除记录仍然禁止删除() {
        record("中文 +#%_!.png", null, "avatar", null, 1);
        var error = assertThrows(ResponseStatusException.class, () -> service.delete("中文 +#%_!.png"));
        assertEquals(409, error.getStatusCode().value());
        assertTrue(error.getReason().contains("未绑定"));
        assertTrue(error.getReason().contains("已软删除"));
        verifyNoInteractions(minio);
    }

    @Test
    void 特殊字符按原值匹配且不存在关联时仅删除指定对象() throws Exception {
        record("中文 +#%_!.png", 7L, "avatar", 99L, 0);
        assertThrows(ResponseStatusException.class, () -> service.delete("中文 +#%_!.png"));
        verifyNoInteractions(minio);
        service.delete("中文 +#OTHER.png");
        var args = ArgumentCaptor.forClass(RemoveObjectArgs.class);
        verify(minio).removeObject(args.capture());
        assertEquals("business", args.getValue().bucket());
        assertEquals("中文 +#OTHER.png", args.getValue().object());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM attachment", Integer.class));
    }

    @Test
    void 不会因同名但不同属主业务或桶的文件误判关联() throws Exception {
        record("8/honor/a.jpg", 8L, "honor_record", 99L, 0);
        service.delete("7/honor/a.jpg");
        jdbc.update("DELETE FROM attachment");
        record("7/movie/a.jpg", 7L, "movie", 99L, 0);
        service.delete("7/honor/a.jpg");
        jdbc.update("DELETE FROM attachment");
        record("7/other/a.jpg", 7L, "honor_record", 99L, 0);
        service.delete("7/honor/a.jpg");
        verify(minio, times(3)).removeObject(any());
    }

    @Test
    void 查库失败时拒绝继续删除() {
        jdbc.execute("DROP TABLE attachment");
        assertThrows(DataAccessException.class, () -> service.delete("orphan.jpg"));
        verifyNoInteractions(minio);
    }

    @Test
    void 拒绝目录空对象名及超长对象名() {
        for (String key : new String[] {"folder/", "", " ", "中".repeat(342)}) {
            var error = assertThrows(ResponseStatusException.class, () -> service.delete(key));
            assertEquals(400, error.getStatusCode().value());
        }
        verifyNoInteractions(minio);
    }

    @Test
    void 删除前重新检查刚新增的关联() throws Exception {
        service.delete("orphan.jpg");
        clearInvocations(minio);
        record("orphan.jpg", 7L, "avatar", null, 0);
        assertThrows(ResponseStatusException.class, () -> service.delete("orphan.jpg"));
        verifyNoInteractions(minio);
    }
}
