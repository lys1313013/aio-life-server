package top.aiolife.record.service.impl;

import java.io.ByteArrayInputStream;
import java.net.URI;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.api.PublicImageController;
import top.aiolife.record.mapper.CreativeWorkMapper;
import top.aiolife.record.mapper.PublicImageMapper;
import top.aiolife.record.service.CreativeWorkService;
import top.aiolife.record.service.PublicImageService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static top.aiolife.support.ImageFixtures.image;

class Top250CoverIntegrationTest extends BaseIntegrationTest {
    @Autowired
    CreativeWorkService catalog;

    @Autowired
    CreativeWorkMapper works;

    @Autowired
    PublicImageMapper publicImages;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SqlSession session;

    @ParameterizedTest
    @CsvSource({
        "movie,24001,1292052,movie_poster,photo/s_ratio_poster,p99001122,s_ratio_poster",
        "book,24002,1007305,book_cover,subject/l,s99001122,l"
    })
    void 已缓存封面匿名读取且掉榜后撤销公开资格(
            String media, long listId, String subject, String type, String path, String key, String variant)
            throws Exception {
        var work = works.findSubject(media + "_subject", subject);
        String source = "https://img1.doubanio.com/view/" + path + "/public/" + key + ".jpg";
        work.setCoverUrl(source + "?size=1");
        works.updateById(work);
        String fallback = "/creative-works/" + work.getId() + "/ranking-cover";
        assertEquals(
                fallback, catalog.top250(media, listId, TEST_USER_ID).getFirst().getCoverPath());

        String hash = "e".repeat(64);
        byte[] png = image("png");
        jdbc.update("""
            INSERT INTO storage_object(id,bucket,object_key,content_hash,file_size,content_type)
            VALUES (99001122,'fixture','top250.png',?,?,'image/png')
            """, hash, png.length);
        jdbc.update("""
            INSERT INTO external_resource(id,platform,resource_type,external_key,variant,source_url,state,storage_object_id)
            VALUES (99001122,'douban',?,?,'other',?,'READY',99001122)
            """, type, key, source.replace("img1.", "img2.").replace("/" + variant + "/", "/other/"));
        jdbc.update("""
            INSERT INTO attachment(id,file_key,storage_object_id,user_id,biz_type,biz_id,is_public)
            VALUES (99001122,gen_random_uuid(),99001122,1,'device_cover',1,0)
            """);
        session.clearCache();
        assertEquals(
                fallback, catalog.top250(media, listId, TEST_USER_ID).getFirst().getCoverPath());
        assertNull(publicImages.selectPublished(hash));

        jdbc.update(
                "UPDATE external_resource SET variant=?, source_url=? WHERE id=99001122",
                variant,
                source.replace("img1.", "img2."));
        session.clearCache();
        var item = catalog.top250(media, listId, TEST_USER_ID).getFirst();
        String url = URI.create(item.getCoverPath()).getPath();
        String publicPath = "/f/" + hash + ".png";
        assertTrue(url.endsWith(publicPath), url);
        var storage = mock(MinioUtil.class);
        when(storage.getFile("fixture", "top250.png")).thenAnswer(call -> new ByteArrayInputStream(png));
        var mvc = MockMvcBuilders.standaloneSetup(
                        new PublicImageController(new PublicImageService(publicImages, storage)))
                .build();
        var response = mvc.perform(get(publicPath))
                .andExpect(status().isOk())
                .andExpect(content().bytes(png))
                .andExpect(content().contentType("image/png"))
                .andReturn()
                .getResponse();
        String etag = response.getHeader("ETag");
        mvc.perform(get(publicPath).header("If-None-Match", etag)).andExpect(status().isNotModified());

        jdbc.update(
                "UPDATE ranking_list_item SET is_deleted=1 WHERE ranking_list_id=? AND creative_work_id=?",
                listId,
                work.getId());
        session.clearCache();
        mvc.perform(get(publicPath).header("If-None-Match", etag)).andExpect(status().isNotFound());
        verify(storage, times(1)).getFile("fixture", "top250.png");
    }
}
