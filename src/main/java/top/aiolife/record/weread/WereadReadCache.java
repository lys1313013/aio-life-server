package top.aiolife.record.weread;

import cn.hutool.crypto.digest.DigestUtil;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.redis.RedisReadCache;

/** 按用户、绑定版本、接口和参数共享读取结果，失败冷却 30 秒。 */
@Component
@RequiredArgsConstructor
public class WereadReadCache {
    private record Entry(JsonNode data, String error) {}

    private final RedisReadCache cache;
    private final ObjectMapper json;

    public JsonNode read(String scope, String endpoint, Map<String, Object> params, Supplier<JsonNode> fetch) {
        String key = "weread:read:v1:" + scope + ":" + endpoint + ":"
                + DigestUtil.sha256Hex(json.writeValueAsString(new TreeMap<>(params)));
        Entry entry = cache.read(key, Entry.class, value -> value.error() == null ? 300 : 30, () -> {
            try {
                JsonNode data = fetch.get();
                if (data == null || !data.isObject()) {
                    throw new IllegalStateException("微信读书响应格式异常");
                }
                return new Entry(data, null);
            } catch (IllegalStateException error) {
                return new Entry(null, error.getMessage() == null ? "微信读书读取失败" : error.getMessage());
            }
        });
        if (entry.error() != null) {
            throw new IllegalStateException(entry.error());
        }
        return entry.data().deepCopy();
    }
}
