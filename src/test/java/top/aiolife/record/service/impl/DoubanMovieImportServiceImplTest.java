package top.aiolife.record.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import top.aiolife.record.service.MovieCoverBackfillService;
import top.aiolife.capture.service.DoubanSourceGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import top.aiolife.record.mapper.IMovieMapper;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.DoubanMovieImportItemReq;
import top.aiolife.record.pojo.req.DoubanMovieImportReq;
import top.aiolife.record.pojo.vo.DoubanImportPreviewVO;
import top.aiolife.record.pojo.vo.DoubanImportResultVO;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.DoubanTitleFetchService;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DoubanMovieImportServiceImplTest {

    @Mock
    private IMovieMapper movieMapper;

    @Mock
    private IUserThirdPartyAccountService userThirdPartyAccountService;

    @Mock
    private MovieCoverBackfillService covers;
    @Mock
    private CreativeWorkService works;
    @Mock
    private DoubanTitleFetchService titles;

    @Test
    void newRecordMapsMarkedDateAndLeavesBlankDateNull() {
        DoubanMovieImportServiceImpl service = service();
        when(userThirdPartyAccountService.getBindByUserIdAndPlatform(7L, "douban"))
                .thenReturn(binding("doubanfilm"));
        when(movieMapper.selectList(any())).thenReturn(List.of());
        when(works.doubanTitles(MediaType.MOVIE, List.of("1292052")))
                .thenReturn(Map.of("1292052", "肖申克的救赎"));
        DoubanMovieImportReq request = request(item("1292052", LocalDate.of(2026, 9, 7), 5));

        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            DoubanImportResultVO result = service.importRecords(request);
            assertEquals(1, result.getCreatedCount());
        }

        ArgumentCaptor<MovieEntity> captor = ArgumentCaptor.forClass(MovieEntity.class);
        verify(movieMapper).insert(captor.capture());
        MovieEntity inserted = captor.getValue();
        assertEquals("肖申克的救赎", inserted.getTitle());
        assertEquals(LocalDate.of(2026, 9, 7), inserted.getFinishDate());
        assertEquals(5, inserted.getRating());
        assertEquals("https://movie.douban.com/subject/1292052/", inserted.getUrl());

        verify(covers).enqueue(7L, List.of("1292052"));
        verify(titles).enqueue(MediaType.MOVIE, List.of());
        reset(movieMapper);
        when(movieMapper.selectList(any())).thenReturn(List.of());
        when(movieMapper.insert(any(MovieEntity.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, MovieEntity.class).setId(43L);
            return 1;
        });
        request = request(item("1295644", null, null));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            service.importRecords(request);
        }
        verify(movieMapper).insert(captor.capture());
        assertNull(captor.getValue().getFinishDate(), "空 marked_date 不应自动填充当前日期");
        assertEquals(DoubanTitleFetchService.pendingTitle("1295644"), captor.getValue().getTitle());
        verify(titles).enqueue(MediaType.MOVIE, List.of(43L));
    }

    @Test
    void duplicateAppearsInPreviewAndDefaultsToSkip() {
        DoubanMovieImportServiceImpl service = service();
        when(userThirdPartyAccountService.getBindByUserIdAndPlatform(7L, "douban"))
                .thenReturn(binding("doubanfilm"));
        MovieEntity existing = existingMovie();
        when(movieMapper.selectList(any())).thenReturn(List.of(existing));
        DoubanMovieImportReq request = request(item("1292052", LocalDate.of(2026, 9, 7), 5));

        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            DoubanImportPreviewVO preview = service.preview(request);
            assertEquals(1, preview.getDuplicateCount());
            verifyNoInteractions(covers);
            assertEquals("42", preview.getDuplicates().get(0).getExistingId());

            DoubanImportResultVO result = service.importRecords(request);
            assertEquals(1, result.getSkippedCount());
        }
        verify(covers).enqueue(7L, List.of("1292052"));
        verify(titles).enqueue(MediaType.MOVIE, List.of());
        verify(movieMapper, never()).updateById((MovieEntity) any());
        verify(movieMapper, never()).insert((MovieEntity) any());
    }

    @Test
    void overwritePreservesBlankOptionalFieldsAndNonImportFields() {
        DoubanMovieImportServiceImpl service = service();
        when(userThirdPartyAccountService.getBindByUserIdAndPlatform(7L, "douban"))
                .thenReturn(binding("doubanfilm"));
        MovieEntity existing = existingMovie();
        existing.setDirector("原导演");
        existing.setRemark("原备注");
        existing.setFileId("cover-id");
        existing.setStartDate(LocalDate.of(2020, 1, 1));
        when(movieMapper.selectList(any())).thenReturn(List.of(existing));
        DoubanMovieImportReq request = request(item("1292052", null, null));
        request.setDuplicatePolicy("overwrite");

        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            DoubanImportResultVO result = service.importRecords(request);
            assertEquals(1, result.getUpdatedCount());
        }
        assertEquals("原导演", existing.getDirector());
        assertEquals("原备注", existing.getRemark());
        assertEquals("cover-id", existing.getFileId());
        assertEquals(LocalDate.of(2020, 1, 1), existing.getStartDate());
        assertEquals(DoubanTitleFetchService.pendingTitle("1292052"), existing.getTitle());
        verify(titles).enqueue(MediaType.MOVIE, List.of(42L));
        verify(movieMapper).updateById(existing);
    }

    private DoubanMovieImportServiceImpl service() {
        var guard = mock(DoubanSourceGuard.class);
        lenient().when(guard.lockExisting(anyLong(), any())).thenAnswer(inv -> {
            var subject = (top.aiolife.record.util.DoubanSubjectUrl.Subject) inv.getArgument(1);
            return movieMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MovieEntity>()).stream()
                    .filter(e -> e.getUrl() != null && e.getUrl().contains("/subject/" + subject.subjectId() + "/"))
                    .findFirst().orElse(null);
        });
        return new DoubanMovieImportServiceImpl(movieMapper, userThirdPartyAccountService, guard, covers, works, titles);
    }

    private static DoubanMovieImportReq request(DoubanMovieImportItemReq item) {
        DoubanMovieImportReq request = new DoubanMovieImportReq();
        request.setFormat("aio-life-movie-import");
        request.setVersion(1);
        request.setSource("douban");
        request.setDoubanUserId("doubanfilm");
        request.setRecords(List.of(item));
        return request;
    }

    private static DoubanMovieImportItemReq item(String subjectId, LocalDate markedDate, Integer rating) {
        DoubanMovieImportItemReq item = new DoubanMovieImportItemReq();
        item.setRowNumber(2);
        item.setDoubanSubjectId(subjectId);
        item.setTitle("导入片名");
        item.setType("movie");
        item.setUrl("http://movie.douban.com/subject/" + subjectId + "/?from=mine");
        item.setStatus(ProgressStatusEnum.COMPLETED);
        item.setMarkedDate(markedDate);
        item.setRating(rating);
        return item;
    }

    private static UserThirdPartyAccountEntity binding(String username) {
        UserThirdPartyAccountEntity binding = new UserThirdPartyAccountEntity();
        binding.setPlatformUsername(username);
        return binding;
    }

    private static MovieEntity existingMovie() {
        MovieEntity entity = new MovieEntity();
        entity.setId(42L);
        entity.setUserId(7L);
        entity.setTitle("已有片名");
        entity.setUrl("https://movie.douban.com/subject/1292052/");
        entity.setPlatform("douban");
        entity.setExternalKey("1292052");
        return entity;
    }
}
