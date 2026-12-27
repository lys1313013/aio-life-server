package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import top.aiolife.record.pojo.entity.NotificationChannelConfigEntity;
import top.aiolife.record.pojo.entity.NotificationDeliveryEntity;

@Mapper
public interface NotificationDeliveryMapper extends BaseMapper<NotificationDeliveryEntity> {
    /** 冲突时保留已有投递，避免并发入队插入重复事件或让重复键异常中止外层事务。 */
    @Insert("""
        INSERT INTO notification_delivery (id, dedup_key, user_id, biz_type, channel, status, payload_ciphertext,
            retry_count, next_retry_time, provider_code, error_message,
            create_user, create_time, update_user, update_time, is_deleted)
        VALUES (#{id}, #{dedupKey}, #{userId}, #{bizType}, #{channel}, #{status}, #{payloadCiphertext},
            #{retryCount}, #{nextRetryTime}, #{providerCode}, #{errorMessage},
            #{createUser}, #{createTime}, #{updateUser}, #{updateTime}, #{isDeleted})
        ON CONFLICT DO NOTHING
        """)
    int insertIfAbsent(NotificationDeliveryEntity entity);

    /** 逐条领取仍可发送的飞书任务。SENDING 期间 next_retry_time 表示租约截止时间。 */
    @Update("""
        UPDATE notification_delivery d
        SET status = 'SENDING', next_retry_time = #{leaseUntil}, update_time = #{now}, update_user = d.user_id
        WHERE d.id = #{row.id} AND d.user_id = #{row.userId} AND d.channel = 'FEISHU' AND d.is_deleted = 0
          AND d.status = #{row.status} AND d.retry_count = #{row.retryCount}
          AND d.next_retry_time IS NOT DISTINCT FROM #{row.nextRetryTime}
          AND (d.status = 'PENDING' OR (d.status IN ('RETRY', 'SENDING') AND d.next_retry_time <= #{now}))
          AND EXISTS (
              SELECT 1 FROM notification_channel_config c
              WHERE c.id = #{config.id} AND c.user_id = d.user_id AND c.channel = d.channel
                AND c.is_deleted = 0 AND c.is_enabled = 1 AND c.app_id = #{config.appId}
                AND c.receiver_open_id = #{config.receiverOpenId}
                AND c.app_secret_ciphertext = #{config.appSecretCiphertext})
          AND NOT EXISTS (
              SELECT 1 FROM notification_preference p
              WHERE p.user_id = d.user_id AND p.channel = d.channel AND p.biz_type = d.biz_type
                AND p.is_deleted = 0 AND p.is_enabled = 0)
        """)
    int claimFeishu(@Param("row") NotificationDeliveryEntity row,
                    @Param("config") NotificationChannelConfigEntity config,
                    @Param("now") LocalDateTime now, @Param("leaseUntil") LocalDateTime leaseUntil);
}
