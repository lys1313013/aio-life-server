package top.aiolife.record.service.impl;

import org.jsoup.Connection;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.record.pojo.req.MovieReq;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.record.util.DoubanSubjectUrl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MovieServiceImplRexxarTest {

    private final IAttachmentService fileService = mock(IAttachmentService.class);
    private final MovieServiceImpl movieService = new MovieServiceImpl(
            fileService, mock(RecordImageService.class), TransactionOperations.withoutTransaction());
    private final JsonMapper objectMapper =
            JsonMapper.builderWithJackson2Defaults().build();

    private static final DoubanSubjectUrl.Subject SUBJECT =
            DoubanSubjectUrl.parse("https://movie.douban.com/subject/1300200/");
    private static final String MOBILE = "https://m.douban.com/movie/subject/1300200/";
    private static final String RESTRICTED = "{\"msg\":\"need_permission\",\"code\":1000}";
    private static final String MISSING = "{\"msg\":\"traversal_error\",\"code\":404}";

    @Test
    void fetchDetails_接口权限不足且后续返回404时保留权限提示() {
        var error = assertThrows(IllegalArgumentException.class, () -> fetchWithResponses(RESTRICTED, MISSING));
        assertEquals("豆瓣限制了该条目的访问权限，可能需要登录后查看。请仅保存链接或手动填写信息。", error.getMessage());
    }

    @Test
    void fetchDetails_普通404不推断反爬或权限不足() {
        var error = assertThrows(IllegalArgumentException.class, () -> fetchWithResponses(MISSING, MISSING));
        assertEquals("解析豆瓣链接失败，请稍后再试或手动填写信息。", error.getMessage());
    }

    @Test
    void fetchDetails_电影接口受限但剧集可用时正常导入() throws Exception {
        var result = fetchWithResponses(RESTRICTED, "{\"title\":\"测试剧集\"}");
        assertEquals("测试剧集", result.getTitle());
        assertEquals(2, result.getType());
    }

    private MovieReq fetchWithResponses(String movie, String tv) throws Exception {
        var api = mock(Connection.class, RETURNS_SELF);
        var response = mock(Connection.Response.class);
        when(api.execute()).thenReturn(response);
        when(response.body()).thenReturn(movie, tv);
        var mobile = mock(Connection.class, RETURNS_SELF);
        when(mobile.get()).thenThrow(new HttpStatusException("Not Found", 404, MOBILE));
        try (var network = mockStatic(Jsoup.class)) {
            network.when(() -> Jsoup.connect("https://m.douban.com/rexxar/api/v2/movie/1300200"))
                    .thenReturn(api);
            network.when(() -> Jsoup.connect("https://m.douban.com/rexxar/api/v2/tv/1300200"))
                    .thenReturn(api);
            network.when(() -> Jsoup.connect(MOBILE)).thenReturn(mobile);
            return movieService.fetchDetails(SUBJECT);
        }
    }

    @Test
    void applyRexxarData_解析当前CoverImage结构() throws Exception {
        JsonNode root = objectMapper.readTree("""
                {
                  "title": "问苍茫",
                  "cover": {
                    "image": {
                      "large": {"url": "https://img1.doubanio.com/view/photo/l/public/p2901874168.jpg"}
                    }
                  },
                  "cover_url": "https://img1.doubanio.com/view/photo/m_ratio_poster/public/p2901874168.jpg",
                  "directors": [{"name": "王伟"}],
                  "episodes_count": 32
                }
                """);
        MovieReq result = new MovieReq();
        result.setType(1);

        movieService.applyRexxarData(root, result);

        assertEquals("问苍茫", result.getTitle());
        assertEquals("https://img1.doubanio.com/view/photo/l/public/p2901874168.jpg", result.getCoverImgUrl());
        assertEquals("王伟", result.getDirector());
        assertEquals(32, result.getTotalProgress());
        assertEquals(2, result.getType());
    }

    @Test
    void applyRexxarData_兼容旧Pic结构() throws Exception {
        JsonNode root = objectMapper.readTree("""
                {
                  "title": "测试电影",
                  "pic": {"large": "https://example.com/cover.jpg"},
                  "durations": ["126分钟"]
                }
                """);
        MovieReq result = new MovieReq();
        result.setType(1);

        movieService.applyRexxarData(root, result);

        assertEquals("https://example.com/cover.jpg", result.getCoverImgUrl());
        assertEquals(126, result.getTotalProgress());
        assertEquals(1, result.getType());
    }

    @Test
    void prepareCover_上传成功后回填FileId() {
        MovieReq result = new MovieReq();
        result.setCoverImgUrl("https://img1.doubanio.com/cover.jpg");
        AttachmentVO file = new AttachmentVO();
        file.setId("cover-file-id");
        when(fileService.prepareCover(anyString(), any())).thenReturn(() -> file);

        movieService.prepareCover(result, true).run();

        assertEquals("cover-file-id", result.getFileId());
        verify(fileService).prepareCover(anyString(), any());
    }

    @Test
    void prepareCover_保存阶段上传失败时不再静默忽略() {
        MovieReq result = new MovieReq();
        result.setCoverImgUrl("https://img1.doubanio.com/cover.jpg");
        when(fileService.prepareCover(anyString(), any())).thenThrow(new IllegalStateException("MinIO unavailable"));

        IllegalStateException exception =
                assertThrows(IllegalStateException.class, () -> movieService.prepareCover(result, true));

        assertEquals("封面图上传失败，请确认 MinIO 服务可用后重试", exception.getMessage());
    }
}
