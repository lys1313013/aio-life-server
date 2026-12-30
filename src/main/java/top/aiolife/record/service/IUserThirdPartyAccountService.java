package top.aiolife.record.service;

import com.baomidou.mybatisplus.extension.service.IService;
import java.util.List;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.UserThirdPartyAccountUpdateReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountVerifyReq;
import top.aiolife.record.pojo.vo.UserThirdPartyAccountVerifyVO;

/**
 * 用户绑定服务接口
 */
public interface IUserThirdPartyAccountService extends IService<UserThirdPartyAccountEntity> {

    /**
     * 获取用户指定平台的绑定信息
     * @param userId 用户ID
     * @param platform 平台类型
     * @return 绑定信息
     */
    UserThirdPartyAccountEntity getBindByUserIdAndPlatform(Long userId, String platform);

    /** 查询当前用户的第三方账号绑定信息，仅查询列表展示字段。 */
    default List<UserThirdPartyAccountEntity> listForUser(long userId) {
        return listForUser(userId, false);
    }

    List<UserThirdPartyAccountEntity> listForUser(long userId, boolean includeDisabled);

    boolean setEnabledForUser(long userId, long id, boolean enabled);

    /** 验证当前表单配置，不写入绑定。 */
    UserThirdPartyAccountVerifyVO verifyForUser(long userId, UserThirdPartyAccountVerifyReq request);

    boolean createForUser(long userId, UserThirdPartyAccountEntity entity);

    boolean updateForUser(long userId, UserThirdPartyAccountEntity entity, UserThirdPartyAccountUpdateReq request);

    boolean deleteForUser(long userId, long id);
}
