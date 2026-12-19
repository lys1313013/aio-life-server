package top.aiolife.config;

import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Jackson 3 会话与旧版 Redis DAO 的对象类型不兼容。
 * 令牌映射、会话和活跃时间使用同一前缀，避免旧登录状态影响重新登录。
 */
@Component
public class SaTokenRedisDao extends SaTokenDaoForRedisTemplate {
    private static final String PREFIX = "aio:sa:v2:";

    @Override
    public String wrapKey(String key) {
        return PREFIX + key;
    }

    /** 父类扫描返回物理键，调用方继续使用无前缀的逻辑键。 */
    @Override
    public List<String> searchData(String prefix, String keyword, int start, int size, boolean sortType) {
        return super.searchData(prefix, keyword, start, size, sortType).stream()
                .map(key -> key.substring(PREFIX.length()))
                .toList();
    }
}
