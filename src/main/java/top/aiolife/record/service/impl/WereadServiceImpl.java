package top.aiolife.record.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.vo.WereadBookLinkVO;
import top.aiolife.record.pojo.vo.WereadConnectionVO;
import top.aiolife.record.pojo.vo.WereadRecentVO;
import top.aiolife.record.service.IWereadService;
import top.aiolife.record.weread.WereadClient;
import top.aiolife.record.weread.WereadReadCache;

/** 用户隔离的只读同步。不合并现有阅读记录，不写入微信读书。 */
@Service
@RequiredArgsConstructor
public class WereadServiceImpl implements IWereadService {
    private static final Set<String> MODES = Set.of("weekly", "monthly", "annually", "overall");
    private static final String TOKEN_PURPOSE = "user-bind";
    private final UserThirdPartyAccountMapper mapper;
    private final WereadClient client;
    private final WereadReadCache readCache;
    private final NotificationCryptoService crypto;

    private String cacheScope(UserThirdPartyAccountEntity connection) {
        return connection.getUserId() + ":"
                + DigestUtil.sha256Hex(connection.getId() + ":"
                        + metadata(connection).getString("connectionVersion") + ":" + credential(connection));
    }

    private JsonNode cachedCall(UserThirdPartyAccountEntity connection, String endpoint, Map<String, Object> params) {
        return readCache.read(cacheScope(connection), endpoint, params, () -> {
            JsonNode result = client.call(credential(connection), endpoint, params);
            if ("/book/info".equals(endpoint)
                    && (result == null || safeBookLink(result.path("deepLink").asString("")) == null)) {
                throw new IllegalStateException("该书暂未提供可用的微信读书链接，请稍后重试");
            }
            if ("/shelf/sync".equals(endpoint)
                    && (result == null || !result.path("books").isArray())) {
                throw new IllegalStateException("微信读书书架数据异常，请重试");
            }
            return result;
        });
    }

    @Override
    public WereadRecentVO recent(long userId, String cursor, int size, boolean includeProgress) {
        if (size < 1 || size > 20) {
            throw new IllegalArgumentException("每批图书数量须在 1 到 20 之间");
        }
        long beforeTime = Long.MAX_VALUE;
        String beforeId = "";
        if (StringUtils.hasText(cursor)) {
            if (!cursor.matches("[0-9]{1,19}:[A-Za-z0-9_-]{1,128}")) {
                throw new IllegalArgumentException("图书分页游标无效");
            }
            try {
                beforeTime = Long.parseLong(cursor.substring(0, cursor.indexOf(':')));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("图书分页游标无效");
            }
            if (beforeTime <= 0) {
                throw new IllegalArgumentException("图书分页游标无效");
            }
            beforeId = cursor.substring(cursor.indexOf(':') + 1);
        }
        var connection = find(userId);
        if (!view(connection).connected()) {
            return new WereadRecentVO(false, List.of(), null);
        }
        JsonNode shelf = cachedCall(connection, "/shelf/sync", Map.of());
        if (!shelf.path("books").isArray()) {
            throw new IllegalStateException("微信读书书架数据异常，请重试");
        }
        List<JsonNode> books = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (JsonNode book : shelf.path("books")) {
            String id = book.path("bookId").asString("");
            long time = book.path("readUpdateTime").asLong(0L);
            if (id.matches("[A-Za-z0-9_-]{1,128}")
                    && time > 0
                    && (time < beforeTime || time == beforeTime && id.compareTo(beforeId) > 0)
                    && ids.add(id)) {
                books.add(book);
            }
        }
        // 同一阅读时间按字符串 ID 排序，避免翻页遗漏同秒阅读的书，也不转换大整数 ID。
        books.sort(Comparator.comparingLong(
                        (JsonNode book) -> book.path("readUpdateTime").asLong(0L))
                .reversed()
                .thenComparing(book -> book.path("bookId").asString("")));
        List<WereadRecentVO.Book> result = new ArrayList<>();
        for (JsonNode book : books.stream().limit(size).toList()) {
            String id = book.path("bookId").asString("");
            Integer percent = null;
            if (includeProgress) {
                JsonNode progress = cachedCall(connection, "/book/getprogress", Map.of("bookId", id))
                        .path("book")
                        .path("progress");
                if (progress.isIntegralNumber()
                        && progress.canConvertToInt()
                        && progress.intValue() >= 0
                        && progress.intValue() <= 100) {
                    percent = progress.intValue();
                }
            }
            result.add(new WereadRecentVO.Book(
                    id,
                    book.path("title").asString(""),
                    book.path("author").asString(""),
                    book.path("cover").asString(""),
                    book.path("readUpdateTime").asLong(0L),
                    percent,
                    safeBookLink(book.path("deepLink").asString(""))));
        }
        var latest = find(userId);
        if (latest == null
                || !view(latest).connected()
                || !cacheScope(connection).equals(cacheScope(latest))) {
            throw new IllegalStateException("连接已变更，请重新加载");
        }
        String nextCursor = books.size() > size
                ? result.getLast().readUpdateTime() + ":" + result.getLast().bookId()
                : null;
        return new WereadRecentVO(true, List.copyOf(result), nextCursor);
    }

