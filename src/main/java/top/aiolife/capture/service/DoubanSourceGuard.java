package top.aiolife.capture.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.aiolife.core.pojo.entity.BaseEntity;
import top.aiolife.record.mapper.IMovieMapper;
import top.aiolife.record.mapper.ReadRecordMapper;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.util.DoubanSubjectUrl;
import top.aiolife.sso.mapper.UserMapper;

import static top.aiolife.capture.service.CaptureValues.conflict;

/** 豆瓣新增和导入入口在各自的写入事务中共享同一个用户锁。 */
@Service
@RequiredArgsConstructor
public class DoubanSourceGuard {
    private final UserMapper users;
    private final IMovieMapper movies;
    private final ReadRecordMapper reads;

    public static DoubanSubjectUrl.Subject optionalSubject(String url, DoubanSubjectUrl.MediaType expected) {
        if (url == null || url.isBlank()) {
            return null;
        }
        DoubanSubjectUrl.Subject subject;
        try {
            subject = DoubanSubjectUrl.parse(url);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (subject.mediaType() != expected) {
            throw new IllegalArgumentException("条目与记录类型不一致");
        }
        if (subject.subjectId().length() > 255) {
            throw new IllegalArgumentException("外部条目ID过长");
        }
        return subject;
    }

    public BaseEntity lockExisting(long user, DoubanSubjectUrl.Subject s) {
        lockUser(user);
        return find(user, s, true);
    }

    /** 在导入事务中一次锁定当前账号和本批已有书籍，覆盖与跳过均使用锁后的记录。 */
    public Map<String, ReadRecordEntity> lockBooks(long user, List<String> subjectIds) {
        lockUser(user);
        var existing = new HashMap<String, ReadRecordEntity>();
        for (var book : reads.lockDoubanBooks(user, subjectIds)) {
            if (existing.putIfAbsent(book.getExternalKey(), book) != null) {
                throw conflict("该豆瓣图书已有多条历史记录，请先在阅读页面处理重复记录");
            }
        }
        return existing;
    }

    /** 耗时准备之前先检查用户。最终写入必须再调用 lockExisting。 */
    public BaseEntity previewExisting(long user, DoubanSubjectUrl.Subject subject) {
        if (users.selectById(user) == null) {
            throw CaptureValues.missing();
        }
        return find(user, subject, false);
    }

    private void lockUser(long user) {
        if (users.selectForAuthUpdate(user) == null) {
            throw CaptureValues.missing();
        }
    }

    public BaseEntity find(long user, DoubanSubjectUrl.Subject s, boolean lock) {
        List<? extends BaseEntity> matches;
        if (s.mediaType() == DoubanSubjectUrl.MediaType.BOOK) {
            matches = lock
                    ? reads.captureLockSubjects(user, s.subjectId())
                    : reads.selectList(new LambdaQueryWrapper<ReadRecordEntity>()
                            .eq(ReadRecordEntity::getUserId, user)
                            .eq(ReadRecordEntity::getPlatform, "douban")
                            .eq(ReadRecordEntity::getExternalKey, s.subjectId()));
        } else {
            matches = lock
                    ? movies.captureLockSubjects(user, s.subjectId())
                    : movies.selectList(new LambdaQueryWrapper<MovieEntity>()
                            .eq(MovieEntity::getUserId, user)
                            .eq(MovieEntity::getPlatform, "douban")
                            .eq(MovieEntity::getExternalKey, s.subjectId()));
        }
        if (matches.size() > 1) {
            throw conflict("该豆瓣条目已有多条历史记录，请先在阅读或观影页面处理重复记录");
        }
        return matches.isEmpty() ? null : matches.getFirst();
    }
}
