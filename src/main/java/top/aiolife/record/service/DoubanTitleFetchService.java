package top.aiolife.record.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.record.mapper.DoubanTitleFetchMapper;
import top.aiolife.record.util.DoubanSubjectUrl;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;

@Service
@RequiredArgsConstructor
@Slf4j
public class DoubanTitleFetchService {
    private static final int MAX_ATTEMPTS = 5;
    private final DoubanTitleFetchMapper jobs;
    private final IMovieService movies;
    private final IReadRecordService reads;

    public static String pendingTitle(String subjectId) {
        return statusTitle(subjectId, "标题待补全");
    }

    public static boolean isLookupTitle(String subjectId, String title) {
        return pendingTitle(subjectId).equals(title) || failedTitle(subjectId).equals(title);
    }

    private static String failedTitle(String subjectId) {
        return statusTitle(subjectId, "标题未查到");
    }

    private static String statusTitle(String subjectId, String status) {
        return subjectId.length() <= 230
                ? "豆瓣条目 " + subjectId + "（" + status + "）"
                : "豆瓣条目（" + status + "）";
    }

    public void enqueue(MediaType media, List<Long> ids) {
        if (!ids.isEmpty()) jobs.enqueue(media, ids);
    }

    public void processNext(MediaType media) {
        var job = jobs.claim(media);
        if (job == null) return;
        if (!pendingTitle(job.externalKey()).equals(job.title())) {
            jobs.clear(media, job);
            return;
        }

        String title = null;
        int attempts = 0;
        Integer retryMinutes = null;
        try {
            var subject = DoubanSubjectUrl.fromId(media, job.externalKey());
            title = switch (media) {
                case MOVIE -> movies.resolveDoubanTitle(subject);
                case BOOK -> reads.resolveDoubanTitle(subject);
            };
        } catch (RuntimeException failure) {
            attempts = job.attempts() + 1;
            if (attempts < MAX_ATTEMPTS) {
                retryMinutes = 1 << (attempts - 1);
            } else {
                title = failedTitle(job.externalKey());
            }
            log.warn("豆瓣 {} 条目 {} 标题查询失败，第 {} 次", media, job.externalKey(), attempts);
        }

        if (jobs.finish(media, job, title, retryMinutes, attempts) == 0) {
            jobs.clear(media, job);
        }
    }
}
