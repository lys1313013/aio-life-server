package top.aiolife.record.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.record.mapper.CreativeWorkMapper.Source;
import top.aiolife.record.mapper.MovieCoverBackfillMapper;
import top.aiolife.record.mapper.MovieCoverBackfillMapper.Candidate;

@Service
@Slf4j
@RequiredArgsConstructor
public class MovieCoverBackfillService {
    private static final int MAX_ATTEMPTS = 5;
    private final MovieCoverBackfillMapper jobs;
    private final CreativeWorkService works;
    private final IMovieService movies;

    /** subjects 为空列表时没有工作；null 表示用户主动选择整个观影库。 */
    public int enqueue(long userId, List<String> subjects) {
        if (subjects != null && subjects.isEmpty()) {
            return 0;
        }
        long afterId = 0;
        int queued = 0;
        while (true) {
            var page = jobs.candidates(userId, afterId, subjects);
            if (page.isEmpty()) {
                return queued;
            }
            var sources = page.stream()
                    .map(row -> new Source("douban", row.externalKey()))
                    .distinct()
                    .toList();
            var cached = works.cachedMovieSubjects(sources);
            var missing = page.stream()
                    .filter(row -> !cached.contains(row.externalKey()))
                    .map(Candidate::id)
                    .toList();
            if (!missing.isEmpty()) {
                queued += jobs.enqueue(userId, missing);
            }
            afterId = page.getLast().id();
        }
    }

    public void processNext() {
        var job = jobs.claim();
        if (job == null) {
            return;
        }
        int failures = 0;
        Integer retryMinutes = null;
        try {
            if (jobs.needsCover(job)) {
                movies.ensureDoubanCover(job.url(), job.userId());
            }
        } catch (RuntimeException failure) {
            failures = job.attempts() + 1;
            if (failures < MAX_ATTEMPTS) {
                retryMinutes = 1 << (failures - 1);
            }
            log.warn("观影记录 {} 补封面失败，第 {} 次", job.id(), failures, failure);
        }
        jobs.finish(job.id(), job.leaseUntil(), retryMinutes, failures);
    }
}