    private UserThirdPartyAccountEntity find(long userId) {
        return decryptToken(findBinding(userId, false));
    }

    private UserThirdPartyAccountEntity findBinding(long userId, boolean includeDisabled) {
        return mapper.selectOne(new LambdaQueryWrapper<UserThirdPartyAccountEntity>()
                .eq(!includeDisabled, UserThirdPartyAccountEntity::getEnabled, true)
                .eq(UserThirdPartyAccountEntity::getUserId, userId)
                .eq(UserThirdPartyAccountEntity::getPlatform, "weread"));
    }

    private UserThirdPartyAccountEntity requireConnection(long userId) {
        var connection = find(userId);
        if (connection == null || !StringUtils.hasText(connection.getAccessToken())) {
            throw new IllegalStateException("请先在同步设置中连接微信读书");
        }
        return connection;
    }

    @Override
    public WereadConnectionVO connection(long userId) {
        var connection = find(userId);
        return view(connection);
    }

    private WereadConnectionVO view(UserThirdPartyAccountEntity connection) {
        return new WereadConnectionVO(
                connection != null
                        && !Boolean.FALSE.equals(connection.getEnabled())
                        && StringUtils.hasText(connection.getAccessToken()),
                lastSyncTime(connection));
    }

    private JSONObject metadata(UserThirdPartyAccountEntity connection) {
        if (connection == null || !StringUtils.hasText(connection.getMetaFields())) {
            return new JSONObject();
        }
        try {
            JSONObject result = JSON.parseObject(connection.getMetaFields());
            return result == null ? new JSONObject() : result;
        } catch (RuntimeException e) {
            throw new IllegalStateException("微信读书绑定配置格式无效，请重新绑定");
        }
    }

    private LocalDateTime lastSyncTime(UserThirdPartyAccountEntity connection) {
        String value = metadata(connection).getString("lastSyncTime");
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.replace(' ', 'T'));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private String credential(UserThirdPartyAccountEntity connection) {
        return connection.getAccessToken();
    }

    @Override
    @Transactional
    public WereadConnectionVO connect(long userId, String apiKey) {
        client.verifyKey(apiKey);
        mapper.lockWereadUser(userId);
        // 编辑停用项仍更新原记录，不能重复创建或自动启用。
        var connection = findBinding(userId, true);
        if (connection == null) {
            connection = new UserThirdPartyAccountEntity();
            connection.fillCreateCommonField(userId);
            connection.setUserId(userId);
            connection.setPlatform("weread");
            JSONObject meta = new JSONObject();
            meta.put("connectionVersion", UUID.randomUUID().toString());
            connection.setMetaFields(meta.toJSONString());
            connection.setAccessTokenCiphertext(encryptToken(userId, apiKey));
            connection.setAccessToken(apiKey);
            mapper.insert(connection);
        } else {
            JSONObject meta = metadata(connection);
            meta.remove("lastSyncTime");
            meta.put("connectionVersion", UUID.randomUUID().toString());
            mapper.update(
                    null,
                    new LambdaUpdateWrapper<UserThirdPartyAccountEntity>()
                            .eq(UserThirdPartyAccountEntity::getUserId, userId)
                            .eq(UserThirdPartyAccountEntity::getPlatform, "weread")
                            .set(UserThirdPartyAccountEntity::getAccessTokenCiphertext, encryptToken(userId, apiKey))
                            .set(UserThirdPartyAccountEntity::getMetaFields, meta.toJSONString())
                            .set(UserThirdPartyAccountEntity::getUpdateTime, LocalDateTime.now())
                            .set(UserThirdPartyAccountEntity::getUpdateUser, userId));
            connection.setAccessToken(apiKey);
            connection.setMetaFields(meta.toJSONString());
        }
        return view(connection);
    }

