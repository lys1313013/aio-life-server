package top.aiolife.record.weread;

import cn.dev33.satoken.stp.StpUtil;
import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.WereadConnectionReq;
import top.aiolife.record.service.impl.WereadServiceImpl;
import top.aiolife.support.RedisReadFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyMap;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class WereadServiceTest {
    private final JsonMapper json = JsonMapper.builderWithJackson2Defaults().build();
    private UserThirdPartyAccountMapper mapper;
    private WereadClient client;
    private WereadServiceImpl service;
    private AtomicLong nanos;
    private final NotificationCryptoService crypto = new NotificationCryptoService("synthetic-test-master-key");

    @BeforeEach
    void setup() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), "test"), UserThirdPartyAccountEntity.class);
        mapper = mock(UserThirdPartyAccountMapper.class);
        client = mock(WereadClient.class);
        nanos = new AtomicLong();
        service = new WereadServiceImpl(
                mapper,
                client,
                new WereadReadCache(RedisReadFixture.cache(nanos::get), JsonConfig.apiMapper()),
                crypto);
    }

    private UserThirdPartyAccountEntity connection() {
        var entity = new UserThirdPartyAccountEntity();
        entity.setId(1L);
        entity.setUserId(42L);
        entity.setPlatform("weread");
        entity.setAccessTokenCiphertext(crypto.encrypt("user-bind", "wrk-test", "user_bind:42"));
        entity.setMetaFields("{\"connectionVersion\":\"test-version\"}");
        return entity;
    }

    @Test
    void stats_历史周期只请求一次且透传秒级时间戳() {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/readdata/detail"), anyMap())).thenReturn(json.createObjectNode());
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            for (String mode : new String[] {"weekly", "monthly", "annually"}) {
                service.stats(42L, mode, 1735689600L);
                verify(client).call("wrk-test", "/readdata/detail", Map.of("mode", mode, "baseTime", 1735689600L));
            }
            service.stats(42L, "overall", 1735689600L);
            verify(client).call("wrk-test", "/readdata/detail", Map.of("mode", "overall", "baseTime", 0L));
            verifyNoMoreInteractions(client);
        }
    }

    @Test
    void stats_非法日期不请求上游() {
        assertThrows(IllegalArgumentException.class, () -> service.stats(42L, "monthly", -1));
        assertThrows(IllegalArgumentException.class, () -> service.stats(42L, "annually", Long.MAX_VALUE));
        verifyNoInteractions(mapper, client);
    }

    @Test
    void statsForUser_未连接返回null且不请求上游() {
        when(mapper.selectOne(any())).thenReturn(null);
        assertNull(service.statsForUser(42L, "weekly", 1735689600L));
        verifyNoInteractions(client);
    }

    @Test
    void statsForUser_使用指定用户连接读取统计() {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/readdata/detail"), anyMap())).thenReturn(json.createObjectNode());

        assertNotNull(service.statsForUser(42L, "weekly", 1735689600L));
        verify(client).call("wrk-test", "/readdata/detail", Map.of("mode", "weekly", "baseTime", 1735689600L));
        assertThrows(IllegalArgumentException.class, () -> service.statsForUser(42L, "wrong", 1735689600L));
    }

    @Test
    void credentials_请求日志和响应均不暴露明文() throws Exception {
        var request = new WereadConnectionReq();
        request.setApiKey("wrk-test-secret");
        assertFalse(JSON.toJSONString(new Object[] {request}).contains("wrk-test-secret"));
        assertFalse(json.writer()
                .without(SerializationFeature.FAIL_ON_EMPTY_BEANS)
                .writeValueAsString(request)
                .contains("wrk-test-secret"));
        assertEquals(
                "wrk-test-secret",
                json.readValue("{\"apiKey\":\"wrk-test-secret\"}", WereadConnectionReq.class)
                        .getApiKey());
    }

    @Test
    void connection_仅查询当前用户且返回对象没有凭证() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var result = service.connection(42L);
            assertTrue(result.connected());
            assertFalse(json.writeValueAsString(result).contains("key"));
            ArgumentCaptor<Wrapper<UserThirdPartyAccountEntity>> captor = ArgumentCaptor.captor();
            verify(mapper).selectOne(captor.capture());
            String sql = captor.getValue().getSqlSegment();
            assertTrue(sql.contains("user_id"));
            assertTrue(sql.contains("platform"));
            assertTrue(((AbstractWrapper<?, ?, ?>) captor.getValue())
                    .getParamNameValuePairs()
                    .containsValue("weread"));
            assertTrue(((AbstractWrapper<?, ?, ?>) captor.getValue())
                    .getParamNameValuePairs()
                    .containsValue(42L));
        }
    }

    @Test
    void stats_未连接用户不可读取其他用户数据() {
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(43L);
            assertThrows(IllegalStateException.class, () -> service.stats(42L, "annually", 0L));
            verifyNoInteractions(client);
        }
    }

    @Test
    void connect_验证失败不会替换原密钥() {
        doThrow(new IllegalStateException("invalid")).when(client).verifyKey("wrk-test");
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertThrows(IllegalStateException.class, () -> service.connect(42L, "wrk-test"));
            verifyNoInteractions(mapper);
        }
    }

    @Test
    void highlightCount_只汇总划线且分页重叠书籍不双算() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/user/notebooks"), any())).thenReturn(json.readTree("""
                {"hasMore":1,"books":[{"bookId":"a","noteCount":10,"reviewCount":9,"bookmarkCount":4,"sort":456}]}
                """), json.readTree("""
                {"hasMore":0,"books":[{"bookId":"a","noteCount":10},{"bookId":"b","noteCount":12}]}
                """));
        assertEquals(22, service.highlightCountForUser(42L));
        verify(client).call("wrk-test", "/user/notebooks", Map.of("count", 100, "lastSort", 456L));
        verify(client, times(2)).call(anyString(), eq("/user/notebooks"), any());
    }

    @Test
    void highlightCount_未知字段不误报为零或提前结束() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/user/notebooks"), any()))
                .thenReturn(json.readTree("""
                {"hasMore":false,"books":[{"bookId":"a","reviewCount":4}]}
                """), json.readTree("""
                {"books":[{"bookId":"a","noteCount":12}]}
                """), json.readTree("""
                {"hasMore":0,"books":[]}
                """));
        assertNull(service.highlightCountForUser(42L));
        assertNull(service.highlightCountForUser(42L));
        assertEquals(0, service.highlightCountForUser(42L));
    }

    @Test
    void sync_分页未推进时失败且不更新成功时间() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/shelf/sync"), any())).thenReturn(json.readTree("{\"books\":[]}"));
        when(client.call(anyString(), eq("/user/notebooks"), any()))
                .thenReturn(json.readTree("{\"hasMore\":1,\"books\":[{\"bookId\":\"1\",\"sort\":3}]}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var error = assertThrows(IllegalStateException.class, () -> service.sync(42L, "annually", 0L));
            assertEquals("笔记本分页未推进，请重试", error.getMessage());
            verify(mapper, never()).recordWereadSync(anyLong(), anyLong(), anyString(), anyString(), any());
            verify(client, times(2)).call(anyString(), eq("/user/notebooks"), any());
            verify(client).call("wrk-test", "/user/notebooks", Map.of("count", 100));
            verify(client).call("wrk-test", "/user/notebooks", Map.of("count", 100, "lastSort", 3L));
        }
    }

    @Test
    void notes_合并全部分页并按ID去重() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/book/bookmarklist"), any())).thenReturn(json.readTree("{\"updated\":[]}"));
        when(client.call(anyString(), eq("/review/list/mine"), eq(Map.of("bookid", "123", "synckey", 0L, "count", 20))))
                .thenReturn(
                        json.readTree("{\"reviews\":[{\"review\":{\"reviewId\":\"a\"}}],\"hasMore\":1,\"synckey\":2}"));
        when(client.call(anyString(), eq("/review/list/mine"), eq(Map.of("bookid", "123", "synckey", 2L, "count", 20))))
                .thenReturn(
                        json.readTree(
                                "{\"reviews\":[{\"review\":{\"reviewId\":\"a\"}},{\"review\":{\"reviewId\":\"b\"}}],\"hasMore\":0}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertEquals(2, service.notes(42L, "123").path("reviews").size());
        }
    }

    @Test
    void parameters_无效周期和书籍ID不可请求上游() {
        assertThrows(IllegalArgumentException.class, () -> service.stats(42L, "invalid", 0L));
        assertThrows(IllegalArgumentException.class, () -> service.notes(42L, "https://example.com"));
        verifyNoInteractions(mapper, client);
    }

    @Test
    void connect_直接保存Key到账号绑定() {
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertTrue(service.connect(42L, "wrk-test").connected());
            ArgumentCaptor<UserThirdPartyAccountEntity> captor =
                    ArgumentCaptor.forClass(UserThirdPartyAccountEntity.class);
            var writes = inOrder(client, mapper);
            writes.verify(client).verifyKey("wrk-test");
            writes.verify(mapper).insert(captor.capture());
            assertEquals(42L, captor.getValue().getUserId());
            assertEquals("wrk-test", captor.getValue().getAccessToken());
        }
    }

    @Test
    void sync_完整成功后才返回同步时间() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(mapper.recordWereadSync(anyLong(), anyLong(), anyString(), anyString(), any()))
                .thenReturn(1);
        when(client.call(anyString(), eq("/shelf/sync"), any())).thenReturn(json.readTree("{\"books\":[]}"));
        when(client.call(anyString(), eq("/user/notebooks"), any()))
                .thenReturn(json.readTree("{\"books\":[],\"hasMore\":0}"));
        when(client.call(anyString(), eq("/readdata/detail"), any()))
                .thenReturn(json.readTree("{\"totalReadTime\":0}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var result = service.sync(42L, "annually", 1735689600L);
            verify(client).call("wrk-test", "/readdata/detail", Map.of("mode", "annually", "baseTime", 1735689600L));
            assertTrue(result.hasNonNull("lastSyncTime"));
            assertEquals(0, result.path("stats").path("totalReadTime").asInt());
            verify(mapper).recordWereadSync(eq(1L), eq(42L), eq("test-version"), anyString(), any());
        }
    }

    @Test
    void connection_同步时间从绑定元数据读取() {
        var row = connection();
        row.setMetaFields("{\"lastSyncTime\":\"2026-09-11T12:30:00\",\"other\":true}");
        when(mapper.selectOne(any())).thenReturn(row);
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertEquals(
                    LocalDateTime.of(2026, 9, 11, 12, 30),
                    service.connection(42L).lastSyncTime());
        }
    }

    @Test
    void connect_更换Key只清除同步时间且保留扩展字段() {
        var row = connection();
        row.setMetaFields("{\"lastSyncTime\":\"2026-09-11T12:30:00\",\"other\":true}");
        when(mapper.selectOne(any())).thenReturn(row);
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertNull(service.connect(42L, "wrk-new").lastSyncTime());
            assertTrue(JSON.parseObject(row.getMetaFields()).getBooleanValue("other"));
            assertFalse(JSON.parseObject(row.getMetaFields()).containsKey("lastSyncTime"));
            verify(mapper).lockWereadUser(42L);
            verify(mapper, never()).insert(any(UserThirdPartyAccountEntity.class));
        }
    }

    @Test
    void disconnect_清除凭证后仅解绑当前用户的微信读书() {
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            service.disconnect(42L);
            var order = inOrder(mapper);
            order.verify(mapper).lockWereadUser(42L);
            order.verify(mapper).clearWereadCredentials(eq(42L), any());
            ArgumentCaptor<Wrapper<UserThirdPartyAccountEntity>> captor = ArgumentCaptor.captor();
            order.verify(mapper).delete(captor.capture());
            assertTrue(captor.getValue().getSqlSegment().contains("platform"));
            var params = ((AbstractWrapper<?, ?, ?>) captor.getValue()).getParamNameValuePairs();
            assertTrue(params.containsValue(42L));
            assertTrue(params.containsValue("weread"));
        }
    }

    @Test
    void bookLink_使用当前用户凭证及原始字符串书籍ID() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        String bookId = "3300144307";
        when(client.call("wrk-test", "/book/info", Map.of("bookId", bookId)))
                .thenReturn(json.readTree(
                        "{\"deepLink\":\"https://weread.qq.com/web/reader/test-book\",\"extra\":\"ignored\"}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertEquals(
                    "https://weread.qq.com/web/reader/test-book",
                    service.bookLink(42L, bookId).deepLink());
            verify(client).call("wrk-test", "/book/info", Map.of("bookId", bookId));
            ArgumentCaptor<Wrapper<UserThirdPartyAccountEntity>> captor = ArgumentCaptor.captor();
            verify(mapper).selectOne(captor.capture());
            captor.getValue().getSqlSegment();
            assertTrue(((AbstractWrapper<?, ?, ?>) captor.getValue())
                    .getParamNameValuePairs()
                    .containsValue(42L));
        }
    }

    @Test
    void bookLink_非法ID及未连接用户不请求上游() {
        assertThrows(IllegalArgumentException.class, () -> service.bookLink(42L, "../bad"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(43L);
            assertThrows(IllegalStateException.class, () -> service.bookLink(42L, "book-1"));
            verifyNoInteractions(client);
        }
    }

    @Test
    void bookLink_缺失或非官方安全链接可以重试() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            for (String link : new String[] {
                "",
                "javascript:alert(1)",
                "https://evil.example/book",
                "https://weread.qq.com.evil.example",
                "https://user@weread.qq.com/book",
                "http://weread.qq.com/book"
            }) {
                when(client.call(anyString(), eq("/book/info"), anyMap()))
                        .thenReturn(json.createObjectNode().put("deepLink", link));
                assertThrows(IllegalStateException.class, () -> service.bookLink(42L, "book-1"));
                nanos.addAndGet(Duration.ofSeconds(31).toNanos());
            }
            when(client.call(anyString(), eq("/book/info"), anyMap()))
                    .thenThrow(new IllegalStateException("微信读书暂时不可用，请稍后重试"))
                    .thenReturn(json.createObjectNode().put("deepLink", "https://weread.qq.com/web/reader/retry"));
            assertThrows(IllegalStateException.class, () -> service.bookLink(42L, "book-1"));
            assertThrows(IllegalStateException.class, () -> service.bookLink(42L, "book-1"));
            nanos.addAndGet(Duration.ofSeconds(31).toNanos());
            assertEquals(
                    "https://weread.qq.com/web/reader/retry",
                    service.bookLink(42L, "book-1").deepLink());
        }
    }

    @Test
    void recent_只展示封面时首屏和翻页均跳过进度查询() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/shelf/sync"), anyMap())).thenReturn(json.readTree("""
                {"books":[{"bookId":"a","readUpdateTime":200,"cover":"first"},
                          {"bookId":"b","readUpdateTime":100,"cover":"second"}]}
                """));
        var first = service.recent(42L, null, 1, false);
        assertEquals("first", first.books().getFirst().cover());
        assertNull(first.books().getFirst().progress());
        assertEquals("200:a", first.nextCursor());
        var next = service.recent(42L, first.nextCursor(), 1, false);
        assertEquals("second", next.books().getFirst().cover());
        assertNull(next.books().getFirst().progress());
        assertNull(next.nextCursor());
        verify(client, times(1)).call(anyString(), eq("/shelf/sync"), anyMap());
        verify(client, never()).call(anyString(), eq("/book/getprogress"), anyMap());
    }

    @Test
    void recent_按阅读时间排序去重并复用缓存() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection());
        when(client.call(anyString(), eq("/shelf/sync"), anyMap())).thenReturn(json.readTree("""
                {"books":[{"bookId":"0","title":"未读","readUpdateTime":0},
                {"bookId":"1","title":"书1","readUpdateTime":100},
                {"bookId":"2","title":"书2","readUpdateTime":200},
                {"bookId":"3","title":"书3","readUpdateTime":300},
                {"bookId":"3","title":"重复","readUpdateTime":300},
                {"bookId":"4","title":"书4","readUpdateTime":400,"deepLink":"https://evil.example"}]}
                """));
        when(client.call(anyString(), eq("/book/getprogress"), anyMap()))
                .thenReturn(json.readTree("{\"book\":{\"progress\":1}}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var result = service.recent(42L, null, 6, true);
            assertEquals(
                    java.util.List.of("4", "3", "2", "1"),
                    result.books().stream().map(book -> book.bookId()).toList());
            assertNull(result.nextCursor());
            assertEquals(1, result.books().getFirst().progress());
            assertNull(result.books().getFirst().deepLink());
            service.recent(42L, null, 6, true);
            service.progress(42L, "4");
            verify(client, times(1)).call(anyString(), eq("/shelf/sync"), anyMap());
            verify(client, times(4)).call(anyString(), eq("/book/getprogress"), anyMap());
            nanos.addAndGet(Duration.ofMinutes(5).plusSeconds(1).toNanos());
            service.recent(42L, null, 6, true);
            verify(client, times(2)).call(anyString(), eq("/shelf/sync"), anyMap());
            verify(client, times(8)).call(anyString(), eq("/book/getprogress"), anyMap());
        }
    }

    @Test
    void recent_每批六本同秒大整数ID完整翻页且只查询当前批次进度() {
        when(mapper.selectOne(any())).thenReturn(connection());
        var shelf = json.createObjectNode();
        var books = shelf.putArray("books");
        for (int i = 12; i >= 0; i--) {
            books.addObject().put("bookId", "90071992547409" + (100 + i)).put("readUpdateTime", 200);
        }
        books.add(books.get(0).deepCopy());
        books.addObject().put("bookId", "unread").put("readUpdateTime", 0);
        when(client.call(anyString(), eq("/shelf/sync"), anyMap())).thenReturn(shelf);
        when(client.call(anyString(), eq("/book/getprogress"), anyMap()))
                .thenReturn(json.createObjectNode()
                        .set("book", json.createObjectNode().put("progress", 42)));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            var first = service.recent(42L, null, 6, true);
            assertEquals(6, first.books().size());
            assertEquals("200:90071992547409105", first.nextCursor());
            verify(client, times(6)).call(anyString(), eq("/book/getprogress"), anyMap());
            var second = service.recent(42L, first.nextCursor(), 6, true);
            assertEquals(6, second.books().size());
            assertEquals("90071992547409106", second.books().getFirst().bookId());
            assertEquals(second, service.recent(42L, first.nextCursor(), 6, true));
            verify(client, times(12)).call(anyString(), eq("/book/getprogress"), anyMap());
            var last = service.recent(42L, second.nextCursor(), 6, true);
            assertEquals(1, last.books().size());
            assertNull(last.nextCursor());
            verify(client, times(13)).call(anyString(), eq("/book/getprogress"), anyMap());
            verify(client, times(1)).call(anyString(), eq("/shelf/sync"), anyMap());
            assertTrue(service.recent(42L, "200:90071992547409112", 6, true)
                    .books()
                    .isEmpty());
        }
    }

    @Test
    void recent_无效游标和单批超限不调用外部接口() {
        for (String cursor : new String[] {"bad", "-1:book", "0:book", "9999999999999999999:book", "1:bad/id"}) {
            assertThrows(IllegalArgumentException.class, () -> service.recent(42L, cursor, 6, true));
        }
        assertThrows(IllegalArgumentException.class, () -> service.recent(42L, null, 0, true));
        assertThrows(IllegalArgumentException.class, () -> service.recent(42L, null, 21, true));
        verifyNoInteractions(client, mapper);
    }

    @Test
    void recent_未绑定及空书架不查询进度() throws Exception {
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertFalse(service.recent(42L, null, 6, true).connected());
            verifyNoInteractions(client);
            when(mapper.selectOne(any())).thenReturn(connection());
            when(client.call(anyString(), eq("/shelf/sync"), anyMap())).thenReturn(json.readTree("{\"books\":[]}"));
            assertTrue(service.recent(42L, null, 6, true).connected());
            assertTrue(service.recent(42L, null, 6, true).books().isEmpty());
            verify(client, never()).call(anyString(), eq("/book/getprogress"), anyMap());
        }
    }

    @Test
    void recent_绑定变化和账号切换不能复用旧缓存() throws Exception {
        var first = connection();
        when(mapper.selectOne(any())).thenReturn(first);
        when(client.call(anyString(), eq("/shelf/sync"), anyMap())).thenReturn(json.readTree("{\"books\":[]}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            service.recent(42L, null, 6, true);
            var next = connection();
            next.setMetaFields("{\"connectionVersion\":\"new-version\"}");
            when(mapper.selectOne(any())).thenReturn(next);
            service.recent(42L, null, 6, true);
            var other = connection();
            other.setUserId(43L);
            other.setAccessTokenCiphertext(crypto.encrypt("user-bind", "wrk-test", "user_bind:43"));
            when(mapper.selectOne(any())).thenReturn(other);
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(43L);
            service.recent(42L, null, 6, true);
            verify(client, times(3)).call(anyString(), eq("/shelf/sync"), anyMap());
        }
    }

    @Test
    void recent_读取期间解绑不返回旧连接数据() throws Exception {
        when(mapper.selectOne(any())).thenReturn(connection()).thenReturn(null);
        when(client.call(anyString(), eq("/shelf/sync"), anyMap())).thenReturn(json.readTree("{\"books\":[]}"));
        try (MockedStatic<StpUtil> auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(42L);
            assertThrows(IllegalStateException.class, () -> service.recent(42L, null, 6, true));
        }
    }
}
