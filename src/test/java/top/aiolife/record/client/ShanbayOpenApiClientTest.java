package top.aiolife.record.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.provider.impl.ShanbayCardProvider;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.service.achievement.ShanbayAchievementSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ShanbayOpenApiClientTest {
    private static final String KEY = "osb_pat_" + "a".repeat(43);
    private static final String CURRENT = "https://openapi.shanbay.com/wordsapp/user_material_books/current";
    private static final String PROGRESS =
            "https://openapi.shanbay.com/wordsapp/user_material_books/demo/learning/statuses";

    private MockRestServiceServer server;
    private ShanbayCardProvider provider;
    private final ShanbayAchievementSource achievements = mock(ShanbayAchievementSource.class);
    private UserThirdPartyAccountEntity binding;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        var accounts = mock(IUserThirdPartyAccountService.class);
        binding = new UserThirdPartyAccountEntity();
        when(accounts.getBindByUserIdAndPlatform(42L, "shanbay")).thenReturn(binding);
        provider = new ShanbayCardProvider(accounts, new ShanbayOpenApiClient(builder), achievements);
    }

    @Test
    void getCard_任务生成后未完成任务显示未打卡和零分钟() {
        binding.setAccessToken(KEY);
        expectCurrentBook();
        server.expect(requestTo(PROGRESS))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY))
                .andRespond(withStatus(HttpStatus.PRECONDITION_FAILED));
        expectCurrentBook();
        server.expect(requestTo(PROGRESS)).andRespond(withSuccess("""
                {"a_count":20,"a_finished_count":12,"c_count":30,"c_finished_count":16,"learning_time":1112,"is_finished":false}
                """, MediaType.APPLICATION_JSON));

        assertTrue(provider.isVisible(42L));
        var pending = provider.getCard(42L);
        assertEquals("准备中", pending.getValue());
        assertEquals("—", pending.getTotalValue());
        assertEquals(15, pending.getRefreshInterval());
        verifyNoInteractions(achievements);
        var loaded = provider.getCard(42L);
        verify(achievements).observe(eq(42L), eq(binding), eq("demo"), any(), eq(false));
        assertEquals("未打卡", loaded.getValue());
        assertEquals("#ff4d4f", loaded.getValueColor());
        assertEquals("0 分钟", loaded.getTotalValue());
        assertEquals("今日时长", loaded.getTotalTitle());
        assertEquals("https://web.shanbay.com/wordsweb/#/books/setting/demo", loaded.getTitleClickUrl());
        assertEquals(600, loaded.getRefreshInterval());
        server.verify();
    }

    @Test
    void getCard_已打卡按分钟四舍五入() {
        binding.setAccessToken(KEY);
        expectCurrentBook();
        server.expect(requestTo(PROGRESS)).andRespond(withSuccess("""
                {"learning_time":1110,"is_finished":true}
                """, MediaType.APPLICATION_JSON));
        var card = provider.getCard(42L);
        assertEquals("已打卡", card.getValue());
        assertEquals("#3fb27f", card.getValueColor());
        verify(achievements).observe(eq(42L), eq(binding), eq("demo"), any(), eq(true));
        assertEquals("19 分钟", card.getTotalValue());
        server.verify();
    }

    @Test
    void getCard_无词书显示空态且不查询进度() {
        binding.setAccessToken(KEY);
        server.expect(requestTo(CURRENT)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        var empty = provider.getCard(42L);
        assertEquals("未选词书", empty.getValue());
        assertEquals("—", empty.getTotalValue());
        assertEquals("https://web.shanbay.com/wordsweb/#/books", empty.getTitleClickUrl());
        server.verify();
    }

    @Test
    void getCard_仅有用户ID不请求且异常数据不显示为零() {
        binding.setPlatformUsername("legacy-id");
        assertFalse(provider.isVisible(42L));
        assertNull(provider.getCard(42L));

        binding.setAccessToken(KEY);
        expectCurrentBook();
        server.expect(requestTo(PROGRESS)).andRespond(withSuccess("""
                {"a_count":10,"a_finished_count":0,"c_count":0,"c_finished_count":0,"learning_time":"0","is_finished":false}
                """, MediaType.APPLICATION_JSON));
        assertThrows(IllegalStateException.class, () -> provider.getCard(42L));
        server.verify();
    }

    private void expectCurrentBook() {
        server.expect(requestTo(CURRENT))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY))
                .andRespond(
                        withSuccess("{\"id\":\"ignored\",\"materialbook_id\":\"demo\"}", MediaType.APPLICATION_JSON));
    }
}
