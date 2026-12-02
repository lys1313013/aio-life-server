package top.aiolife.sso.extension;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.crypto.digest.DigestUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.vo.BrowserExtensionSessionVO;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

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
                redis.call('HSET', KEYS[1], 'user', ARGV[2])
                redis.call('EXPIRE', KEYS[1], ARGV[6])
            elseif redis.call('HGET', KEYS[1], 'refresh') ~= ARGV[1] then
                return 0
            end
            redis.call('HSET', KEYS[1], 'refresh', ARGV[3], 'access', ARGV[4],
                       'accessUntil', now + tonumber(ARGV[5]))
            return 1
            """, Long.class);

    private static final DefaultRedisScript<String> AUTHENTICATE = new DefaultRedisScript<>("""
            local data = redis.call('HMGET', KEYS[1], 'user', 'access', 'accessUntil')
            if data[2] == ARGV[1] and tonumber(data[3]) > tonumber(redis.call('TIME')[1]) then
                return data[1]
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
        if (StpUtil.isSwitch() || authorization == null
                || !authorization.equals("Bearer " + StpUtil.getTokenValue())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请使用 AIO Life 网页账号登录后授权");
        }
        String code = secret();
        redis.opsForValue().set(codeKey(code, challenge), Long.toString(userId), CODE_TTL);
        return code;
    }

    public BrowserExtensionSessionVO exchange(String code, String verifier) {
        String challenge = BASE64.encodeToString(DigestUtil.sha256(verifier.getBytes(StandardCharsets.US_ASCII)));
        String userId = redis.opsForValue().getAndDelete(codeKey(code, challenge));
        if (userId == null) throw expired();
        return issue(secret(), currentUser(userId), "");
    }

    public BrowserExtensionSessionVO refresh(String refreshToken) {
        String key = sessionKey(refreshToken, REFRESH_PREFIX);
        String digest = DigestUtil.sha256Hex(refreshToken);
        List<Object> session = redis.opsForHash().multiGet(key, List.of("user", "refresh"));
        if (!digest.equals(session.get(1))) throw expired();
        return issue(key.substring(KEYS.length()), currentUser((String) session.getFirst()), digest);
    }

    public void revoke(String refreshToken) {
        redis.execute(REVOKE, List.of(sessionKey(refreshToken, REFRESH_PREFIX)),
                DigestUtil.sha256Hex(refreshToken));
    }

    public long authenticate(String accessToken) {
        String userId = redis.execute(AUTHENTICATE, List.of(sessionKey(accessToken, ACCESS_PREFIX)),
                DigestUtil.sha256Hex(accessToken));
        if (userId == null) throw expired();
        return Long.parseLong(userId);
    }

    private BrowserExtensionSessionVO issue(String id, UserEntity user, String previousRefreshDigest) {
        String access = ACCESS_PREFIX + id + "." + secret();
        String refresh = REFRESH_PREFIX + id + "." + secret();
        Long issued = redis.execute(ISSUE, List.of(KEYS + id), previousRefreshDigest, user.getId().toString(),
                DigestUtil.sha256Hex(refresh), DigestUtil.sha256Hex(access), Integer.toString(ACCESS_SECONDS),
                Long.toString(SESSION_TTL.toSeconds()));
        if (!Long.valueOf(1).equals(issued)) throw expired();
        return new BrowserExtensionSessionVO(user.getId(),
                user.getNickname() == null ? user.getUsername() : user.getNickname(), access, refresh, ACCESS_SECONDS);
    }

    private UserEntity currentUser(String userId) {
        UserEntity user = userMapper.selectById(Long.valueOf(userId));
        if (user == null) throw expired();
        return user;
    }

    private static String codeKey(String code, String challenge) {
        return KEYS + "code:" + DigestUtil.sha256Hex(code + "." + challenge);
    }

    private static String sessionKey(String token, String prefix) {
        if (!token.startsWith(prefix) || !token.substring(prefix.length()).matches("[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{43}")) {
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
