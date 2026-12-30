package top.aiolife.sso.wechat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.service.LoginSessionService;
import top.aiolife.support.RedisReadFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WechatWebLoginServiceTest {
    WechatMiniClient client = mock(WechatMiniClient.class);
    WechatMiniProperties properties = new WechatMiniProperties();
    WechatTicketStore rate = mock(WechatTicketStore.class);
    WechatWebTicketStore tickets = mock(WechatWebTicketStore.class);
    UserMapper users = mock(UserMapper.class);
    LoginSessionService sessions = mock(LoginSessionService.class);
    WechatAccountService accounts = mock(WechatAccountService.class);
    WechatWebLoginService service = new WechatWebLoginService(
            client, properties, rate, tickets, users, sessions, accounts, RedisReadFixture.cache());
    UserEntity user = new UserEntity();

    @BeforeEach
    void setup() {
        properties.setWebScanEnabled(true);
        properties.setEnabled(true);
        properties.setAppId("wx_test");
        properties.setAppSecret("fixture");
        user.setId(13L);
        user.setWechatOpenid("wx-owner");
        when(users.selectById(13L)).thenReturn(user);
    }

    @Test
    void 默认关闭且关闭时不取码() {
        properties.setWebScanEnabled(false);
        assertFalse(service.available());
        assertThrows(ResponseStatusException.class, () -> service.create("ip"));
        verify(client, never()).webLoginQrCode(same(properties), anyString());
        verifyNoInteractions(tickets);
    }

    @Test
    void 取码失败时入口隐藏且同一版本不重复探测() {
        when(client.webLoginQrCode(same(properties), anyString()))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY))
                .thenReturn("data:image/png;base64,fixture");
        assertFalse(service.available());
        assertFalse(service.available());
        properties.setWebScanEnvVersion("trial");
        assertTrue(service.available());
        assertTrue(service.available());
        properties.setWebScanEnabled(false);
        assertFalse(service.available());
        verify(client, times(2)).webLoginQrCode(same(properties), matches("[a-f0-9]{32}"));
        verifyNoInteractions(rate, tickets, sessions);
    }

    @Test
    void 实际取码失败立即隐藏入口但不阻止已签发票据轮询() {
        when(client.webLoginQrCode(same(properties), anyString()))
                .thenReturn("data:image/png;base64,fixture")
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY))
                .thenReturn("data:image/png;base64,fixture");
        var previous = service.create("ip");
        assertTrue(service.available());
        assertThrows(ResponseStatusException.class, () -> service.create("ip"));
        assertFalse(service.available());
        when(tickets.browser(previous.scene(), previous.browserSecret(), "status"))
                .thenReturn("WAITING");
        assertEquals("WAITING", service.status(previous.scene(), previous.browserSecret()));
        service.create("ip");
        assertTrue(service.available());
        verify(client, times(3)).webLoginQrCode(same(properties), anyString());
    }

    @Test
    void 二维码只含场景且成功取码才保存请求() {
        when(client.webLoginQrCode(same(properties), anyString())).thenReturn("data:image/png;base64,fixture");
        var challenge = service.create("ip");
        assertTrue(challenge.scene().matches("[a-f0-9]{32}"));
        assertTrue(challenge.browserSecret().matches("[a-f0-9]{64}"));
        var order = inOrder(client, tickets);
        order.verify(client).webLoginQrCode(properties, challenge.scene());
        order.verify(tickets).create(challenge.scene(), challenge.browserSecret(), "LOGIN", null);
        verify(rate).rateLimit("web-create", "ip", 10);
    }

    @Test
    void 取码失败不创建请求() {
        when(client.webLoginQrCode(same(properties), anyString())).thenThrow(new IllegalStateException("upstream"));
        assertThrows(IllegalStateException.class, () -> service.create("ip"));
        verifyNoInteractions(tickets, sessions);
    }

    @Test
    void 其他微信身份即使有会话也不能确认() {
        when(client.exchangeLogin("code")).thenReturn(new WechatMiniClient.Identity("other", null));
        assertThrows(ResponseStatusException.class, () -> service.confirm("scene", 13, "LOGIN", "code", "ip"));
        verifyNoInteractions(tickets, sessions);
    }

    @Test
    void 确认只能修改扫码状态不向手机发网页Token() {
        when(client.exchangeLogin("code")).thenReturn(new WechatMiniClient.Identity("wx-owner", null));
        when(tickets.confirm("scene", 13, "LOGIN", "wx-owner")).thenReturn("CONFIRMED");
        assertEquals("CONFIRMED", service.confirm("scene", 13, "LOGIN", "code", "ip"));
        verifyNoInteractions(sessions);
    }

    @Test
    void 未确认取消过期重放均不能签发会话() {
        for (String status : new String[] {"WAITING", "SCANNED", "CANCELLED", "EXPIRED", "CONSUMED"}) {
            when(tickets.browser("scene", "secret", "exchange")).thenReturn(status);
            assertThrows(ResponseStatusException.class, () -> service.exchange("scene", "secret", "ip"));
        }
        verifyNoInteractions(sessions);
    }

    @Test
    void 仅无密码且已绑定微信的账号可请求首次设密() {
        user.setPassword("already-set");
        assertThrows(ResponseStatusException.class, () -> service.createPasswordChallenge(13, "ip"));
        assertThrows(
                ResponseStatusException.class,
                () -> service.initializePassword(13, "scene", "secret", "new-password", "ip"));
        user.setPassword(null);
        user.setWechatOpenid(null);
        assertThrows(ResponseStatusException.class, () -> service.createPasswordChallenge(13, "ip"));
        verifyNoInteractions(tickets, accounts, sessions);
    }

    @Test
    void 未确认或密码超长不能完成设密() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.initializePassword(13, "scene", "secret", "密".repeat(25), "ip"));
        verifyNoInteractions(tickets);
        assertThrows(
                ResponseStatusException.class,
                () -> service.initializePassword(13, "scene", "secret", "new-password", "ip"));
        verifyNoInteractions(accounts, sessions);
    }

    @Test
    void 兑换时重新检查已删除账号() {
        when(tickets.browser("scene", "secret", "exchange")).thenReturn("USER:14");
        assertThrows(ResponseStatusException.class, () -> service.exchange("scene", "secret", "ip"));
        verifyNoInteractions(sessions);
    }

    @Test
    void 原子消费之后复用浏览器会话签发() {
        when(tickets.browser("scene", "secret", "exchange")).thenReturn("USER:13");
        service.exchange("scene", "secret", "ip");
        var order = inOrder(tickets, users, sessions, accounts);
        order.verify(tickets).browser("scene", "secret", "exchange");
        order.verify(users).selectById(13L);
        order.verify(sessions).complete(user, "ip", true);
    }
}
