package top.aiolife.record.autotask;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import top.aiolife.record.service.DoubanTitleFetchService;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;

/** 逐条查询豆瓣标题，等待远程响应时不占用常规定时任务线程。 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "aio.life.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class DoubanTitleFetchTask {
    private final DoubanTitleFetchService titles;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("douban-title-fetch").factory());

    @PostConstruct
    void start() {
        for (MediaType media : MediaType.values()) {
            worker.scheduleWithFixedDelay(() -> {
                try {
                    titles.processNext(media);
                } catch (RuntimeException failure) {
                    log.error("领取或更新豆瓣 {} 标题查询任务失败", media, failure);
                }
            }, 15, 2, TimeUnit.SECONDS);
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
