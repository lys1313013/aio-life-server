package top.aiolife;

import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/04 13:53
 */
@EnableCaching
// 由 SaTokenRedisDao 提供带独立键前缀的同一套 RedisTemplate 实现。
@SpringBootApplication(exclude = SaTokenDaoForRedisTemplate.class)
public class AioLifeMain {
    public static void main(String[] args) {
        SpringApplication.run(AioLifeMain.class, args);
    }
}
