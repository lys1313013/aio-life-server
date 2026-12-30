package top.aiolife.record.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Metric;
import top.aiolife.sso.mapper.MessageMapper;
import top.aiolife.sso.pojo.vo.MessageVO;
import top.aiolife.sso.service.SecondaryLockMenuResolver;

/** 站内信是持久副本。生成及展示均排除设置了二级锁的来源，避免解锁过期后仍可见。 */
@Service
@RequiredArgsConstructor
public class WeeklyAnalysisService {
    private final HomeSectionAccessGuard access;
    private final SecondaryLockMenuResolver locks;
    private final MessageMapper messages;
    private final ObjectMapper json;

    record Sources(boolean time, boolean exercise, boolean reading) {
        boolean any() {
            return time || exercise || reading;
        }
    }

    Sources sources(long userId) {
        var menus = access.accessibleMenus(userId);
        if (!menus.contains("/message")) {
            return new Sources(false, false, false);
        }
        return new Sources(
                menus.contains("/time/time-tracker")
                        && locks.findLockedMenus(
                                        userId, Set.of("/time/time-tracker", "/time/dashboard", "/time/my-categories"))
                                .isEmpty(),
                menus.contains("/record/exercise")
                        && locks.findLockedMenus(userId, Set.of("/record/exercise", "/my-hub/exercise/category-config"))
                                .isEmpty(),
                menus.contains("/record/weread") && locks.findMatchedPath(userId, "/record/weread") == null);
    }

    public WeeklyAnalysisVO detail(long userId, long messageId) {
        var report = snapshots(userId, List.of(messageId)).get(messageId);
        if (report == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "周报不存在或不可见");
        }
        return report;
    }

    /** 仅接收人接口补齐摘要，管理员、会话列表及数据库普通正文只显示通用通知。 */
    public void fillSummaries(long userId, List<MessageVO> rows) {
        var weekly = rows.stream().filter(row -> row.getWeeklyStart() != null).toList();
        if (weekly.isEmpty()) {
            return;
        }
        var ids = weekly.stream().map(MessageVO::getId).toList();
        var reports = snapshots(userId, ids);
        for (var row : weekly) {
            var report = reports.get(row.getId());
            if (report == null) {
                row.setWeeklyStart(null);
                row.setContent("本期分析暂无可见数据");
                continue;
            }
            var lines = new ArrayList<String>();
            if (report.time() != null) {
                lines.add("时迹　" + report.time().metric().insight());
            }
            if (report.exercise() != null) {
                lines.add(summary(report.exercise().metric()));
            }
            if (report.reading() != null) {
                lines.add(summary(report.reading().metric()));
            }
            row.setContent(String.join("\n\n", lines));
        }
    }

    private static String summary(Metric metric) {
        String comparison = metric.comparison().isEmpty() ? "" : "，" + metric.comparison();
        return metric.label() + "　" + metric.value() + comparison + "。" + metric.insight();
    }

    private Map<Long, WeeklyAnalysisVO> snapshots(long userId, List<Long> ids) {
        var visible = sources(userId);
        Map<Long, WeeklyAnalysisVO> reports = new HashMap<>();
        if (!visible.any()) {
            return reports;
        }
        for (int i = 0; i < ids.size(); i += 100) {
            var batch = ids.subList(i, Math.min(ids.size(), i + 100));
            for (var row : messages.weeklySnapshots(userId, batch)) {
                try {
                    var saved = json.readValue(row.getWeeklySnapshot(), WeeklyAnalysisVO.class);
                    var report = new WeeklyAnalysisVO(
                            saved.period(),
                            saved.previousPeriod(),
                            visible.time() ? WeeklyTimeAnalysis.fromSnapshot(saved.time()) : null,
                            visible.exercise() ? saved.exercise() : null,
                            visible.reading() ? saved.reading() : null);
                    if (report.time() != null || report.exercise() != null || report.reading() != null) {
                        reports.put(row.getId(), report);
                    }
                } catch (JacksonException ex) {
                    throw new IllegalStateException("周报快照读取失败", ex);
                }
            }
        }
        return reports;
    }
}
