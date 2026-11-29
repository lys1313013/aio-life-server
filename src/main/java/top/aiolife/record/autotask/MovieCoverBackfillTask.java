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
import top.aiolife.record.service.MovieCoverBackfillService;

/** 逐条限速补图，豆瓣响应缓慢时也不占用其他定时任务的线程。 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name="aio.life.scheduling.enabled", havingValue="true", matchIfMissing=true)
public class MovieCoverBackfillTask {
    private final MovieCoverBackfillService covers;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("movie-cover-backfill").factory());

    @PostConstruct
    void start() {
        worker.scheduleWithFixedDelay(() -> {
            try {
                covers.processNext();
            } catch (RuntimeException failure) {
                log.error("领取或更新观影补封面任务失败", failure);
            }
        }, 15, 2, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
