package top.aiolife.record.service.impl;

import java.util.List;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.mapper.MovieCoverBackfillMapper;
import top.aiolife.record.mapper.DoubanTitleFetchMapper;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.DoubanTitleFetchService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.MovieCoverBackfillService;
import top.aiolife.record.service.VideoCoverDownloader;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovieCoverBackfillIntegrationTest extends BaseIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired MovieCoverBackfillService covers;
    @Autowired MovieCoverBackfillMapper jobs;
    @Autowired IMovieService movies;
    @Autowired CreativeWorkService catalog;
    @Autowired DoubanTitleFetchMapper titleJobs;
    @Autowired DoubanTitleFetchService titleFetch;
    @MockitoBean VideoCoverDownloader downloader;

    private static final String POSTER = "https://img1.doubanio.com/view/photo/l/public/p99668844.jpg";

    @BeforeEach
    void isolateQueue() {
        // 工作者按全库取任务；测试事务只允许领取自己的临时表记录。
        jdbc.execute("CREATE TEMP TABLE movie (LIKE public.movie INCLUDING ALL) ON COMMIT DROP");
        jdbc.execute("CREATE TEMP TABLE attachment (LIKE public.attachment INCLUDING ALL) ON COMMIT DROP");
    }

    private void seedMovies(int count) {
        jdbc.update("""
            INSERT INTO movie(id,user_id,title,type,url,rating) SELECT i,1,'我的片名',1,
                'https://movie.douban.com/subject/'||(97000000+i)||'/',4 FROM generate_series(1,?) i
            """, count);
    }

    private void cachedPoster() {
        jdbc.update("""
            INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type)
            VALUES (99668844,'backfill-fixture','poster',repeat('b',64),4,'image/jpeg')
            """);
        jdbc.update("""
            INSERT INTO external_resource(id,platform,resource_type,external_key,variant,source_url,state,storage_object_id)
            VALUES (99668844,'douban','movie_poster','p99668844','l',?,'READY',99668844)
            """, POSTER.replace("img1", "img2"));
    }

    private void attach(long movie) {
        jdbc.update("""
            INSERT INTO attachment(id,file_key,biz_type,biz_id,user_id,storage_object_id)
            VALUES (?,gen_random_uuid(),'movie_cover',?,1,99668844)
            """, movie, movie);
    }

    @Test
    void 批量扫描跨页排除个人封面共享封面无链接和其他账号() {
        seedMovies(660);
        cachedPoster();
        attach(1);
        jdbc.update("""
            INSERT INTO creative_work(id,platform,resource_type,external_key,kind,title,cover_url)
            VALUES (99668844,'douban','movie_subject','97000002','film','共享片名',?)
            """, POSTER);
        jdbc.update("UPDATE movie SET url=NULL WHERE id=3");
        jdbc.update("UPDATE movie SET user_id=2 WHERE id=4");
        assertEquals(0, covers.enqueue(1, List.of("97000001", "97000002")));
        assertEquals(1, covers.enqueue(1, List.of("97000660")));
        assertEquals(655, covers.enqueue(1, null));
        assertEquals(0, covers.enqueue(1, null));
        assertEquals(656, jdbc.queryForObject("SELECT count(*) FROM movie WHERE cover_backfill_at IS NOT NULL", Integer.class));
        verifyNoInteractions(downloader);
    }

    @Test
    void 首次解析海报地址复用其他域名的图片缓存并保留观影字段() throws Exception {
        seedMovies(1);
        cachedPoster();
        assertEquals(1, covers.enqueue(1, null));
        var connection = mock(Connection.class, RETURNS_SELF);
        var response = mock(Connection.Response.class);
        when(connection.execute()).thenReturn(response);
        when(response.body()).thenReturn("{\"title\":\"豆瓣片名\",\"cover_url\":\"" + POSTER + "\"}");
        try (var network = mockStatic(Jsoup.class)) {
            String endpoint = "https://m.douban.com/rexxar/api/v2/movie/97000001";
            network.when(() -> Jsoup.connect(endpoint)).thenReturn(connection);
            covers.processNext();
            network.verify(() -> Jsoup.connect(endpoint), times(1));
            network.verifyNoMoreInteractions();
        }
        var record = movies.getVOById(1L);
        assertEquals("我的片名", record.getTitle());
        assertEquals(4, record.getRating());
        assertNotNull(record.getCoverImgUrl());
        assertNull(record.getFileId());
        assertEquals(0, covers.enqueue(1, null));
        verifyNoInteractions(downloader);
    }

    @Test
    void testTitleFetch_电影按条目查询并缓存标题而不下载封面() throws Exception {
        seedMovies(1);
        jdbc.update("UPDATE movie SET title=? WHERE id=1", DoubanTitleFetchService.pendingTitle("97000001"));
        titleJobs.enqueue(MediaType.MOVIE, List.of(1L));
        var connection = mock(Connection.class, RETURNS_SELF);
        var response = mock(Connection.Response.class);
        when(connection.execute()).thenReturn(response);
        when(response.body()).thenReturn("{\"title\":\"豆瓣片名\",\"cover_url\":\"" + POSTER + "\"}");
        try (var network = mockStatic(Jsoup.class)) {
            String endpoint = "https://m.douban.com/rexxar/api/v2/movie/97000001";
            network.when(() -> Jsoup.connect(endpoint)).thenReturn(connection);
            titleFetch.processNext(MediaType.MOVIE);
            network.verify(() -> Jsoup.connect(endpoint), times(1));
            network.verifyNoMoreInteractions();
        }
        assertEquals("豆瓣片名", movies.getVOById(1L).getTitle());
        assertEquals("豆瓣片名", catalog.doubanTitles(MediaType.MOVIE, List.of("97000001")).get("97000001"));
        assertNull(titleJobs.claim(MediaType.MOVIE));
        verifyNoInteractions(downloader);
    }

    @Test
    void 暂时失败退避并在五次后允许手动再提交() {
        seedMovies(2);
        var unavailable = mock(IMovieService.class);
        doThrow(new IllegalArgumentException("测试来源暂不可用"))
                .when(unavailable).ensureDoubanCover("https://movie.douban.com/subject/97000001/", 1);
        var worker = new MovieCoverBackfillService(jobs, catalog, unavailable);
        assertEquals(2, covers.enqueue(1, null));
        worker.processNext();
        worker.processNext();
        verify(unavailable).ensureDoubanCover("https://movie.douban.com/subject/97000002/", 1);
        assertNull(jobs.claim());
        for (int attempt = 2; attempt <= 5; attempt++) {
            jdbc.update("UPDATE movie SET cover_backfill_at=CURRENT_TIMESTAMP WHERE id=1");
            worker.processNext();
        }
        assertEquals(5, jdbc.queryForObject("SELECT cover_backfill_attempts FROM movie WHERE id=1", Integer.class));
        assertEquals(1, covers.enqueue(1, List.of("97000001")));
        assertEquals(0, jobs.claim().attempts());
    }

    @Test
    void 补图可恢复过期租约并跳过排队后上传的封面() {
        seedMovies(1);
        assertEquals(1, covers.enqueue(1, null));
        var old = jobs.claim();
        assertNotNull(old);
        assertNull(jobs.claim());
        jdbc.update("UPDATE movie SET cover_backfill_at=CURRENT_TIMESTAMP-INTERVAL '1 minute' WHERE id=1");
        var renewed = jobs.claim();
        assertTrue(jobs.needsCover(renewed));
        assertEquals(0, jobs.finish(old.id(), old.leaseUntil(), null, 0));
        attach(1);
        assertFalse(jobs.needsCover(renewed));
        assertEquals(1, jobs.finish(renewed.id(), renewed.leaseUntil(), null, 0));
        assertNull(jobs.claim());
        verifyNoInteractions(downloader);
    }
}
