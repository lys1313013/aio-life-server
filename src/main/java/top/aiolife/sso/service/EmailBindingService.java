package top.aiolife.sso.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.config.AuthAbuseProperties;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.req.BindEmailReq;
import top.aiolife.sso.pojo.req.EmailBindingCodeReq;
import top.aiolife.sso.pojo.req.VerifyEmailChangeReq;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.sso.wechat.WechatMiniClient;
import top.aiolife.sso.wechat.WechatTicketStore;
import top.aiolife.sso.wechat.WechatWebLoginService;

/** 先验证账号持有人，再通过一次性验证码证明收件地址归属。 */
@Service
@RequiredArgsConstructor
public class EmailBindingService {
    private final UserMapper users;
    private final AuthAttemptStore attempts;
    private final AuthAbuseProperties limits;
    private final IMailService mail;
    private final WechatMiniClient wechat;
    private final WechatWebLoginService web;
    private final WechatTicketStore rate;

    private final ApplicationEventPublisher events;

    public int sendCurrentCode(long userId, String ip) {
        rate.rateLimit("email-current", Long.toString(userId), 5);
        String current = requireCurrentEmail(requireUser(users.selectById(userId)));
        String code = attempts.issueCurrentEmailCode(userId, current, ip);
        mail.sendSimpleEmail(
                current,
                "换绑邮箱身份验证码",
                "您正在申请更换绑定邮箱。原邮箱验证码是：" + code + "，有效期" + AuthAttemptStore.CODE_MINUTES + "分钟。如非本人操作，请勿转发，并检查账号安全。",
                "verify_email",
                ip);
        return limits.getCode().getIntervalSeconds();
    }

    public String verifyChange(long userId, VerifyEmailChangeReq body) {
        rate.rateLimit("email-verify", Long.toString(userId), 10);
        UserEntity user = requireUser(users.selectById(userId));
        String current = requireCurrentEmail(user);
        if (body.currentCode() != null) {
            attempts.consumeCurrentEmailCode(userId, current, body.currentCode());
        } else {
            verifyWechat(user, body.loginCode(), body.scene(), body.browserSecret(), true);
        }
        return attempts.authorizeEmailChange(userId, current);
    }

    public int sendCode(long userId, EmailBindingCodeReq body, String ip) {
        rate.rateLimit("email-binding", Long.toString(userId), 5);
        UserEntity user = requireUser(users.selectById(userId));
        boolean changing = requireMode(user, body.verificationTicket());
        if (!changing) {
            if (StringUtils.hasText(body.password())) {
                if (!PasswordUtil.matches(body.password(), user.getPassword())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "登录密码错误");
                }
            } else {
                verifyWechat(user, body.loginCode(), body.scene(), body.browserSecret(), false);
            }
        }
        requireAvailable(user, body.email());
        String code = changing
                ? attempts.issueNewEmailCode(userId, body.email(), body.verificationTicket(), ip)
                : attempts.issueBindingCode(userId, body.email(), ip);
        String title = changing ? "新邮箱验证码" : "绑定邮箱验证码";
        mail.sendSimpleEmail(
                body.email(),
                title,
                "您的" + title + "是：" + code + "，有效期" + AuthAttemptStore.CODE_MINUTES + "分钟。请勿转发。",
                changing ? "change_email" : "bind_email",
                ip);
        return limits.getCode().getIntervalSeconds();
    }

    private void verifyWechat(UserEntity user, String loginCode, String scene, String secret, boolean changing) {
        String openid = user.getWechatOpenid();
        if (StringUtils.hasText(openid)) {
            if (StringUtils.hasText(loginCode)) {
                if (openid.equals(wechat.exchangeLogin(loginCode).openid())) {
                    return;
                }
            } else if (scene != null && secret != null) {
                web.verifyEmailBinding(user.getId(), openid, scene, secret, changing);
                return;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, changing ? "请使用原邮箱或本人微信验证身份" : "请使用本人微信或登录密码验证身份");
    }

    @Transactional
    @CacheEvict(value = UserProfileCache.CACHE_NAME, key = "#userId")
    public void bind(long userId, BindEmailReq body) {
        UserEntity user = requireUser(users.selectForAuthUpdate(userId));
        boolean changing = requireMode(user, body.verificationTicket());
        requireAvailable(user, body.email());
        if (changing) {
            attempts.consumeNewEmailCode(userId, body.email(), body.verificationTicket(), body.code());
        } else {
            attempts.consumeBindingCode(userId, body.email(), body.code());
        }
        try {
            int changed = users.update(
                    null,
                    new LambdaUpdateWrapper<UserEntity>()
                            .eq(UserEntity::getId, userId)
                            .set(UserEntity::getEmail, body.email())
                            .set(UserEntity::getUpdateTime, LocalDateTime.now())
                            .set(UserEntity::getUpdateUser, userId));
            if (changed != 1) {
                throw new IllegalStateException("绑定失败，请重试");
            }
        } catch (DuplicateKeyException e) {
            throw occupied();
        }
        if (changing) {
            attempts.revokeEmailCredentials(userId, user.getEmail(), body.email());
            events.publishEvent(new EmailChanged(user.getEmail()));
        }
    }

    private UserEntity requireUser(UserEntity user) {
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "账号不存在或已删除");
        }
        return user;
    }

    private String requireCurrentEmail(UserEntity user) {
        if (!StringUtils.hasText(user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前账号尚未绑定邮箱");
        }
        return user.getEmail();
    }

    private boolean requireMode(UserEntity user, String ticket) {
        if (StringUtils.hasText(user.getEmail())) {
            attempts.requireEmailChange(user.getId(), user.getEmail(), ticket);
            return true;
        }
        if (ticket != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "邮箱状态已变更，请重新打开");
        }
        return false;
    }

    private void requireAvailable(UserEntity user, String email) {
        if (email.equalsIgnoreCase(user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "新邮箱不能与原邮箱相同");
        }
        LambdaQueryWrapper<UserEntity> query = new LambdaQueryWrapper<>();
        IlikeQuery.lowerEquals(query, UserEntity::getEmail, email);
        if (users.selectCount(query) > 0) {
            throw occupied();
        }
    }

    record EmailChanged(String previous) {}

    private ResponseStatusException occupied() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "邮箱已被使用");
    }
}