    @Override
    @Transactional
    public void disconnect(long userId) {
        mapper.lockWereadUser(userId);
        // 与账号绑定的解绑语义一致，并在逻辑删除前清除敏感凭证。
        mapper.clearWereadCredentials(userId, LocalDateTime.now());
        mapper.delete(new LambdaQueryWrapper<UserThirdPartyAccountEntity>()
                .eq(UserThirdPartyAccountEntity::getUserId, userId)
                .eq(UserThirdPartyAccountEntity::getPlatform, "weread"));
    }

    private void validateMode(String mode) {
        if (!MODES.contains(mode)) {
            throw new IllegalArgumentException("不支持的统计周期");
        }
    }

    private void validateBookId(String bookId) {
        if (bookId == null || !bookId.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalArgumentException("图书 ID 无效");
        }
    }

    @Override
    public JsonNode sync(long userId, String mode, long baseTime) {
        validateMode(mode);
        if (baseTime < 0 || baseTime > Instant.now().getEpochSecond()) {
            throw new IllegalArgumentException("统计日期不能晚于今天");
        }
        var connection = requireConnection(userId);
        String key = credential(connection);
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.set("shelf", cachedCall(connection, "/shelf/sync", Map.of()));
        result.set("notebooks", notebooks(key, false));
        result.set(
                "stats",
                client.call(
                        key,
                        "/readdata/detail",
                        Map.of("mode", mode, "baseTime", "overall".equals(mode) ? 0L : baseTime)));
        LocalDateTime now = LocalDateTime.now();
        int updated = mapper.recordWereadSync(
                connection.getId(), userId, metadata(connection).getString("connectionVersion"), now.toString(), now);
        if (updated == 0) {
            throw new IllegalStateException("连接已变更，请重新同步");
        }
        result.put("lastSyncTime", now.toString());
        return result;
    }

    @Override
    public JsonNode stats(long userId, String mode, long baseTime) {
        validateMode(mode);
        if (baseTime < 0 || baseTime > Instant.now().getEpochSecond()) {
            throw new IllegalArgumentException("统计日期不能晚于今天");
        }
        var connection = requireConnection(userId);
        return cachedCall(
                connection,
                "/readdata/detail",
                Map.of("mode", mode, "baseTime", "overall".equals(mode) ? 0L : baseTime));
    }

    @Override
    public JsonNode statsForUser(long userId, String mode, long baseTime) {
        validateMode(mode);
        if (baseTime < 0) {
            throw new IllegalArgumentException("统计日期不能小于 0");
        }
        var connection = find(userId);
        if (connection == null || !StringUtils.hasText(connection.getAccessToken())) {
            return null;
        }
        return cachedCall(connection, "/readdata/detail", Map.of("mode", mode, "baseTime", baseTime));
    }

    /** 微信读书的 noteCount 仅包含划线；书签和想法分别属于 bookmarkCount 和 reviewCount。 */
    @Override
    public Integer highlightCountForUser(long userId) {
        var connection = requireConnection(userId);
        var all = notebooks(credential(connection), true);
        if (all == null) {
            return null;
        }
        int total = 0;
        for (JsonNode book : all.path("books")) {
            var count = book.path("noteCount");
            if (!count.isIntegralNumber() || !count.canConvertToInt() || count.intValue() < 0) {
                return null;
            }
            total = Math.addExact(total, count.intValue());
        }
        return total;
    }

