package top.aiolife.sso.service;

import java.time.Year;
import java.time.ZoneId;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.req.ChangeUsernameReq;
import top.aiolife.sso.pojo.vo.UsernameChangeVO;

@Service
@RequiredArgsConstructor
public class UsernameChangeService {
    private static final int ANNUAL_LIMIT = 2;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final UserMapper users;

    public UsernameChangeVO status(long userId) {
        return status(users.usernameState(userId, false));
    }

    private UsernameChangeVO status(UserMapper.UsernameState state) {
        if (state == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号不存在或已删除");
        int year = Year.now(ZONE).getValue();
        int used = Objects.equals(state.changeYear(), year) ? state.changeCount() : 0;
        return new UsernameChangeVO(state.username(), year, Math.max(0, ANNUAL_LIMIT - used));
    }

    @Transactional
    @CacheEvict(value = "userInfo", key = "#userId")
    public UsernameChangeVO change(long userId, ChangeUsernameReq body) {
        UsernameChangeVO current = status(users.usernameState(userId, true));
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
            // 由有效账号的 lower(username) 唯一索引裁决并发占用，冲突时计数一并回滚。
            if (users.changeUsername(userId, body.newUsername(), current.year(), ANNUAL_LIMIT - remaining) != 1) {
                throw new IllegalStateException("账号修改失败，请重试");
            }
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该登录账号已被使用");
        }
        return new UsernameChangeVO(body.newUsername(), current.year(), remaining);
    }
}
