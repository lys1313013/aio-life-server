package top.aiolife.record.api;

import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.record.mapper.IMemoMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HomeMemoDetailTest {
    private static final long OWN_ID = 9007199254740993L;
    private static final String FULL_CONTENT = "# 完整正文\n\n隐藏内容仍须在显式编辑时获取。\n" + "长内容不能截断，".repeat(200);
    private HomeDetailTestSupport database;
    private MockMvc mvc;

    @BeforeEach
    void setUp() throws Exception {
        database = new HomeDetailTestSupport();
        var memoService = new top.aiolife.record.service.impl.MemoServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(
                memoService, "baseMapper", database.session.getMapper(IMemoMapper.class));
        mvc = database.mvc(new MemoController(memoService));
        database.jdbc.update(
                "INSERT INTO memo(id,user_id,title,content,hidden_content,is_deleted) VALUES (?,7,'隐藏笔记',?,1,0)",
                OWN_ID,
                FULL_CONTENT);
        database.jdbc.update(
                "INSERT INTO memo(id,user_id,title,content,hidden_content,is_deleted) VALUES (20,8,'他人笔记','他人正文',0,0),(30,7,'已删除笔记','已删除正文',0,1)");
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    @Test
    void testDetail_真实SQL读取本人隐藏笔记完整正文并保持字符串ID() throws Exception {
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            identity.when(StpUtil::getLoginIdAsString).thenReturn("7");
            mvc.perform(get("/memo/{id}", OWN_ID))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.id").value(Long.toString(OWN_ID)))
                    .andExpect(jsonPath("$.data.title").value("隐藏笔记"))
                    .andExpect(jsonPath("$.data.content").value(FULL_CONTENT))
                    .andExpect(jsonPath("$.data.hiddenContent").value(true))
                    .andExpect(jsonPath("$.data.favorite").value(false))
                    .andExpect(jsonPath("$.data.userId").doesNotExist())
                    .andExpect(jsonPath("$.data.createUser").doesNotExist());
        }
    }

    @Test
    void testFavorite_独立收藏取消保留正文显隐和内容时间且拒绝跨用户() throws Exception {
        database.jdbc.update("UPDATE memo SET update_time='2026-11-01 12:00:00' WHERE id=?", OWN_ID);
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            identity.when(StpUtil::getLoginIdAsString).thenReturn("7");
            for (boolean favorite : new boolean[] {true, false}) {
                mvc.perform(put("/memo/{id}", OWN_ID)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"favorite\":" + favorite + "}"))
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data").value(true));
                mvc.perform(get("/memo/{id}", OWN_ID))
                        .andExpect(jsonPath("$.data.favorite").value(favorite))
                        .andExpect(jsonPath("$.data.content").value(FULL_CONTENT))
                        .andExpect(jsonPath("$.data.hiddenContent").value(true))
                        .andExpect(jsonPath("$.data.updateTime").value("2026-11-01 12:00:00"));
            }
            for (long id : new long[] {20, 30, 99}) {
                mvc.perform(put("/memo/{id}", id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"favorite\":true}"))
                        .andExpect(jsonPath("$.code").value(ResponseCodeConst.COMMON_FAIL));
            }
            assertEquals(0, database.jdbc.queryForObject("SELECT favorite FROM memo WHERE id=20", Integer.class));
        }
    }

    @Test
    void testDetail_他人ID及伪造查询用户不能读取正文() throws Exception {
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            identity.when(StpUtil::getLoginIdAsString).thenReturn("7");
            mvc.perform(get("/memo/20").param("userId", "8"))
                    .andExpect(jsonPath("$.code").value(ResponseCodeConst.COMMON_FAIL))
                    .andExpect(jsonPath("$.message").value("笔记不存在或无权访问"))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }
    }

    @Test
    void testDetail_软删除与不存在ID统一拒绝() throws Exception {
        try (var identity = mockStatic(StpUtil.class)) {
            identity.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            identity.when(StpUtil::getLoginIdAsString).thenReturn("7");
            for (long id : new long[] {30, 99}) {
                mvc.perform(get("/memo/{id}", id))
                        .andExpect(jsonPath("$.code").value(ResponseCodeConst.COMMON_FAIL))
                        .andExpect(jsonPath("$.message").value("笔记不存在或无权访问"))
                        .andExpect(jsonPath("$.data").doesNotExist());
            }
        }
    }
}
