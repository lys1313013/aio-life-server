package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.mapper.IEventRecordMapper;
import top.aiolife.record.pojo.entity.EventRecordEntity;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.support.AttachmentTestFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class EventRecordListAttachmentsTest {
    private JdbcTemplate jdbc;
    private IAttachmentMapper attachments;
    private final IEventRecordMapper events = mock(IEventRecordMapper.class);
    private EventRecordService service;

    @BeforeEach
    void setup() throws Exception {
        var ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(ds);
        AttachmentTestFixtures.create(jdbc);
        var config = new MybatisConfiguration();
        config.addMapper(IAttachmentMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(ds);
        var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(IAttachmentMapper.class);
        attachments = mock(IAttachmentMapper.class, delegatesTo(mapper));
        var minio = new MinioUtil();
        ReflectionTestUtils.setField(minio, "serveBaseUrl", "https://fixture.test");
        var files = new AttachmentServiceImpl(minio, null, null, null);
        ReflectionTestUtils.setField(files, "baseMapper", attachments);
        service = new EventRecordService(events, files);
    }

    private List<Long> stubPage(int size) {
        var ids = LongStream.rangeClosed(1, size).boxed().toList();
        var page = new Page<EventRecordEntity>(1, 200, size);
        page.setRecords(ids.stream()
                .map(id -> {
                    var event = new EventRecordEntity();
                    event.setId(id);
                    return event;
                })
                .toList());
        when(events.selectPage(any(), any())).thenReturn(page);
        return ids;
    }

    @Test
    void 两百条无附件活动仅查一次附件() {
        var ids = stubPage(200);
        var page = service.list(7, 1, 200);
        assertEquals(200, page.getItems().size());
        assertTrue(page.getItems().stream().allMatch(event -> event.getFiles().isEmpty()));
        verify(attachments).selectOwnedFilesByBizIds(7, "event_record", ids);
        verifyNoMoreInteractions(attachments);
    }

    @Test
    void 当前页附件一次查询按归属分组并保留排序和元数据() {
        var ids = stubPage(3);
        jdbc.update("""
                INSERT INTO attachment(id, biz_id, sort_order, user_id, biz_type, is_deleted, file_name) VALUES
                ('12',1,2,7,'event_record',0,'末尾'), ('11',1,1,7,'event_record',0,'第二'),
                ('10',1,1,7,'event_record',0,'第一'), ('13',2,0,7,'event_record',0,'活动二'),
                ('14',1,0,7,'event_record',1,'已删除'), ('15',1,0,7,'feedback',0,'其他业务'),
                ('16',1,0,8,'event_record',0,'其他账号'), ('17',4,0,7,'event_record',0,'页外')
                """);
        String key = AttachmentTestFixtures.key("event");
        jdbc.update("UPDATE attachment SET file_key=? WHERE id='10'", key);
        var rows = service.list(7, 1, 200).getItems();
        var first = rows.getFirst().getFiles();
        assertEquals(
                List.of("第一", "第二", "末尾"),
                first.stream().map(AttachmentVO::getFileName).toList());
        assertEquals(key, first.getFirst().getId());
        assertEquals(
                "https://fixture.test/file/preview/" + key, first.getFirst().getFileUrl());
        assertEquals(68L, first.getFirst().getFileSize());
        assertEquals("image/png", first.getFirst().getFileType());
        assertEquals(
                List.of("活动二"),
                rows.get(1).getFiles().stream().map(AttachmentVO::getFileName).toList());
        assertTrue(rows.get(2).getFiles().isEmpty());
        verify(attachments).selectOwnedFilesByBizIds(7, "event_record", ids);
        verifyNoMoreInteractions(attachments);
    }

    @Test
    void 空页不查附件() {
        stubPage(0);
        assertTrue(service.list(7, 1, 200).getItems().isEmpty());
        verifyNoInteractions(attachments);
    }

    @Test
    void 附件物理对象缺失仍报告异常() {
        stubPage(1);
        jdbc.update(
                "INSERT INTO attachment(id,biz_id,user_id,biz_type,storage_object_id) VALUES ('10',1,7,'event_record',99)");
        var error = assertThrows(IllegalStateException.class, () -> service.list(7, 1, 200));
        assertEquals("附件对象不存在", error.getMessage());
    }
}
