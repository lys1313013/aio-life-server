package top.aiolife.sso.wechat;

import cn.hutool.crypto.SecureUtil;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.system.service.WechatSystemConfigService;

/** 二维码只携带随机 scene；浏览器持有独立密钥。所有状态迁移原子执行，不延长有效期。 */
@Component
@RequiredArgsConstructor
public class WechatWebTicketStore {
    public static final int EXPIRES_IN = 300;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final StringRedisTemplate redis;
    private final WechatMiniProperties properties;

    @Autowired(required = false)
    private WechatSystemConfigService configuration;

    private WechatMiniProperties settings() {
        return configuration == null ? properties : configuration.snapshot().mini();
    }

    private static final DefaultRedisScript<Long> CREATE = new DefaultRedisScript<>("""
            if redis.call('exists', KEYS[1]) == 1 then return 0 end
            redis.call('hset', KEYS[1], 'secret', ARGV[1], 'state', 'WAITING', 'purpose', ARGV[3])
            if ARGV[3] ~= 'LOGIN' then redis.call('hset', KEYS[1], 'uid', ARGV[4]) end
            redis.call('expire', KEYS[1], ARGV[2])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<String> TRANSITION = new DefaultRedisScript<>("""
            local state = redis.call('hget', KEYS[1], 'state')
            if not state then return 'EXPIRED' end
            local op = ARGV[1]
            local purpose = redis.call('hget', KEYS[1], 'purpose')
            if not purpose then return 'EXPIRED' end
            local uid = redis.call('hget', KEYS[1], 'uid')
            if op == 'status' or op == 'exchange' or op == 'verify' or op == 'revoke' then
              if redis.call('hget', KEYS[1], 'secret') ~= ARGV[2] then return 'DENIED' end
              if op == 'status' then return state end
              if op == 'revoke' then
                if state ~= 'CONSUMED' then redis.call('hset', KEYS[1], 'state', 'CANCELLED') end
                return 'CANCELLED'
              end
              if op == 'exchange' and purpose ~= 'LOGIN' then return 'DENIED' end
              if op == 'verify' and (purpose == 'LOGIN' or purpose ~= ARGV[5] or uid ~= ARGV[3]) then return 'DENIED' end
              if state ~= 'CONFIRMED' then return state end
              if op == 'verify' and redis.call('hget', KEYS[1], 'identity') ~= ARGV[4] then return 'DENIED' end
              redis.call('hset', KEYS[1], 'state', 'CONSUMED')
              return 'USER:' .. uid
            end
            if uid and uid ~= ARGV[2] then return 'DENIED' end
            if op == 'scan' then
              if state == 'WAITING' then
                state = 'SCANNED'
                redis.call('hset', KEYS[1], 'uid', ARGV[2], 'state', state)
              end
              return purpose .. ':' .. state
            end
            if op == 'confirm' and purpose ~= ARGV[3] then return 'DENIED' end
            if op == 'confirm' and state == 'SCANNED' then
              if purpose ~= 'LOGIN' then redis.call('hset', KEYS[1], 'identity', ARGV[4]) end
              redis.call('hset', KEYS[1], 'state', 'CONFIRMED')
              return 'CONFIRMED'
            end
            if op == 'cancel' and state == 'SCANNED' then
              redis.call('hset', KEYS[1], 'state', 'CANCELLED')
              return 'CANCELLED'
            end
            return state
            """, String.class);

    public static String random(int bytes) {
        byte[] value = new byte[bytes];
        RANDOM.nextBytes(value);
        return HexFormat.of().formatHex(value);
    }

    public void create(String scene, String browserSecret, String purpose, Long owner) {
        Long result = redis.execute(
                CREATE,
                List.of(key(scene)),
                SecureUtil.sha256(browserSecret),
                String.valueOf(EXPIRES_IN),
                purpose,
                owner == null ? "" : owner.toString());
        if (!Long.valueOf(1).equals(result)) {
            throw new IllegalStateException("无法创建扫码登录请求");
        }
    }

    public String browser(String scene, String secret, String operation) {
        if (secret == null || !secret.matches("[a-f0-9]{64}")) {
            throw denied();
        }
        return transition(scene, operation, SecureUtil.sha256(secret));
    }

    public String mobile(String scene, long userId, String operation) {
        return transition(scene, operation, String.valueOf(userId));
    }

    public String confirm(String scene, long userId, String purpose, String openid) {
        return transition(scene, "confirm", String.valueOf(userId), purpose, SecureUtil.sha256(openid));
    }

    public boolean consumeVerification(String scene, String secret, long userId, String openid, String purpose) {
        String result = transition(
                scene, "verify", SecureUtil.sha256(secret), String.valueOf(userId), SecureUtil.sha256(openid), purpose);
        return result.equals("USER:" + userId);
    }

    private String transition(String scene, String... args) {
        String result = redis.execute(TRANSITION, List.of(key(scene)), (Object[]) args);
        if (result == null || result.equals("DENIED")) {
            throw denied();
        }
        return result;
    }

    private String key(String scene) {
        if (scene == null || !scene.matches("[a-f0-9]{32}")) {
            throw denied();
        }
        return "auth:wechat:web:" + settings().getAppId() + ":" + scene;
    }

    private ResponseStatusException denied() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "二维码无效或账号不一致，请重新扫码");
    }
}
