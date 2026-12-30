package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.record.mapper.UserAchievementMapper;
import top.aiolife.record.pojo.entity.UserAchievementEntity;
import top.aiolife.record.pojo.vo.AchievementItemVO;
import top.aiolife.record.pojo.vo.AchievementOverviewVO;
import top.aiolife.record.pojo.vo.AchievementWearVO;
import top.aiolife.scheduling.service.ScheduledJobRules;

/** 读取快照不发起第三方请求。授权后的刷新才触发计算，进度和通知均按本人隔离。 */
@Service
@RequiredArgsConstructor
public class AchievementService {
    private final AchievementAccess access;
    private final AchievementRefresh refresh;
    private final UserAchievementMapper mapper;

    public AchievementOverviewVO refresh(long userId) {
        refresh.start(access.resolve(userId, true));
        return overview(userId);
    }

    public AchievementOverviewVO overview(long userId) {
        var scope = access.resolve(userId, true);
        // 先读取刷新状态再查快照，避免最后一批提交后误把旧快照标为已刷新。
        var state = refresh.status(scope);
        var stored = mapper.findByUser(userId).stream()
                .collect(Collectors.toMap(UserAchievementEntity::getBadgeCode, Function.identity()));
        var items = new ArrayList<AchievementItemVO>(scope.catalog().size());
        String wornCode = null;
        LocalDateTime updatedAt = null;
        for (var badge : scope.catalog()) {
            var row = stored.get(badge.code());
            String lock = scope.lock(badge);
            // 换绑保留已获得的纪念章；旧账号的未完成进度不得套到新账号上。
            if (lock != null
                    || row != null
                            && row.getUnlockedAt() == null
                            && badge.platform() != null
                            && (row.getAccountKey() == null
                                    || !row.getAccountKey().equals(scope.account(badge.platform())))) {
                row = null;
            }
            LocalDate unlockedOn = unlockedOn(row);
            boolean unlocked = unlockedOn != null;
            if (unlocked && Integer.valueOf(1).equals(row.getIsWorn())) {
                wornCode = badge.code();
            }
            boolean masked = badge.hidden() && !unlocked;
            if (!masked
                    && row != null
                    && (updatedAt == null || row.getCheckedAt().isAfter(updatedAt))) {
                updatedAt = row.getCheckedAt();
            }
            items.add(new AchievementItemVO(
                    badge.code(),
                    badge.category(),
                    masked ? "隐藏成就" : badge.name(),
                    masked ? "" : badge.condition(),
                    masked || row == null ? null : row.getProgress(),
                    masked ? null : badge.target(),
                    masked ? "" : badge.unit(),
                    badge.hidden(),
                    unlocked,
                    unlockedOn,
                    unlocked && row.getSeenAt() == null,
                    lock,
                    masked || row == null ? null : row.getTrackingSince(),
                    AchievementAccess.menuPaths(badge)));
        }
        return new AchievementOverviewVO(items, state.refreshing(), updatedAt, state.failedSources(), wornCode);
    }

    /** 仅允许选择本人已获得且当前可见的徽章。旧设备摘下旧徽章时不覆盖更新的选择。 */
    @Transactional
    public AchievementWearVO wear(long userId, String code, boolean worn) {
        var scope = access.resolve(userId, true);
        if (!valid(scope, code) || mapper.lockWearOwner(userId, code) == null) {
            throw new IllegalArgumentException("请选择已解锁且可访问的徽章");
        }
        String current = mapper.wornCode(userId);
        if (worn != code.equals(current)) {
            if (current != null && mapper.setWorn(userId, current, 0) != 1) {
                throw new IllegalStateException("佩戴状态已变化，请重试");
            }
            if (worn && mapper.setWorn(userId, code, 1) != 1) {
                throw new IllegalStateException("徽章不可用，请重试");
            }
            current = worn ? code : null;
        }
        return new AchievementWearVO(valid(scope, current) ? current : null);
    }

    private static LocalDate unlockedOn(UserAchievementEntity row) {
        if (row == null || row.getUnlockedAt() == null) {
            return null;
        }
        // 只有汇总进度的来源无法还原达成日，使用首次授予日，后续刷新不会改变它。
        return row.getReachedOn() != null
                ? row.getReachedOn()
                : row.getUnlockedAt().toLocalDate();
    }

    public void markSeen(long userId, List<String> codes) {
        var scope = access.resolve(userId, true);
        if (codes == null
                || codes.isEmpty()
                || codes.size() > scope.catalog().size()
                || new HashSet<>(codes).size() != codes.size()
                || codes.stream().anyMatch(code -> !valid(scope, code))) {
            throw new IllegalArgumentException("请提交当前可见且不重复的成就编号");
        }
        mapper.markSeen(userId, codes, LocalDateTime.now(ScheduledJobRules.ZONE));
    }

    private static boolean valid(AchievementAccess.Scope scope, String code) {
        return code != null
                && scope.catalog().stream().anyMatch(badge -> badge.code().equals(code) && scope.lock(badge) == null);
    }
}
