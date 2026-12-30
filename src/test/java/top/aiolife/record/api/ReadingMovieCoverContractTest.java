package top.aiolife.record.api;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.exc.InvalidNullException;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.req.BVideoUpdateReq;
import top.aiolife.record.pojo.req.EventRecordUpdateReq;
import top.aiolife.record.pojo.req.HonorRecordUpdateReq;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.impl.MovieServiceImpl;
import top.aiolife.record.service.impl.ReadRecordServiceImpl;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReadingMovieCoverContractTest {
    private static final String FILE_ID = "6256d79c-07ba-499c-82f6-000000000001";
    private static final String COVER_URL = "https://example.com/cover.jpg";
    private final JsonMapper json = JsonConfig.apiMapper();
    private final RecordImageService images = mock(RecordImageService.class);
    private final IAttachmentService files = mock(IAttachmentService.class);

    @BeforeAll
    static void initializeTables() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "reading-movie-cover-test");
        TableInfoHelper.initTableInfo(assistant, MovieEntity.class);
        TableInfoHelper.initTableInfo(assistant, ReadRecordEntity.class);
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                MovieReq.class,
                ReadRecordReq.class,
                EventRecordUpdateReq.class,
                BVideoUpdateReq.class,
                HonorRecordUpdateReq.class
            })
    void 局部更新标题可省略但不能传空值(Class<?> type) throws Exception {
        json.readValue("{}", type);
        assertThrows(InvalidNullException.class, () -> json.readValue("{\"title\":null}", type));
    }

    @ParameterizedTest
    @EnumSource(
            value = AttachmentBizType.class,
            names = {"READ_RECORD", "MOVIE"})
    void 时迹仅更新状态时不触碰封面(AttachmentBizType type) throws Exception {
        update(type, """
                {"id":"2","status":"completed"}
                """);
        verifyNoInteractions(images, files);
    }

    @ParameterizedTest
    @EnumSource(
            value = AttachmentBizType.class,
            names = {"READ_RECORD", "MOVIE"})
    void 显式清空时不重新导入原封面(AttachmentBizType type) throws Exception {
        update(type, """
                {"id":"2","fileId":null,"coverImgUrl":"%s"}
                """.formatted(COVER_URL));
        verify(images).replace(1L, type, 2L, null);
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @EnumSource(
            value = AttachmentBizType.class,
            names = {"READ_RECORD", "MOVIE"})
    void 换图绑定指定附件(AttachmentBizType type) throws Exception {
        update(type, """
                {"id":"2","fileId":"%s"}
                """.formatted(FILE_ID));
        verify(images).replace(1L, type, 2L, FILE_ID);
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @EnumSource(
            value = AttachmentBizType.class,
            names = {"READ_RECORD", "MOVIE"})
    void 仅提供图片地址时绑定导入的文件(AttachmentBizType type) throws Exception {
        var uploaded = new AttachmentVO();
        uploaded.setId(FILE_ID);
        when(files.prepareCover(COVER_URL, type)).thenReturn(() -> uploaded);
        update(type, """
                {"id":"2","coverImgUrl":"%s"}
                """.formatted(COVER_URL));
        verify(images).replace(1L, type, 2L, FILE_ID);
    }

    private void update(AttachmentBizType type, String body) throws Exception {
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            if (type == AttachmentBizType.MOVIE) {
                var service = spy(new MovieServiceImpl(files, images, TransactionOperations.withoutTransaction()));
                var entity = new MovieEntity();
                entity.setId(2L);
                entity.setUserId(1L);
                doReturn(entity).when(service).getById(2L);
                doReturn(true).when(service).update(any(MovieEntity.class), any());
                service.updateRecord(json.readValue(body, MovieReq.class));
                verify(service).update(any(MovieEntity.class), any());
            } else {
                var service = spy(new ReadRecordServiceImpl(files, images, TransactionOperations.withoutTransaction()));
                var entity = new ReadRecordEntity();
                entity.setId(2L);
                entity.setUserId(1L);
                doReturn(entity).when(service).getById(2L);
                doReturn(true).when(service).update(any(ReadRecordEntity.class), any());
                service.updateRecord(json.readValue(body, ReadRecordReq.class));
                verify(service).update(any(ReadRecordEntity.class), any());
            }
        }
    }
}
