package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;

@Mapper
public interface UserThirdPartyAccountMapper extends BaseMapper<UserThirdPartyAccountEntity> {
    /** 导航只需要平台标识，避免读取用户名和凭据。 */
    @Select("""
        SELECT platform FROM user_third_party_account
        WHERE user_id=#{userId} AND is_deleted=0 AND is_enabled=1
          AND ((platform='weread' AND access_token_ciphertext IS NOT NULL)
               OR (platform<>'weread' AND platform_username ~ '[^[:space:]]'))
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<String> selectBoundPlatformsForNavigation(@Param("userId") long userId);

    /** 两个微信读书配置入口按用户串行写入，避免并发创建重复绑定。 */
    @Select("SELECT id FROM sys_user WHERE id = #{userId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockWereadUser(@Param("userId") Long userId);

    /** 原子清除同步时间和凭证，保留其他元数据；随后由服务逻辑删除绑定。 */
    @Update("""
        UPDATE user_third_party_account SET access_token_ciphertext=NULL,
          meta_fields=COALESCE(meta_fields, '{}'::jsonb) - 'lastSyncTime',
          update_time=#{now}, update_user=#{userId}
        WHERE user_id=#{userId} AND platform='weread' AND is_deleted=0
        """)
    int clearWereadCredentials(@Param("userId") long userId, @Param("now") LocalDateTime now);

    /** 用连接版本防止旧请求覆盖换绑后的状态；只修改同步时间这个 JSON 键。 */
    @Update("""
        UPDATE user_third_party_account SET
          meta_fields=jsonb_set(COALESCE(meta_fields, '{}'::jsonb), '{lastSyncTime}',
            to_jsonb(CAST(#{syncTime} AS text)), true),
          update_time=#{now}, update_user=#{userId}
        WHERE id=#{id} AND user_id=#{userId} AND platform='weread' AND is_deleted=0 AND is_enabled=1
          AND meta_fields ->> 'connectionVersion' = #{version}
        """)
    int recordWereadSync(
            @Param("id") long id,
            @Param("userId") long userId,
            @Param("version") String version,
            @Param("syncTime") String syncTime,
            @Param("now") LocalDateTime now);
}
