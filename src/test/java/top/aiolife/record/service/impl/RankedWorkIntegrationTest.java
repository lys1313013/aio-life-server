package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.mapper.CreativeWorkMapper;
import top.aiolife.record.mapper.IMovieMapper;
import top.aiolife.record.mcp.DoubanWishlistMcpTools;
import top.aiolife.record.mcp.req.DoubanWishlistAddMcpReq;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.query.MovieQuery;
import top.aiolife.record.pojo.query.ReadRecordQuery;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.VideoCoverDownloader;
import top.aiolife.record.util.DoubanSubjectUrl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;

class RankedWorkIntegrationTest extends BaseIntegrationTest {
    @Autowired
    IMovieService movies;

    @Autowired
    IReadRecordService books;

    @Autowired
    CreativeWorkMapper works;

    @Autowired
    IMovieMapper movieMapper;

    @Autowired
    CreativeWorkService catalog;

    @Autowired
    DoubanWishlistMcpTools wishlist;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    VideoCoverDownloader downloader;

    @ParameterizedTest
    @CsvSource({"book,read_record,24002,1007305", "movie,movie,24001,1292052"})
    void 榜单按账号和完成状态汇总最近有值的完成日期(String media, String table, long listId, String subjectId) {
        long owner = 77004500L;
        String url = "https://" + media + ".douban.com/subject/" + subjectId + "/";
        jdbc.update("""
            INSERT INTO %s(id,title,type,url,user_id,status,finish_date,is_deleted)
            SELECT id,'榜单日期测试',1,?,? + account_offset,status,finish_date,is_deleted
            FROM (VALUES
              (771001,0,'completed',DATE '2025-02-18',0),
              (771002,0,'completed',DATE '2026-06-19',0),
              (771003,0,'completed',NULL,0),
              (771004,0,'completed',DATE '2026-12-01',1),
              (771005,0,'in_progress',DATE '2026-12-02',0),
              (771006,1,'completed',DATE '2026-12-03',0),
              (771007,2,'completed',NULL,0)
            ) AS fixture(id,account_offset,status,finish_date,is_deleted)
            """.formatted(table), url, owner);

        var items = catalog.top250(media, listId, owner);
        assertEquals(250, items.size());
        assertTrue(items.getFirst().isCompleted());
        assertEquals(LocalDate.of(2026, 6, 19), items.getFirst().getFinishDate());
        var undated = catalog.top250(media, listId, owner + 2).getFirst();
        assertTrue(undated.isCompleted());
        assertNull(undated.getFinishDate());
        var untouched = catalog.top250(media, listId, owner + 3).getFirst();
        assertFalse(untouched.isCompleted());
        assertNull(untouched.getFinishDate());
    }

