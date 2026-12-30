package top.aiolife.sso.service;

import java.time.LocalDateTime;
import java.time.Year;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UsernameChangeLogMapper;
import top.aiolife.sso.pojo.entity.UsernameChangeLogEntity;
import top.aiolife.sso.pojo.req.ChangeUsernameReq;
import top.aiolife.sso.pojo.vo.UsernameChangeVO;

@Service
@RequiredArgsConstructor
public class UsernameChangeService {
    private static final int ANNUAL_LIMIT = 2;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final UserMapper users;
    private final UsernameChangeLogMapper logs;

    public UsernameChangeVO status(long userId) {
        return status(userId, Year.now(ZONE).getValue());
    }

    private UsernameChangeVO status(long userId, int year) {
        var state = users.usernameState(userId, year);
        if (state == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号不存在或已删除");
        }
        return new UsernameChangeVO(state.username(), year, Math.max(0, ANNUAL_LIMIT - state.changeCount()));
    }

    @Transactional
    @CacheEvict(value = UserProfileCache.CACHE_NAME, key = "#userId")
    public UsernameChangeVO change(long userId, ChangeUsernameReq body) {
        // 等待行锁后再取时间、读取最新已提交的修改记录，避免跨年或并发时误算额度。
        if (users.lockUsername(userId) == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号不存在或已删除");
        }
        LocalDateTime now = changeTime();
        UsernameChangeVO current = status(userId, now.getYear());
        if (!current.accountUsername().equals(body.currentUsername())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "登录账号已变更，请重新打开后修改");
        }
        if (current.accountUsername().equalsIgnoreCase(body.newUsername())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新账号不能与当前账号相同");
        }
        if (current.remainingChanges() == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "今年的账号修改次数已用完");
        }
        int remaining = current.remainingChanges() - 1;
        try {
            // 由有效账号的 lower(username) 唯一索引裁决并发占用。
            if (users.changeUsername(userId, body.newUsername(), now) != 1) {
                throw new IllegalStateException("账号修改失败，请重试");
            }
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该登录账号已被使用");
        }
        record(userId, current.accountUsername(), body.newUsername(), userId, now);
        return new UsernameChangeVO(body.newUsername(), current.year(), remaining);
    }

    /** 管理员编辑其他用户时，由调用方在同一事务内锁定账号并完成更新。 */
    public void recordAdminChange(long userId, String oldUsername, String newUsername, long operatorId) {
        record(userId, oldUsername, newUsername, operatorId, changeTime());
    }

    private static LocalDateTime changeTime() {
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MICROS);
    }

    private void record(long userId, String oldUsername, String newUsername, long operatorId, LocalDateTime now) {
        var log = new UsernameChangeLogEntity();
        log.setUserId(userId);
        log.setOldUsername(oldUsername);
        log.setNewUsername(newUsername);
        log.setCreateUser(operatorId);
        log.setChangeYear(now.getYear());
        log.setChangeTime(now);
        if (logs.insert(log) != 1) {
            throw new IllegalStateException("账号变更记录保存失败，请重试");
        }
    }
}
