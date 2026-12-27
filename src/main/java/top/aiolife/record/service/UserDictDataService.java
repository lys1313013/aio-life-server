package top.aiolife.record.service;

import com.baomidou.mybatisplus.extension.service.IService;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.req.UserDictDataAdminUpdateReq;
import top.aiolife.record.pojo.req.UserDictDataUpdateReq;
import top.aiolife.record.pojo.vo.UserDictDataSortVO;

import java.util.List;

/**
 * 用户字典数据服务接口
 *
 * @author Lys
 */
public interface UserDictDataService extends IService<UserDictDataEntity> {

    /** 批量校验新增、改选的运动项目，要求本人可用的二级项目及其一级分组均启用。 */
    void requireExerciseTypes(long userId, List<Long> typeIds);

    /** 在支出写事务内锁定并校验本次新增或改选的支付方式，批量导入共用。 */
    void requireExpensePayments(long userId, List<Long> payTypeIds);

    /**
     * 获取用户可见的字典数据（合并基础值和个人配置）
     */
    List<UserDictDataEntity> listUserVisibleDictData(Long userId, String dictType);

    /**
     * 获取用户可见的字典数据
     *
     * @param includeDisabled 是否包含已停用记录。true 用于管理页（可查/可改停用项），false 用于业务页（仅展示启用项）
     */
    List<UserDictDataEntity> listUserVisibleDictData(Long userId, String dictType, boolean includeDisabled);

    /**
     * 分页查询当前用户可见字典数据，包含已停用项，支持标签与启用状态筛选。
     */
    PageResp<UserDictDataEntity> pageVisibleDictData(long userId, String dictType, String dictLabel, Long parentId,
                                                     Integer isEnabled, int page, int pageSize);

    /**
     * 按 ID 查询当前用户或公共模板的原始字典数据，不存在时返回 null。
     */
    UserDictDataEntity getAccessibleById(long userId, long id);

    /**
     * 管理员分页查询公共基础字典数据（user_id 为空）。
     */
    PageResp<UserDictDataEntity> pageBaseDictData(String dictType, String dictLabel, Long parentId,
                                                  Integer isEnabled, int page, int pageSize);

    /**
     * 创建字典数据
     */
    void createDictData(UserDictDataEntity entity, Long userId);

    /**
     * 更新字典数据（支持覆盖基础值）
     */
    void updateDictData(UserDictDataUpdateReq request, Long userId);

    List<UserDictDataSortVO> reSortForUser(long userId, String dictType, Long dragId, Long targetId, String position);

    /**
     * 删除/隐藏字典数据（支持隐藏基础值）
     */
    void deleteDictData(Long id, Long userId);

    /** 创建公共字典，并清理共享缓存。 */
    boolean createBaseDictData(UserDictDataEntity entity);

    /** 修改公共字典，并清理新旧类型的共享缓存。 */
    boolean updateBaseDictData(Long id, UserDictDataAdminUpdateReq request);

    /** 删除公共字典，并清理共享缓存。 */
    boolean deleteBaseDictData(Long id);

    /**
     * 重新排列基础字典数据。
     */
    List<UserDictDataSortVO> reSortBaseDictData(String dictType, Long dragId, Long targetId, String position);
}