    @ParameterizedTest
    @CsvSource({"book,1007305,book_cover,subject,s9900112233,想读", "movie,1292052,movie_poster,photo,p9900112233,想看"})
    void MCP按图片身份复用就绪的共享封面且重复录入返回原记录(
            String media,
            String subjectId,
            String resourceType,
            String imagePath,
            String imageKey,
            String expectedStatus) {
        var req = new DoubanWishlistAddMcpReq();
        req.setUrl("https://" + media + ".douban.com/subject/" + subjectId + "/");
        var subject = DoubanSubjectUrl.parse(req.getUrl());
        var work = works.findSubject(subject.mediaType().resourceType(), subjectId);
        String coverUrl = "https://img1.doubanio.com/view/" + imagePath + "/l/public/" + imageKey + ".jpg";
        work.setCoverUrl(coverUrl);
        work.setMetadataReadyTime(LocalDateTime.now());
        works.updateById(work);
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname) VALUES (?,?,?) ON CONFLICT(id) DO NOTHING",
                TEST_USER_ID,
                "ranking-test-fixture",
                "榜单测试");

        assertThrows(IllegalStateException.class, () -> wishlist.douban_wishlist_add(req));
        assertNull(catalog.cachedCoverPath(work));
        jdbc.update("""
            INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type)
            VALUES (99112233,'fixture','ranking-cover.jpg',repeat('a',64),4,'image/jpeg')
            """);
        jdbc.update("""
            INSERT INTO external_resource(id,platform,resource_type,external_key,variant,source_url,state,storage_object_id)
            VALUES (99112233,'douban',?,?,'l',?,'READY',99112233)
            """, resourceType, imageKey, coverUrl.replace("img1.", "img2."));

        var added = wishlist.douban_wishlist_add(req);
        assertTrue(added.isCreated());
        assertEquals(expectedStatus, added.getStatus());
        assertNull(added.getFileId());
        String coverPath = "/creative-works/" + work.getId() + "/cover";
        assertEquals(coverPath, catalog.cachedCoverPath(work));
        if (subject.mediaType() == DoubanSubjectUrl.MediaType.BOOK) {
            var record = books.getVOById(added.getId());
            assertEquals(coverPath, record.getCoverImgUrl());
            assertNull(record.getRetryCoverWorkId());
        } else {
            var record = movies.getVOById(added.getId());
            assertEquals(coverPath, record.getCoverImgUrl());
            assertNull(record.getRetryCoverWorkId());
        }
        var existing = wishlist.douban_wishlist_add(req);
        assertFalse(existing.isCreated());
        assertEquals(added.getId(), existing.getId());
        assertEquals(expectedStatus, existing.getStatus());
        assertNull(existing.getFileId());
        verifyNoInteractions(downloader);
    }

    @Test
    void 直接保存分享链接复用同一条目且更换历史链接会改变榜单() {
        jdbc.update(
                "INSERT INTO sys_user(id,username,nickname) VALUES (?,?,?) ON CONFLICT(id) DO NOTHING",
                TEST_USER_ID,
                "ranking-test-fixture",
                "榜单测试");
        var req = new MovieReq();
        req.setTitle("个人片名");
        req.setType(1);
        req.setStatus(ProgressStatusEnum.NOT_STARTED);
        var canonicalUrl = "https://movie.douban.com/subject/90000123455/";
        req.setUrl("https://www.douban.com/doubanapp/dispatch/movie/90000123455?from=share");
        var id = movies.saveRecord(req);
        var filter = new MovieQuery();
        filter.setRankingListId(24001L);
        var saved = movieMapper.selectById(id);
        assertEquals(canonicalUrl, saved.getUrl());
        assertEquals("douban", saved.getPlatform());
        assertEquals("90000123455", saved.getExternalKey());
        req.setUrl(canonicalUrl);
        assertEquals(id, movies.saveRecord(req));
        assertNull(works.findSubject("movie_subject", "90000123455"));
        assertTrue(movies.getVOById(id).getRankings().isEmpty());

        movieMapper.update(new LambdaUpdateWrapper<MovieEntity>()
                .eq(MovieEntity::getId, id)
                .set(MovieEntity::getUrl, "https://movie.douban.com/subject/1300267?from=archive"));
        assertEquals("1300267", movieMapper.selectById(id).getExternalKey());
        assertEquals(34, movies.getVOById(id).getRankings().getFirst().getRank());
        assertTrue(movies.pageList(filter).getRecords().stream()
                .anyMatch(r -> r.getId().equals(id.toString())));

        for (String url :
                List.of("https://book.douban.com/subject/1300267/", "https://example.org/subject/1300267/", "")) {
            movieMapper.update(new LambdaUpdateWrapper<MovieEntity>()
                    .eq(MovieEntity::getId, id)
                    .set(MovieEntity::getUrl, url));
            assertNull(movieMapper.selectById(id).getPlatform());
            assertNull(movieMapper.selectById(id).getExternalKey());
            assertTrue(movies.getVOById(id).getRankings().isEmpty());
            assertTrue(movies.pageList(filter).getRecords().stream()
                    .noneMatch(r -> r.getId().equals(id.toString())));
        }
    }

    @Test
    void 首次可信详情入库后同一外部身份复用() {
        var subject = DoubanSubjectUrl.parse("https://movie.douban.com/subject/90000123456/");
        var first = catalog.resolve(subject, subject.mediaType(), TEST_USER_ID, () -> "测试剧集", (work, title) -> {
            work.setKind("series");
            work.setTitle(title);
            work.setEpisodeCount(12);
        });
        var second = catalog.resolve(
                subject,
                subject.mediaType(),
                TEST_USER_ID + 1,
                () -> fail("重复解析试图查询外部详情"),
                (work, details) -> fail("不应改写已有详情"));
        assertEquals(first.getId(), second.getId());
        assertNotNull(second.getMetadataReadyTime());
        try (var network = mockStatic(Jsoup.class)) {
            var parsed = movies.parseDouban("https://www.douban.com/doubanapp/dispatch/movie/90000123456");
            assertEquals(subject.canonicalUrl(), parsed.getUrl());
            assertEquals("测试剧集", parsed.getTitle());
            assertEquals(2, parsed.getType());
            assertEquals(12, parsed.getTotalProgress());
            network.verifyNoInteractions();
        }
        verifyNoInteractions(downloader);
    }

    @Test
    void 两类已保存作品缺图时解析保存详情及筛选均走本地() {
        jdbc.update("""
            INSERT INTO sys_user(id,username,nickname) VALUES (?,?,?)
            ON CONFLICT(id) DO NOTHING
            """, TEST_USER_ID, "ranking-test-fixture", "榜单测试");
        var movie = works.findSubject("movie_subject", "1292052");
        var book = works.findSubject("book_subject", "1007305");
        movie.setDurationMinutes(142);
        movie.setMetadataReadyTime(LocalDateTime.now());
        book.setPageCount(1600);
        book.setMetadataReadyTime(LocalDateTime.now());
        works.updateById(movie);
        works.updateById(book);
        long before = jdbc.queryForObject("SELECT count(*) FROM external_resource", Long.class);
        try (var network = mockStatic(Jsoup.class)) {
            var film = movies.parseDouban("https://movie.douban.com/subject/1292052/");
            assertEquals(142, film.getTotalProgress());
            assertNull(film.getCoverImgUrl());
            assertEquals(movie.getId(), film.getRetryCoverWorkId());
            film.setTitle("我的观影记录");
            film.setStatus(ProgressStatusEnum.NOT_STARTED);
            var id = movies.saveRecord(film);
            film.setId(id);
            movies.updateRecord(film);
            var record = movies.getVOById(id);
            assertEquals(movie.getId(), record.getCreativeWorkId());
            assertFalse(record.getRankings().isEmpty());
            assertEquals(movie.getTitle(), movies.parseDouban(film.getUrl()).getTitle());
            var movieQuery = new MovieQuery();
            movieQuery.setRankingListId(record.getRankings().getFirst().getRankingListId());
            assertTrue(movies.pageList(movieQuery).getRecords().stream()
                    .anyMatch(r -> r.getId().equals(id.toString())));

            String bookShareUrl = "https://www.douban.com/doubanapp/dispatch/book/1007305?from=share";
            String bookUrl = "https://book.douban.com/subject/1007305/";
            var reading = books.parseDouban(bookShareUrl);
            assertEquals(bookUrl, reading.getUrl());
            assertEquals(book.getTitle(), reading.getTitle());
            assertEquals(1600, reading.getTotalProgress());
            assertNull(reading.getCoverImgUrl());
            assertThrows(IllegalArgumentException.class, () -> movies.parseDouban(bookShareUrl));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> books.parseDouban("https://www.douban.com/doubanapp/dispatch/movie/1292052"));
            reading.setStatus(ProgressStatusEnum.NOT_STARTED);
            reading.setUrl(bookShareUrl);
            var bookId = books.saveRecord(reading);
            assertEquals(bookUrl, books.getById(bookId).getUrl());
            reading.setUrl(bookUrl);
            assertEquals(bookId, books.saveRecord(reading));
            var bookRecord = books.getVOById(bookId);
            assertEquals(book.getId(), bookRecord.getCreativeWorkId());
            var bookQuery = new ReadRecordQuery();
            bookQuery.setRankingListId(bookRecord.getRankings().getFirst().getRankingListId());
            assertTrue(books.pageList(bookQuery).getRecords().stream()
                    .anyMatch(r -> r.getId().equals(bookId.toString())));
            assertFalse(catalog.top250("movie", 24001, TEST_USER_ID).getFirst().isCompleted());
            film.setStatus(ProgressStatusEnum.COMPLETED);
            movies.updateRecord(film);
            reading.setId(bookId);
            reading.setStatus(ProgressStatusEnum.COMPLETED);
            books.updateRecord(reading);
            for (String media : List.of("movie", "book")) {
                long listId = media.equals("movie") ? 24001 : 24002;
                var items = catalog.top250(media, listId, TEST_USER_ID);
                assertEquals(250, items.size());
                assertEquals(1, items.getFirst().getRank());
                assertEquals(
                        (media.equals("movie") ? movie : book).getId().toString(),
                        items.getFirst().getWorkId());
                assertTrue(items.getFirst().isCompleted());
                assertFalse(catalog.top250(media, listId, TEST_USER_ID + 1)
                        .getFirst()
                        .isCompleted());
            }
            bookQuery.setRankingListId(movieQuery.getRankingListId());
            assertTrue(books.pageList(bookQuery).getRecords().isEmpty());
            network.verifyNoInteractions();
        }
        verifyNoInteractions(downloader);
        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM external_resource", Long.class));
        assertFalse(catalog.rankings("book").isEmpty());
    }
}
