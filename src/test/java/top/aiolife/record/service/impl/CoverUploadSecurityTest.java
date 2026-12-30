package top.aiolife.record.service.impl;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.ExternalResourceMapper;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.req.ReadRecordReq;
import top.aiolife.record.service.DoubanCoverUrlPolicy;
import top.aiolife.record.service.ExternalResourceService;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.service.VideoCoverDownloader;
import top.aiolife.record.service.VideoCoverStorage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CoverUploadSecurityTest {
    @BeforeEach
    void initSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @ParameterizedTest
    @EnumSource(
            value = AttachmentBizType.class,
            names = {"MOVIE", "READ_RECORD"})
    void 非白名单或不稳定路径在下载之前拒绝(AttachmentBizType type) {
        var downloader = new VideoCoverDownloader();
        var sources = new ExternalResourceService(
                mock(ExternalResourceMapper.class),
                downloader,
                new DoubanCoverUrlPolicy("doubanio.com"),
                mock(VideoCoverStorage.class),
                mock(PlatformTransactionManager.class));
        for (String url : List.of(
                "https://127.0.0.1/cover.jpg",
                "https://img.doubanio.com/unknown.jpg",
                "https://img.doubanio.com.evil.test/view/photo/l/public/p1.jpg")) {
            assertThrows(IllegalArgumentException.class, () -> sources.identity(url, type));
        }
        var identity = sources.identity("https://img1.doubanio.com/view/photo/l/public/p123.jpg?signature=x", type);
        assertEquals("p123", identity.getExternalKey());
        assertEquals("l", identity.getVariant());
        assertEquals(type == AttachmentBizType.MOVIE ? "movie_poster" : "book_cover", identity.getResourceType());
    }

    @Test
    void 图书封面识别真实路径并保留尺寸与图片标识() {
        var sources = new ExternalResourceService(
                mock(ExternalResourceMapper.class),
                new VideoCoverDownloader(),
                new DoubanCoverUrlPolicy("doubanio.com"),
                mock(VideoCoverStorage.class),
                mock(PlatformTransactionManager.class));
        String url = "https://img3.doubanio.com/view/subject/l/public/s29423902.jpg";
        var identity = sources.identity(url, AttachmentBizType.READ_RECORD);
        assertEquals("book_cover", identity.getResourceType());
        assertEquals("s29423902", identity.getExternalKey());
        assertEquals("l", identity.getVariant());
        assertEquals(url, identity.getSourceUrl());
        assertThrows(IllegalArgumentException.class, () -> sources.identity(url, AttachmentBizType.MOVIE));
        for (String invalid : List.of(
                "https://img3.doubanio.com/view/subject/l/public/p29423902.jpg",
                "https://img3.doubanio.com/view/subject/l/public/s29423902.jpg/extra",
                "https://img3.doubanio.com.evil.test/view/subject/l/public/s29423902.jpg")) {
            assertThrows(
                    IllegalArgumentException.class, () -> sources.identity(invalid, AttachmentBizType.READ_RECORD));
        }
    }

    @Test
    void prepareCover_自定义FileId不触发远程抓取() {
        var uploader = mock(IAttachmentService.class);
        var movie = new MovieReq();
        movie.setFileId("uploaded-movie-id");
        movie.setCoverImgUrl("https://example.com/legacy-cover.jpg");
        new MovieServiceImpl(
                        uploader,
                        org.mockito.Mockito.mock(RecordImageService.class),
                        TransactionOperations.withoutTransaction())
                .prepareCover(movie, true);
        var read = new ReadRecordReq();
        read.setFileId("uploaded-read-id");
        read.setCoverImgUrl("https://example.com/legacy-cover.jpg");
        ReflectionTestUtils.invokeMethod(
                new ReadRecordServiceImpl(
                        uploader,
                        org.mockito.Mockito.mock(RecordImageService.class),
                        TransactionOperations.withoutTransaction()),
                "prepareCover",
                read,
                true);
        verifyNoInteractions(uploader);
        assertEquals("uploaded-movie-id", movie.getFileId());
        assertEquals("uploaded-read-id", read.getFileId());
    }

    @Test
    void prepareCover_安全拒绝不会被包装成Minio故障且解析不回填危险URL() {
        var uploader = mock(IAttachmentService.class);
        var error = new IllegalArgumentException("自定义封面请上传图片");
        when(uploader.prepareCover(anyString(), any())).thenThrow(error);
        var movieService = new MovieServiceImpl(
                uploader,
                org.mockito.Mockito.mock(RecordImageService.class),
                TransactionOperations.withoutTransaction());
        var movie = new MovieReq();
        movie.setCoverImgUrl("https://127.0.0.1/cover.jpg");
        assertSame(error, assertThrows(IllegalArgumentException.class, () -> movieService.prepareCover(movie, true)));
        movieService.prepareCover(movie, false);
        assertNull(movie.getCoverImgUrl());
        var readService = new ReadRecordServiceImpl(
                uploader,
                org.mockito.Mockito.mock(RecordImageService.class),
                TransactionOperations.withoutTransaction());
        var read = new ReadRecordReq();
        read.setCoverImgUrl("https://127.0.0.1/cover.jpg");
        assertSame(
                error,
                assertThrows(
                        IllegalArgumentException.class,
                        () -> ReflectionTestUtils.invokeMethod(readService, "prepareCover", read, true)));
        ReflectionTestUtils.invokeMethod(readService, "prepareCover", read, false);
        assertNull(read.getCoverImgUrl());
    }
}
