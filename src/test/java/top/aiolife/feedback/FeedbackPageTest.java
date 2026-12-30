package top.aiolife.feedback;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.util.List;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.config.MybatisPlusConfig;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.feedback.mapper.FeedbackCommentMapper;
import top.aiolife.feedback.mapper.FeedbackMapper;
import top.aiolife.feedback.pojo.query.FeedbackAdminQuery;
import top.aiolife.feedback.pojo.vo.FeedbackVO;
import top.aiolife.feedback.service.impl.FeedbackServiceImpl;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.support.AttachmentTestFixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class FeedbackPageTest {
    private FeedbackServiceImpl service;
    private FeedbackCommentMapper comments;
    private IAttachmentMapper attachments;
    private UserMapper users;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setup() throws Exception {
        var ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(ds);
        AttachmentTestFixtures.create(jdbc);
        jdbc.execute("""
          CREATE TABLE sys_user(id bigint primary key, username varchar, nickname varchar, is_deleted int default 0);
          CREATE TABLE feedback(id bigint primary key, user_id bigint, title varchar, content varchar,
            feedback_type varchar, status varchar, priority varchar, create_user bigint, update_user bigint,
            create_time timestamp default '2026-01-01', update_time timestamp, is_deleted int default 0);
          CREATE TABLE feedback_comment(id bigint primary key, feedback_id bigint, user_id bigint, role_type varchar,
            content varchar, create_user bigint, update_user bigint, create_time timestamp default '2026-01-01',
            update_time timestamp, is_deleted int default 0);
          INSERT INTO sys_user(id,username,nickname) VALUES(7,'first','甲'),(8,'second',null);
          INSERT INTO feedback_comment(id,feedback_id,user_id,is_deleted) VALUES(12,50,8,0),(10,50,7,0),(11,50,7,1);
          INSERT INTO attachment(id,user_id,biz_type,biz_id,file_name,sort_order) VALUES
            ('1',7,'feedback',50,'后',2),('2',7,'feedback',50,'前',1),('3',8,'feedback',50,'其他用户',0),
            ('4',8,'feedback_comment',12,'回复',0),('5',7,'feedback_comment',12,'错误归属',0);
          """);
        for (int i = 1; i <= 50; i++) {
            jdbc.update("INSERT INTO feedback(id,user_id,title,content) VALUES(?,?,?,?)", i, 7 + i % 2, "反馈", "正文");
        }
        var config = new MybatisConfiguration();
        config.addInterceptor(new MybatisPlusConfig().mybatisPlusInterceptor());
        config.addMapper(FeedbackMapper.class);
        config.addMapper(FeedbackCommentMapper.class);
        config.addMapper(UserMapper.class);
        config.addMapper(IAttachmentMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(ds);
        var session = new SqlSessionTemplate(factory.getObject());
        users = mock(UserMapper.class, delegatesTo(session.getMapper(UserMapper.class)));
        comments = mock(FeedbackCommentMapper.class, delegatesTo(session.getMapper(FeedbackCommentMapper.class)));
        attachments = mock(IAttachmentMapper.class, delegatesTo(session.getMapper(IAttachmentMapper.class)));
        var minio = new MinioUtil();
        ReflectionTestUtils.setField(minio, "serveBaseUrl", "https://fixture.test");
        var files = new AttachmentServiceImpl(minio, null, null, null);
        ReflectionTestUtils.setField(files, "baseMapper", attachments);
        service = new FeedbackServiceImpl(session.getMapper(FeedbackMapper.class), comments, files, null, null, users);
    }

    @Test
    void 五十条跨作者反馈只做三次关联查询() {
        var page = service.listAdmin(new CommonQuery<>());
        assertEquals(50L, page.getTotal());
        var first = page.getItems().getFirst();
        assertEquals("50", first.getId());
        assertEquals("甲", first.getUserName());
        assertEquals("second", page.getItems().get(1).getUserName());
        assertEquals(2, first.getCommentCount());
        assertEquals(0, page.getItems().get(1).getCommentCount());
        assertEquals(
                List.of("前", "后"),
                first.getFiles().stream().map(file -> file.getFileName()).toList());
        verify(users).selectList(any());
        verify(comments).countByFeedbackIds(any());
        verify(attachments).selectFilesByOwners(eq("feedback"), any());
        verifyNoMoreInteractions(users, comments, attachments);
    }

    @Test
    void 同时刻分页稳定且仅加载本人记录及已授权评论() {
        var query = new CommonQuery<FeedbackAdminQuery>();
        query.setPageSize(2);
        query.setPage(2);
        var page = service.listMy(7, query);
        assertEquals(
                List.of("46", "44"),
                page.getItems().stream().map(FeedbackVO::getId).toList());
        assertEquals(25L, page.getTotal());
        assertThrows(IllegalArgumentException.class, () -> service.getMyDetail(8, 50));
        var detail = service.getMyDetail(7, 50);
        assertEquals(2, detail.getCommentCount());
        assertEquals("10", detail.getComments().getFirst().getId());
        assertEquals("second", detail.getComments().getLast().getUserName());
        assertEquals(1, detail.getComments().getLast().getFiles().size());
        assertEquals("回复", detail.getComments().getLast().getFiles().getFirst().getFileName());
    }

    @Test
    void 空页不查关联表() {
        assertEquals(0, service.listMy(9, new CommonQuery<>()).getItems().size());
        verifyNoMoreInteractions(users, comments, attachments);
    }
}
