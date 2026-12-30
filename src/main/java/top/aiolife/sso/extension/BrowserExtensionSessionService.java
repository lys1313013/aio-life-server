package top.aiolife.sso.extension;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.DigestUtil;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.vo.BrowserExtensionSessionVO;

@Service
@RequiredArgsConstructor
public class BrowserExtensionSessionService {
    public static final String ACCESS_PREFIX = "aex-";
    private static final String REFRESH_PREFIX = "aer-";
    private static final String KEYS = "sso:browser-extension:";
    private static final int ACCESS_SECONDS = 900;
    private static final Duration CODE_TTL = Duration.ofMinutes(2);
    private static final Duration SESSION_TTL = Duration.ofDays(30);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();

    // 使用 Redis 时钟，避免服务副本时钟差导致短期凭据边界不一致。
    private static final DefaultRedisScript<Long> ISSUE = new DefaultRedisScript<>("""
            local now = tonumber(redis.call('TIME')[1])
            if ARGV[1] == '' then
                if redis.call('EXISTS', KEYS[1]) ~= 0 then return 0 end
                redis.call('HSET', KEYS[1], 'user', ARGV[2], 'passwordVersion', ARGV[7])
                redis.call('EXPIRE', KEYS[1], ARGV[6])
            elseif redis.call('HGET', KEYS[1], 'refresh') ~= ARGV[1] then
                return 0
            end
            redis.call('HSET', KEYS[1], 'refresh', ARGV[3], 'access', ARGV[4],
                       'accessUntil', now + tonumber(ARGV[5]))
            return 1
            """, Long.class);

    private static final DefaultRedisScript<String> AUTHENTICATE = new DefaultRedisScript<>("""
            local data = redis.call('HMGET', KEYS[1], 'user', 'access', 'accessUntil', 'passwordVersion')
            if data[2] == ARGV[1] and data[4] and tonumber(data[3]) > tonumber(redis.call('TIME')[1]) then
                return data[1] .. ':' .. data[4]
            end
            return nil
            """, String.class);

    private static final DefaultRedisScript<Long> REVOKE = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'refresh') == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final UserMapper userMapper;

    public String authorize(long userId, String authorization, String challenge) {
        String token = StpUtil.getTokenValue();
        if (StpUtil.isSwitch() || token == null || !("Bearer " + token).equals(authorization)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请使用 AIO Life 网页账号登录后授权");
        }
        var user = currentUser(userId);
        // 读完密码版本后再次核对网页会话，避免找回密码期间签发新版本的授权码。
        if (StpUtil.getLoginIdAsLong() != userId) {
            throw expired();
        }
        String code = secret();
        redis.opsForValue().set(codeKey(code, challenge), userId + ":" + passwordVersion(user), CODE_TTL);
        return code;
    }

    public BrowserExtensionSessionVO exchange(String code, String verifier) {
        String challenge = BASE64.encodeToString(DigestUtil.sha256(verifier.getBytes(StandardCharsets.US_ASCII)));
        String authorization = redis.opsForValue().getAndDelete(codeKey(code, challenge));
        return issue(secret(), authorizedUser(authorization), "");
    }

    public BrowserExtensionSessionVO refresh(String refreshToken) {
        String key = sessionKey(refreshToken, REFRESH_PREFIX);
        String digest = DigestUtil.sha256Hex(refreshToken);
        List<Object> session = redis.opsForHash().multiGet(key, List.of("user", "refresh", "passwordVersion"));
        if (!digest.equals(session.get(1))) {
            throw expired();
        }
        var user = requirePasswordVersion(
                currentUser(Long.parseLong((String) session.getFirst())), (String) session.get(2));
        return issue(key.substring(KEYS.length()), user, digest);
    }

    public void revoke(String refreshToken) {
        redis.execute(REVOKE, List.of(sessionKey(refreshToken, REFRESH_PREFIX)), DigestUtil.sha256Hex(refreshToken));
    }

    public long authenticate(String accessToken) {
        String authorization = redis.execute(
                AUTHENTICATE, List.of(sessionKey(accessToken, ACCESS_PREFIX)), DigestUtil.sha256Hex(accessToken));
        return authorizedUser(authorization).getId();
    }

    private BrowserExtensionSessionVO issue(String id, UserEntity user, String previousRefreshDigest) {
        String access = ACCESS_PREFIX + id + "." + secret();
        String refresh = REFRESH_PREFIX + id + "." + secret();
        Long issued = redis.execute(
                ISSUE,
                List.of(KEYS + id),
                previousRefreshDigest,
                user.getId().toString(),
                DigestUtil.sha256Hex(refresh),
                DigestUtil.sha256Hex(access),
                Integer.toString(ACCESS_SECONDS),
                Long.toString(SESSION_TTL.toSeconds()),
                passwordVersion(user));
        if (!Long.valueOf(1).equals(issued)) {
            throw expired();
        }
        return new BrowserExtensionSessionVO(
                user.getId(),
                user.getNickname() == null ? user.getUsername() : user.getNickname(),
                access,
                refresh,
                ACCESS_SECONDS);
    }

    private UserEntity currentUser(long userId) {
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            throw expired();
        }
        return user;
    }

    private UserEntity authorizedUser(String authorization) {
        if (authorization == null) {
            throw expired();
        }
        int separator = authorization.indexOf(':');
        if (separator < 0) {
            throw expired();
        }
        return requirePasswordVersion(
                currentUser(Long.parseLong(authorization.substring(0, separator))),
                authorization.substring(separator + 1));
    }

    private UserEntity requirePasswordVersion(UserEntity user, String expected) {
        if (!passwordVersion(user).equals(expected)) {
            throw expired();
        }
        return user;
    }

    private static String passwordVersion(UserEntity user) {
        // 以 PostgreSQL 当前密码为准，密码事务回滚时已签发的凭据仍可用。
        String password = user.getPassword();
        return DigestUtil.sha256Hex(password == null ? "" : password);
    }

    private static String codeKey(String code, String challenge) {
        return KEYS + "code:" + DigestUtil.sha256Hex(code + "." + challenge);
    }

    private static String sessionKey(String token, String prefix) {
        if (!token.startsWith(prefix)
                || !token.substring(prefix.length()).matches("[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{43}")) {
            throw expired();
        }
        return KEYS + token.substring(prefix.length(), prefix.length() + 43);
    }

    private static String secret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return BASE64.encodeToString(bytes);
    }

    private static ResponseStatusException expired() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "浏览器插件授权已过期，请重新连接 AIO Life");
    }
}