    private JsonNode notebooks(String key, boolean requireComplete) {
        ArrayNode books = JsonNodeFactory.instance.arrayNode();
        Set<String> ids = new HashSet<>();
        Set<Long> cursors = new HashSet<>();
        Long cursor = null;
        for (int page = 0; page < 50; page++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new IllegalStateException("微信读书笔记读取已取消");
            }
            Map<String, Object> params =
                    cursor == null ? Map.of("count", 100) : Map.of("count", 100, "lastSort", cursor);
            JsonNode response = client.call(key, "/user/notebooks", params);
            JsonNode rows = response.path("books");
            if (requireComplete) {
                var more = response.path("hasMore");
                if (!rows.isArray()
                        || !(more.isBoolean()
                                || more.isIntegralNumber()
                                        && ("0".equals(more.asString("")) || "1".equals(more.asString(""))))) {
                    return null;
                }
            }
            for (JsonNode row : rows) {
                String bookId = row.path("bookId").asString("");
                if (requireComplete && bookId.isBlank()) {
                    return null;
                }
                if (ids.add(bookId)) {
                    books.add(row);
                }
            }
            if (!hasMore(response)) {
                ObjectNode result = ((ObjectNode) response).deepCopy();
                result.set("books", books);
                return result;
            }
            if (!rows.isArray() || rows.isEmpty() || !rows.get(rows.size() - 1).hasNonNull("sort")) {
                throw new IllegalStateException("笔记本分页异常，请重试");
            }
            cursor = rows.get(rows.size() - 1).path("sort").asLong(0L);
            if (!cursors.add(cursor)) {
                throw new IllegalStateException("笔记本分页未推进，请重试");
            }
        }
        throw new IllegalStateException("笔记本数量超过单次读取上限，未完成同步");
    }

    private boolean hasMore(JsonNode response) {
        JsonNode more = response.path("hasMore");
        return more.isBoolean() ? more.asBoolean() : more.asInt(0) != 0;
    }

    @Override
    public JsonNode notes(long userId, String bookId) {
        validateBookId(bookId);
        String key = credential(requireConnection(userId));
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.set("marks", client.call(key, "/book/bookmarklist", Map.of("bookId", bookId)));
        ArrayNode reviews = result.putArray("reviews");
        Set<String> ids = new HashSet<>();
        Set<Long> cursors = new HashSet<>();
        long cursor = 0;
        cursors.add(cursor);
        for (int page = 0; page < 50; page++) {
            JsonNode response =
                    client.call(key, "/review/list/mine", Map.of("bookid", bookId, "synckey", cursor, "count", 20));
            for (JsonNode review : response.path("reviews")) {
                String id = review.path("review")
                        .path("reviewId")
                        .asString(review.path("reviewId").asString(""));
                if (ids.add(id)) {
                    reviews.add(review);
                }
            }
            if (!hasMore(response)) {
                return result;
            }
            if (!response.hasNonNull("synckey")) {
                throw new IllegalStateException("点评分页异常，请重试");
            }
            cursor = response.path("synckey").asLong(0L);
            if (!cursors.add(cursor)) {
                throw new IllegalStateException("点评分页未推进，请重试");
            }
        }
        throw new IllegalStateException("点评数量超过单次读取上限，未完成同步");
    }

    @Override
    public WereadBookLinkVO bookLink(long userId, String bookId) {
        validateBookId(bookId);
        var connection = requireConnection(userId);
        String link = safeBookLink(cachedCall(connection, "/book/info", Map.of("bookId", bookId))
                .path("deepLink")
                .asString(""));
        if (link == null) {
            throw new IllegalStateException("该书暂未提供可用的微信读书链接，请稍后重试");
        }
        return new WereadBookLinkVO(link);
    }

    private String safeBookLink(String link) {
        try {
            URI uri = URI.create(link);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || host == null
                    || !(host.equalsIgnoreCase("weread.qq.com")
                            || host.toLowerCase(Locale.ROOT).endsWith(".weread.qq.com"))
                    || uri.getUserInfo() != null) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        return link;
    }

    @Override
    public JsonNode progress(long userId, String bookId) {
        validateBookId(bookId);
        var connection = requireConnection(userId);
        return cachedCall(connection, "/book/getprogress", Map.of("bookId", bookId));
    }

    private UserThirdPartyAccountEntity decryptToken(UserThirdPartyAccountEntity entity) {
        if (entity != null) {
            String ciphertext = entity.getAccessTokenCiphertext();
            entity.setAccessToken(
                    StringUtils.hasText(ciphertext)
                            ? crypto.decrypt(TOKEN_PURPOSE, ciphertext, aad(entity.getUserId()))
                            : null);
        }
        return entity;
    }

    private String encryptToken(long userId, String token) {
        return crypto.encrypt(TOKEN_PURPOSE, token, aad(userId));
    }

    private static String aad(Long userId) {
        return "user_bind:" + userId;
    }
}
