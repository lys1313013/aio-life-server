package top.aiolife.database;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.sql.Statement;
import java.util.List;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.bankcard.mapper.BankCardCoverTemplateMapper;
import top.aiolife.bankcard.mapper.BankCardDictionaryMapper;
import top.aiolife.bankcard.mapper.BankCardFileMapper;
import top.aiolife.bankcard.mapper.BankCardMapper;
import top.aiolife.bankcard.mapper.BankCardTagMapper;
import top.aiolife.bankcard.mapper.BankCardTagRelMapper;
import top.aiolife.bankcard.pojo.vo.BankCardVO;
import top.aiolife.bankcard.service.BankCardCoverTemplateService;
import top.aiolife.bankcard.service.BankCardCrypto;
import top.aiolife.bankcard.service.BankCardService;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.mapper.IHonorRecordMapper;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.record.service.impl.HonorRecordServiceImpl;
import top.aiolife.support.PostgresFixture;
import top.aiolife.system.mapper.StorageObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** 独立 PostgreSQL 中只统计 MyBatis 实际执行的查询，不含夹具和 HTTP 拦截器。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AttachmentReadQueryIntegrationTest {
    private final Queries queries = new Queries();
    private final MinioUtil minio = new MinioUtil();
    private JdbcTemplate jdbc;
    private SqlSessionTemplate session;

    @Intercepts(
            @Signature(
                    type = StatementHandler.class,
                    method = "query",
                    args = {Statement.class, ResultHandler.class}))
    static class Queries implements Interceptor {
        int count;

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            count++;
            return invocation.proceed();
        }
    }

    @BeforeAll
    void setup() throws Exception {
        var source = PostgresFixture.create();
        jdbc = new JdbcTemplate(source);
        jdbc.update("""
                INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type)
                VALUES (11,'fixture','image.png',repeat('a',64),68,'image/png')
                """);
        var config = new MybatisConfiguration();
        config.addMappers("top.aiolife.bankcard.mapper");
        config.addMapper(IAttachmentMapper.class);
        config.addMapper(IHonorRecordMapper.class);
        config.addMapper(StorageObjectMapper.class);
        config.addInterceptor(queries);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(config);
        session = new SqlSessionTemplate(factory.getObject());
        ReflectionTestUtils.setField(minio, "serveBaseUrl", "https://fixture.test");
    }

    @Test
    void 同一卡面被二十张卡引用时详情只解密目标卡且列表不逐卡查询() {
        jdbc.execute("""
                INSERT INTO sys_dict_type(id,dict_type) VALUES (10,'bank');
                INSERT INTO sys_dict_data(id,dict_type_id,dict_label,dict_value) VALUES (20,10,'测试银行','TEST');
                INSERT INTO bank_card_cover_template(id,name,bank_id,card_type,create_user,update_user)
                    VALUES (30,'样例卡面',20,'debit',1,1);
                INSERT INTO attachment(id,file_key,biz_id,biz_type,is_public,storage_object_id)
                    VALUES (40,gen_random_uuid(),30,'bank_card_template_face',1,11);
                INSERT INTO bank_card(id,user_id,bank_id,card_type,cover_template_id,create_user,update_user,card_no_ciphertext)
                    SELECT i,1,20,'debit',30,1,1,'sample-'||i FROM generate_series(1,20) i;
                INSERT INTO user_dict_data(id,user_id,dict_type,dict_label,is_enabled) VALUES
                    (51,1,'bank_card_tag','停用',0),(52,1,'bank_card_tag','常用',1),
                    (53,2,'bank_card_tag','其他账号',1),(54,1,'other','其他字典',1);
                INSERT INTO bank_card_tag_rel(id,user_id,bank_card_id,tag_id,create_user,update_user) VALUES
                    (1,1,5,52,1,1),(2,1,5,51,1,1),(3,1,5,53,1,1),(4,1,5,54,1,1);
                """);
        var crypto = mock(BankCardCrypto.class);
        for (int i = 1; i <= 20; i++) {
            when(crypto.decrypt("sample-" + i, 1, i)).thenReturn("012345678901");
        }
        var cards = session.getMapper(BankCardMapper.class);
        var banks = session.getMapper(BankCardDictionaryMapper.class);
        var files = session.getMapper(BankCardFileMapper.class);
        var covers = session.getMapper(BankCardCoverTemplateMapper.class);
        var attachments = session.getMapper(IAttachmentMapper.class);
        var templates = new BankCardCoverTemplateService(covers, null, banks, cards, files, minio, attachments, null);
        var service = new BankCardService(
                cards,
                crypto,
                null,
                banks,
                session.getMapper(BankCardTagMapper.class),
                session.getMapper(BankCardTagRelMapper.class),
                files,
                attachments,
                null,
                covers,
                templates);

        queries.count = 0;
        var detail = service.detail(1, 5);
        assertEquals(5, queries.count);
        verify(crypto).decrypt("sample-5", 1, 5);
        verifyNoMoreInteractions(crypto);
        assertEquals("0123", detail.getCardNoFirst4());
        assertEquals("测试银行", detail.getBankName());
        assertEquals(
                List.of("52", "51"),
                detail.getTags().stream().map(BankCardVO.Tag::id).toList());
        assertEquals(0, detail.getTags().getLast().isEnabled());
        assertEquals("https://fixture.test/f/" + "a".repeat(64) + ".png", detail.getCoverTemplatePublicUrl());

        queries.count = 0;
        var list = service.list(1);
        assertEquals(5, queries.count);
        assertEquals(20, list.size());
        assertTrue(list.stream()
                .allMatch(card -> detail.getCoverTemplatePublicUrl().equals(card.getCoverTemplatePublicUrl())));
        queries.count = 0;
        assertThrows(IllegalArgumentException.class, () -> service.detail(2, 5));
        assertEquals(1, queries.count);

        jdbc.update("UPDATE attachment SET is_public=0 WHERE id=40");
        assertNull(service.detail(1, 5).getCoverTemplatePublicUrl());
        jdbc.update("UPDATE attachment SET is_public=1 WHERE id=40");
        jdbc.update("UPDATE sys_dict_data SET is_enabled=0 WHERE id=20");
        assertNull(service.detail(1, 5).getCoverTemplatePublicUrl());
        jdbc.update("UPDATE sys_dict_data SET is_enabled=1 WHERE id=20");
        assertEquals(detail.getCoverTemplatePublicUrl(), service.detail(1, 5).getCoverTemplatePublicUrl());
        jdbc.update("UPDATE bank_card_cover_template SET is_enabled=0 WHERE id=30");
        var disabled = service.detail(1, 5);
        assertEquals(detail.getCoverTemplateFileId(), disabled.getCoverTemplateFileId());
        assertNull(disabled.getCoverTemplatePublicUrl());
        jdbc.update("UPDATE bank_card SET is_deleted=1 WHERE id=5");
        assertThrows(IllegalArgumentException.class, () -> service.detail(1, 5));
    }

    @Test
    void 二十条荣誉批量加载附件并保留归属和顺序() {
        jdbc.execute("""
                INSERT INTO honor_record(id,user_id,title,honor_date)
                    SELECT i,1,'荣誉'||i,DATE '2026-01-01'+i FROM generate_series(1,20) i;
                INSERT INTO attachment(id,file_key,biz_id,biz_type,user_id,file_name,storage_object_id,sort_order)
                    SELECT 100+i,gen_random_uuid(),i,'honor_record',1,'附件'||i,11,1 FROM generate_series(1,20) i;
                """);
        var files = new AttachmentServiceImpl(minio, null, session.getMapper(StorageObjectMapper.class), null);
        ReflectionTestUtils.setField(files, "baseMapper", session.getMapper(IAttachmentMapper.class));
        var honors = new HonorRecordServiceImpl(files);
        ReflectionTestUtils.setField(honors, "baseMapper", session.getMapper(IHonorRecordMapper.class));

        queries.count = 0;
        var rows = honors.listForUser(1);
        assertEquals(2, queries.count);
        assertEquals(20, rows.size());
        for (var row : rows) {
            assertEquals(1, row.getFiles().size());
            assertEquals("附件" + row.getId(), row.getFiles().getFirst().getFileName());
        }

        jdbc.execute("""
                UPDATE attachment SET is_deleted=1 WHERE id=101;
                INSERT INTO attachment(id,file_key,biz_id,biz_type,user_id,file_name,storage_object_id,sort_order) VALUES
                    (121,gen_random_uuid(),20,'honor_record',1,'最前',11,0),
                    (122,gen_random_uuid(),20,'honor_record',1,'最后',11,1),
                    (123,gen_random_uuid(),20,'honor_record',2,'其他账号',11,0),
                    (124,gen_random_uuid(),20,'event_record',1,'其他业务',11,0);
                """);
        rows = honors.listForUser(1);
        var ordered = rows.getFirst().getFiles();
        assertEquals(
                List.of("最前", "附件20", "最后"),
                ordered.stream().map(AttachmentVO::getFileName).toList());
        assertEquals(68L, ordered.getFirst().getFileSize());
        assertTrue(rows.getLast().getFiles().isEmpty());
        queries.count = 0;
        assertTrue(honors.listForUser(2).isEmpty());
        assertEquals(1, queries.count);
    }
}
