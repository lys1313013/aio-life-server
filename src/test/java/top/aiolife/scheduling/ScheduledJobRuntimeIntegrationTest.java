package top.aiolife.scheduling;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import top.aiolife.record.service.VideoCoverWorker;
import top.aiolife.scheduling.pojo.req.ScheduledJobUpdateReq;
import top.aiolife.scheduling.service.ScheduledJobService;
import top.aiolife.support.PostgresFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 真实事务提交、调度器、PostgreSQL 和 Redis 锁。仅模拟视频下载入口。 */
@ActiveProfiles("test")
@SpringBootTest(properties = {"aio.life.scheduling.enabled=true", "aio.life.neo4j.enabled=false"})
@DirtiesContext
class ScheduledJobRuntimeIntegrationTest {
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void isolate(DynamicPropertyRegistry properties) throws IOException {
        var fixture = PostgresFixture.register(properties);
        fixture.execute(Files.readString(Path.of("sql/migrations/V20261110_02_002__data_export_coordinator.sql")));
        REDIS.start();
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @Autowired
    ScheduledJobService jobs;

    @MockitoBean
    VideoCoverWorker video;

    @Test
    void 提交后立即改期且执行中暂停不会被旧回调覆盖() throws Exception {
        var row = jobs.list().stream()
                .filter(job -> "life.video-cover".equals(job.getJobCode()))
                .findFirst()
                .orElseThrow();
        assertTrue(row.isSchedulerEnabled());
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var completed = new CountDownLatch(1);
        when(video.runBatch()).thenAnswer(call -> {
            started.countDown();
            release.await(6, TimeUnit.SECONDS);
            completed.countDown();
            return 0;
        });
        var req = new ScheduledJobUpdateReq();
        req.setScheduleType("FIXED_DELAY");
        req.setIntervalMs(1000);
        req.setInitialDelayMs(0);
        req.setIsEnabled(1);
        req.setRevision(row.getRevision());
        try {
            var saved = jobs.update(row.getId(), req, 1L);
            assertTrue(started.await(3, TimeUnit.SECONDS));
            req.setRevision(saved.getRevision());
            req.setIsEnabled(0);
            assertNull(jobs.update(row.getId(), req, 1L).getNextExecutionTime());
            assertEquals(1, completed.getCount());
        } finally {
            release.countDown();
        }
        assertTrue(completed.await(2, TimeUnit.SECONDS));
        verify(video, after(1300).times(1)).runBatch();
        assertNull(jobs.require(row.getId()).getNextTriggerTime());
        assertEquals(0, jobs.require(row.getId()).getIsEnabled());
        var export = jobs.list().stream()
                .filter(job -> "export.poll".equals(job.getJobCode()))
                .findFirst()
                .orElseThrow();
        assertNotNull(jobs.require(export.getId()).getNextTriggerTime());
    }
}
