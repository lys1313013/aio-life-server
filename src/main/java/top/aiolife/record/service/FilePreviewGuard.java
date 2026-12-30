package top.aiolife.record.service;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpUtil;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.bankcard.mapper.BankCardFileMapper;
import top.aiolife.record.mapper.AttachmentBusinessMapper;
import top.aiolife.record.mapper.IBVideoMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.sso.service.AccountStatusGuard;

/**
 * 文件预览/下载访问守卫。
 * 统一处理 /file/preview、/file/download 系列接口的登录态解析与归属校验，
 * 兼容 &lt;img&gt; 标签无法携带 Authorization 头、只能经 Cookie / URL 参数传递 token 的场景。
 *
 * @author Lys
 */
@Component
@RequiredArgsConstructor
public class FilePreviewGuard {

    private final BankCardFileMapper bankCardFileMapper;
    private final AccountStatusGuard accountStatusGuard;

    private final IBVideoMapper videoMapper;
    private final AttachmentBusinessMapper bindings;

    /**
     * 访问判定结果
     */
    public enum AccessDecision {
        /** 放行 */
        ALLOW,
        /** 未登录（401） */
        UNAUTHORIZED,
        /** 已登录但非属主/管理员（403） */
        FORBIDDEN
    }

    public record Identity(long userId) {}

    /** 解析附件访问身份并核验账号状态。 */
    public Identity resolveIdentity() {
        if (StpUtil.isLogin()) {
            long userId = StpUtil.getLoginIdAsLong();
            return accountStatusGuard.isActive(userId) ? new Identity(userId) : null;
        }
        String tokenName = StpUtil.getTokenName();
        String token = SaHolder.getRequest().getCookieValue(tokenName);
        if (token == null) {
            token = SaHolder.getRequest().getParam(tokenName);
        }
        if (token == null) {
            return null;
        }
        if (token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        Object loginId = StpUtil.getLoginIdByToken(token);
        Long userId = loginId == null ? null : Long.parseLong(loginId.toString());
        if (!accountStatusGuard.isActive(userId)) {
            return null;
        }
        try {
            StpUtil.getStpLogic().checkActiveTimeout(token);
        } catch (NotLoginException e) {
            return null;
        }
        return new Identity(userId);
    }

    /**
     * 判断用户是否为管理员
     *
     * @param userId 用户 ID
     * @return 是否管理员
     */
    public boolean isAdmin(Long userId) {
        if (userId == null) {
            return false;
        }
        List<String> roles = StpUtil.getRoleList(userId);
        return roles != null && roles.contains("admin");
    }

    /**
     * 私有入口要求登录并校验附件归属与业务授权；匿名公开读取使用独立内容地址。
     *
     * @param fileEntity 文件记录
     * @param identity   当前认证身份（未登录为 null）
     * @return 访问判定结果
     */
    public AccessDecision check(AttachmentEntity fileEntity, Identity identity) {
        if (identity == null) {
            return AccessDecision.UNAUTHORIZED;
        }
        Long userId = identity.userId();
        if ("b_video_cover".equals(fileEntity.getBizType())) {
            if (!userId.equals(fileEntity.getUserId()) || fileEntity.getBizId() == null) {
                return AccessDecision.FORBIDDEN;
            }
            return videoMapper.countOwnedVideo(fileEntity.getBizId(), userId) > 0
                    ? AccessDecision.ALLOW
                    : AccessDecision.FORBIDDEN;
        }
        if ("bank_card_template_face".equals(fileEntity.getBizType())) {
            if (isAdmin(userId)) {
                return AccessDecision.ALLOW;
            }
            if (fileEntity.getBizId() == null) {
                return AccessDecision.FORBIDDEN;
            }
            long visible = bankCardFileMapper.countVisibleTemplate(fileEntity.getBizId(), userId);
            return visible > 0 ? AccessDecision.ALLOW : AccessDecision.FORBIDDEN;
        }
        if ("bank_card_face".equals(fileEntity.getBizType())) {
            if (!userId.equals(fileEntity.getUserId())) {
                return AccessDecision.FORBIDDEN;
            }
            if (fileEntity.getBizId() != null
                    && bankCardFileMapper.countOwnedCard(fileEntity.getBizId(), userId) == 0) {
                return AccessDecision.FORBIDDEN;
            }
            return AccessDecision.ALLOW;
        }
        if ("feedback_comment".equals(fileEntity.getBizType())) {
            boolean permitted = fileEntity.getBizId() == null
                    ? userId.equals(fileEntity.getUserId())
                    : fileEntity.getUserId() != null
                            && bindings.countReadableFeedbackComment(
                                            fileEntity.getBizId(), fileEntity.getUserId(), userId, isAdmin(userId))
                                    > 0;
            if (!permitted) {
                return AccessDecision.FORBIDDEN;
            }
            return AccessDecision.ALLOW;
        }
        if (!userId.equals(fileEntity.getUserId())
                && !(isAdmin(userId) && Set.of("feedback", "feedback_comment").contains(fileEntity.getBizType()))) {
            return AccessDecision.FORBIDDEN;
        }
        if (fileEntity.getBizId() != null
                && Set.of(
                                "movie_cover",
                                "read_cover",
                                "device_cover",
                                "wardrobe_item_cover",
                                "household_item_cover",
                                "honor_record",
                                "event_record",
                                "feedback",
                                "feedback_comment",
                                "avatar")
                        .contains(fileEntity.getBizType())) {
            if (fileEntity.getUserId() == null
                    || bindings.countOwned(fileEntity.getBizType(), fileEntity.getBizId(), fileEntity.getUserId())
                            == 0) {
                return AccessDecision.FORBIDDEN;
            }
        }
        return AccessDecision.ALLOW;
    }
}
