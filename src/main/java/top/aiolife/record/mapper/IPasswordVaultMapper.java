package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.PasswordVaultEntity;
import top.aiolife.record.pojo.vo.VaultArchiveRowVO;

/**
 * 密码库Mapper
 *
 * @author Lys
 * @date 2026/04/28
 */
@Mapper
public interface IPasswordVaultMapper extends BaseMapper<PasswordVaultEntity> {
    /** 初始化与写入按用户串行，空库也有稳定的锁。 */
    @Select("SELECT id FROM sys_user WHERE id=#{userId} AND is_deleted=0 FOR UPDATE")
    @Options(useCache=false, flushCache=Options.FlushCachePolicy.TRUE)
    Long lockOwner(@Param("userId") long userId);

    /** 初始化或恢复前必须确认库为空，计入逻辑删除行。 */
    @Select("SELECT COUNT(*) FROM password_vault WHERE user_id=#{userId}")
    long countAll(@Param("userId") long userId);

    /** 仅专用加密备份包含逻辑删除行，普通列表仍按逻辑删除过滤。 */
    @Select("""
            SELECT id, title, website, category, username, password, salt, remark,
                   favorite, is_deleted, create_time, update_time
            FROM password_vault WHERE user_id=#{userId} ORDER BY id
            """)
    @Options(useCache=false, flushCache=Options.FlushCachePolicy.TRUE)
    List<VaultArchiveRowVO> archive(@Param("userId") long userId);
}
