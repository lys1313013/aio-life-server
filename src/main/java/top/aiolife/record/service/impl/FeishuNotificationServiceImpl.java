package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.core.util.LogSafeException;
import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.record.mapper.NotificationChannelConfigMapper;
import top.aiolife.record.mapper.NotificationDeliveryMapper;
import top.aiolife.record.mapper.NotificationPreferenceMapper;
import top.aiolife.record.notification.FeishuAppClient;
import top.aiolife.record.notification.NotificationBizType;
import top.aiolife.record.notification.NotificationChannel;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.notification.NotificationRequest;
import top.aiolife.record.pojo.entity.NotificationChannelConfigEntity;
import top.aiolife.record.pojo.entity.NotificationDeliveryEntity;
import top.aiolife.record.pojo.entity.NotificationPreferenceEntity;
import top.aiolife.record.pojo.req.FeishuChannelSaveReq;
import top.aiolife.record.pojo.req.NotificationPreferenceUpdateReq;
import top.aiolife.record.pojo.vo.FeishuChannelConfigVO;
import top.aiolife.record.pojo.vo.FeishuRecipientListVO;
import top.aiolife.record.pojo.vo.FeishuRecipientVO;
import top.aiolife.record.pojo.vo.NotificationPreferenceVO;
import top.aiolife.record.service.FeishuNotificationService;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeishuNotificationServiceImpl implements FeishuNotificationService {

    /** 接收端与正文一起加密。旧载荷没有绑定信息时禁止猜测收件人。 */
    private record PendingMessage(Long configId, String appId, String openId, NotificationRequest request) {
        boolean matches(NotificationChannelConfigEntity config, NotificationDeliveryEntity delivery) {
            return configId != null && configId.equals(config.getId())
                    && StringUtils.hasText(appId) && appId.equals(config.getAppId())
                    && StringUtils.hasText(openId) && openId.equals(config.getReceiverOpenId())
                    && request != null && Objects.equals(delivery.getUserId(), request.receiverUserId())
                    && Objects.equals(delivery.getBizType(), request.bizType())
                    && Objects.equals(delivery.getDedupKey(), request.dedupKey());
        }
    }

    private static final String CHANNEL = "FEISHU";
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_SENDING = "SENDING";
    private static final int SEND_LEASE_MINUTES = 5;
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_RETRY = "RETRY";
    private static final String STATUS_FAILED = "FAILED";
    private static final int MAX_RETRIES = 4;
    private static final long[] RETRY_MINUTES = {1, 5, 30, 120};

    private final NotificationChannelConfigMapper configMapper;
    private final NotificationPreferenceMapper preferenceMapper;
    private final NotificationDeliveryMapper deliveryMapper;
    private final NotificationCryptoService cryptoService;
    private final FeishuAppClient feishuAppClient;
    private final ObjectMapper objectMapper;
    private final DistributedLockExecutor locks;
    private final DataSourceTransactionManager transactionManager;
    private final FeedbackRecipients feedbackRecipients;
    @Autowired(required = false)
    private RedisUtil redisUtil;

    @Override
    public FeishuChannelConfigVO getConfig(long userId) {
        NotificationChannelConfigEntity entity = findConfig(userId);
        boolean configured = entity != null
                && StringUtils.hasText(entity.getAppId())
                && StringUtils.hasText(entity.getAppSecretCiphertext());
        return FeishuChannelConfigVO.builder()
                .configured(configured)
                .isEnabled(configured && Integer.valueOf(1).equals(entity.getIsEnabled()) ? 1 : 0)
                .bound(entity != null && StringUtils.hasText(entity.getReceiverOpenId()))
                .appId(entity == null ? null : entity.getAppId())
                .receiverOpenId(entity == null ? null : entity.getReceiverOpenId())
                .receiverName(entity == null ? null : entity.getReceiverName())
                .openIdMasked(entity == null ? null : maskOpenId(entity.getReceiverOpenId()))
                .build();
    }

    @Override
    public FeishuChannelConfigVO saveConfig(long userId, FeishuChannelSaveReq req) {
        if (req == null) {
            throw new IllegalArgumentException("配置不能为空");
        }
        if ((req.getAppId() != null && !StringUtils.hasText(req.getAppId()))
                || (req.getAppSecret() != null && !StringUtils.hasText(req.getAppSecret()))) {
            throw new IllegalArgumentException("应用凭证不能为空");
        }
        NotificationChannelConfigEntity entity = findConfig(userId);
        boolean creating = entity == null;
        String appId = StringUtils.hasText(req.getAppId())
                ? req.getAppId().trim()
                : creating ? null : entity.getAppId();
        String appSecret = StringUtils.hasText(req.getAppSecret())
                ? req.getAppSecret().trim()
                : creating ? null : cryptoService.decrypt(entity.getAppSecretCiphertext());
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(appSecret)) {
            throw new IllegalArgumentException("首次配置必须填写飞书 App ID 和 App Secret");
        }
        feishuAppClient.verifyCredentials(appId, appSecret);

        if (creating) {
            entity = new NotificationChannelConfigEntity();
            entity.setUserId(userId);
            entity.setChannel(CHANNEL);
            entity.fillCreateCommonField(userId);
        } else {
            entity.fillUpdateCommonField(userId);
        }

        boolean appChanged = !creating && !appId.equals(entity.getAppId());
        boolean credentialsChanged = appChanged || StringUtils.hasText(req.getAppSecret());
        Integer previousEnabled = entity.getIsEnabled();
        if (appChanged) {
            clearBinding(entity);
        }
        entity.setAppId(appId);
        if (creating || credentialsChanged) entity.setAppSecretCiphertext(cryptoService.encrypt(appSecret));

        boolean clearReceiver = req.hasField("openId") && !StringUtils.hasText(req.getOpenId());
        List<FeishuAppClient.Recipient> recipients = null;
        boolean selectReceiver = StringUtils.hasText(req.getOpenId())
                && !req.getOpenId().trim().equals(entity.getReceiverOpenId());
        if (!clearReceiver && (creating || appChanged || selectReceiver)) {
            try {
                recipients = feishuAppClient.listVisibleRecipients(appId, appSecret);
            } catch (Exception e) {
                log.info("飞书应用凭证有效，但未能读取可选接收人，userId={}, reason={}", userId, e.getMessage());
            }
        }

        if (clearReceiver) {
            clearBinding(entity);
        } else if (selectReceiver) {
            String openId = req.getOpenId().trim();
            feishuAppClient.validateOpenId(openId);
            FeishuAppClient.Recipient selected = recipients == null
                    ? null
                    : recipients.stream()
                    .filter(item -> openId.equals(item.openId()))
                    .findFirst()
                    .orElse(null);
            if (recipients != null && !recipients.isEmpty() && selected == null) {
                throw new IllegalArgumentException("所选用户不在当前飞书应用的通讯录范围内");
            }
            bindRecipient(entity, openId, selected == null ? null : selected.name());
        } else if ((creating || appChanged) && recipients != null && recipients.size() == 1) {
            FeishuAppClient.Recipient only = recipients.getFirst();
            bindRecipient(entity, only.openId(), only.name());
        }

        if (req.getIsEnabled() != null) {
            if (req.getIsEnabled() == 1 && !StringUtils.hasText(entity.getReceiverOpenId())) {
                throw new IllegalArgumentException("请选择飞书通知接收人");
            }
            entity.setIsEnabled(req.getIsEnabled());
        } else if (creating || appChanged) {
            // 首次绑定默认启用；换应用时保留原开关，无可用接收人则停用。
            boolean enabled = creating || Integer.valueOf(1).equals(previousEnabled);
            entity.setIsEnabled(enabled && StringUtils.hasText(entity.getReceiverOpenId()) ? 1 : 0);
        }
        if (creating) {
            configMapper.insert(entity);
        } else {
            boolean saveReceiver = appChanged || clearReceiver || selectReceiver;
            var update = new LambdaUpdateWrapper<NotificationChannelConfigEntity>()
                    .eq(NotificationChannelConfigEntity::getId, entity.getId())
                    .eq(NotificationChannelConfigEntity::getUserId, userId)
                    .set(appChanged, NotificationChannelConfigEntity::getAppId, appId)
                    .set(credentialsChanged, NotificationChannelConfigEntity::getAppSecretCiphertext, entity.getAppSecretCiphertext())
                    .set(saveReceiver, NotificationChannelConfigEntity::getReceiverOpenId, entity.getReceiverOpenId())
                    .set(saveReceiver, NotificationChannelConfigEntity::getReceiverName, entity.getReceiverName())
                    .set(appChanged || clearReceiver || req.getIsEnabled() != null,
                            NotificationChannelConfigEntity::getIsEnabled, entity.getIsEnabled())
                    .set(NotificationChannelConfigEntity::getUpdateUser, userId)
                    .set(NotificationChannelConfigEntity::getUpdateTime, entity.getUpdateTime());
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                if (configMapper.update(null, update) != 1) throw new IllegalArgumentException("渠道配置已变化，请刷新重试");
                // 即使稍后重新绑回原接收人，也不恢复本次解绑前的投递。
                if (saveReceiver) cancelPending(userId);
            });
        }
        return getConfig(userId);
    }

    @Override
    public FeishuRecipientListVO listRecipients(long userId) {
        NotificationChannelConfigEntity config = requireConfig(userId, false, false);
        try {
            String appSecret = cryptoService.decrypt(config.getAppSecretCiphertext());
            List<FeishuRecipientVO> items = feishuAppClient
                    .listVisibleRecipients(config.getAppId(), appSecret)
                    .stream()
                    .map(item -> FeishuRecipientVO.builder()
                            .openId(item.openId())
                            .name(item.name())
                            .build())
                    .toList();
            long unnamedCount = items.stream()
                    .filter(item -> !StringUtils.hasText(item.getName()))
                    .count();
            String warning = null;
            if (items.isEmpty()) {
                warning = "应用通讯录范围没有直接授权的用户，可在高级设置中手动填写 open_id";
            } else if (unnamedCount > 0) {
                warning = "部分用户缺少昵称。请在飞书应用中开通“获取用户基本信息”权限并发布新版本";
            }
            return FeishuRecipientListVO.builder().items(items).warning(warning).build();
        } catch (Exception e) {
            return FeishuRecipientListVO.builder()
                    .items(List.of())
                    .warning("无法读取应用可见用户，请开通通讯录基本信息权限，或手动填写 open_id")
                    .build();
        }
    }

    private void cancelPending(long userId) {
        deliveryMapper.update(null, new LambdaUpdateWrapper<NotificationDeliveryEntity>()
                .eq(NotificationDeliveryEntity::getUserId, userId)
                .eq(NotificationDeliveryEntity::getChannel, CHANNEL)
                .in(NotificationDeliveryEntity::getStatus, STATUS_PENDING, STATUS_RETRY, STATUS_SENDING)
                .set(NotificationDeliveryEntity::getStatus, STATUS_FAILED)
                .set(NotificationDeliveryEntity::getProviderCode, "RECIPIENT_CHANGED")
                .set(NotificationDeliveryEntity::getErrorMessage, "飞书接收人已变更")
                .set(NotificationDeliveryEntity::getNextRetryTime, null)
                .set(NotificationDeliveryEntity::getUpdateTime, LocalDateTime.now())
                .set(NotificationDeliveryEntity::getUpdateUser, userId));
    }

    @Override
    @Transactional
    public void deleteConfig(long userId) {
        cancelPending(userId);
        configMapper.delete(new LambdaQueryWrapper<NotificationChannelConfigEntity>()
                .eq(NotificationChannelConfigEntity::getUserId, userId)
                .eq(NotificationChannelConfigEntity::getChannel, CHANNEL));
    }

    @Override
    public void sendTest(long userId) {
        if (redisUtil != null
                && !redisUtil.setIfAbsent("notification:feishu:test:" + userId, "1", 30, TimeUnit.SECONDS)) {
            throw new IllegalStateException("操作过于频繁，请 30 秒后重试");
        }
        NotificationChannelConfigEntity config = requireConfig(userId, true, false);
        NotificationRequest request = new NotificationRequest(
                userId,
                "TEST",
                "AIO Life 飞书通知测试",
                "配置成功，你将在这里收到 AIO Life 的通知。",
                null,
                "test:" + userId + ":" + System.currentTimeMillis()
        );
        FeishuAppClient.SendResult result = send(config, request);
        if (!result.success()) {
            throw new IllegalStateException(result.errorMessage());
        }
    }

    @Override
    public List<NotificationPreferenceVO> listPreferences(long userId) {
        Map<String, NotificationPreferenceEntity> saved = preferenceMapper.selectList(
                        new LambdaQueryWrapper<NotificationPreferenceEntity>()
                                .eq(NotificationPreferenceEntity::getUserId, userId))
                .stream()
                .collect(Collectors.toMap(
                        e -> e.getBizType() + ":" + e.getChannel(),
                        Function.identity()));
        return Arrays.stream(NotificationBizType.values())
                .map(type -> {
                    List<NotificationPreferenceVO.ChannelState> channels = NotificationChannel.ALL.stream()
                            .filter(ch -> !NotificationChannel.WECHAT_MINI.equals(ch)
                                    || type == NotificationBizType.HOME_CARD_REMINDER)
                            .map(ch -> {
                                String key = type.name() + ":" + ch;
                                boolean enabled = saved.containsKey(key)
                                        ? Integer.valueOf(1).equals(saved.get(key).getIsEnabled())
                                        : !NotificationChannel.WECHAT_MINI.equals(ch);
                                return NotificationPreferenceVO.ChannelState.builder()
                                        .channel(ch)
                                        .isEnabled(enabled ? 1 : 0)
                                        .build();
                            })
                            .toList();
                    return NotificationPreferenceVO.builder()
                            .bizType(type.name())
                            .description(type.getDescription())
                            .visible(true)
                            .channels(channels)
                            .build();
                })
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<NotificationPreferenceVO> updatePreferences(long userId, NotificationPreferenceUpdateReq req) {
        if (req == null || req.getItems() == null) {
            throw new IllegalArgumentException("通知偏好不能为空");
        }
        if (req.getItems().isEmpty()) {
            preferenceMapper.delete(new LambdaQueryWrapper<NotificationPreferenceEntity>()
                    .eq(NotificationPreferenceEntity::getUserId, userId));
            return listPreferences(userId);
        }
        Map<String, NotificationPreferenceEntity> saved = preferenceMapper.selectList(
                        new LambdaQueryWrapper<NotificationPreferenceEntity>()
                                .eq(NotificationPreferenceEntity::getUserId, userId))
                .stream()
                .collect(Collectors.toMap(e -> e.getBizType() + ":" + e.getChannel(), Function.identity()));
        for (NotificationPreferenceUpdateReq.Item item : req.getItems()) {
            if (item == null || item.getIsEnabled() == null || (item.getIsEnabled() != 0 && item.getIsEnabled() != 1)) {
                throw new IllegalArgumentException("通知开关必须为 0 或 1");
            }
            NotificationBizType.fromName(item.getBizType());
            if (item.getChannel() == null || !NotificationChannel.ALL.contains(item.getChannel())) {
                throw new IllegalArgumentException("不支持的通知渠道：" + item.getChannel());
            }
            if (NotificationChannel.WECHAT_MINI.equals(item.getChannel())
                    && !NotificationBizType.HOME_CARD_REMINDER.name().equals(item.getBizType())) {
                throw new IllegalArgumentException("微信订阅消息目前仅支持首页卡片提醒");
            }
            NotificationPreferenceEntity entity = saved.get(item.getBizType() + ":" + item.getChannel());
            if (entity == null) {
                entity = new NotificationPreferenceEntity();
                entity.setUserId(userId);
                entity.setBizType(item.getBizType());
                entity.setChannel(item.getChannel());
                entity.fillCreateCommonField(userId);
                entity.setIsEnabled(item.getIsEnabled());
                preferenceMapper.insert(entity);
            } else {
                entity.setIsEnabled(item.getIsEnabled());
                entity.fillUpdateCommonField(userId);
                preferenceMapper.updateById(entity);
            }
        }
        return listPreferences(userId);
    }

    @Override
    public void sendIfEnabled(NotificationRequest request) {
        try {
            validateNotification(request);
            String lockKey = "notification:feishu:enqueue:lock:" + request.receiverUserId() + ":" + request.dedupKey();
            locks.tryRun(lockKey, () -> doSendIfEnabled(request));
        } catch (Exception e) {
            Long userId = request == null ? null : request.receiverUserId();
            String bizType = request == null ? null : request.bizType();
            log.error("飞书通知处理失败，不影响业务主流程，userId={}, bizType={}", userId, bizType, e);
        }
    }

    @Override
    public boolean isChannelEnabled(long userId, String bizType, String channel) {
        NotificationBizType.fromName(bizType);
        if (NotificationChannel.FEISHU.equals(channel)) {
            NotificationChannelConfigEntity config = findConfig(userId);
            if (config == null || !Integer.valueOf(1).equals(config.getIsEnabled())) {
                return false;
            }
        }
        NotificationPreferenceEntity preference = findPreference(userId, bizType, channel);
        return preference == null ? !NotificationChannel.WECHAT_MINI.equals(channel)
                : Integer.valueOf(1).equals(preference.getIsEnabled());
    }

    private void doSendIfEnabled(NotificationRequest request) {
        validateNotification(request);
        NotificationChannelConfigEntity config = findConfig(request.receiverUserId());
        if (config == null || !Integer.valueOf(1).equals(config.getIsEnabled())) {
            return;
        }
        NotificationPreferenceEntity preference = findPreference(request.receiverUserId(), request.bizType(), CHANNEL);
        if (preference != null && !Integer.valueOf(1).equals(preference.getIsEnabled())) {
            return;
        }

        if (deliveryExists(request.dedupKey(), request.receiverUserId(), CHANNEL)) {
            log.debug("飞书通知已投递，跳过重复请求，userId={}, bizType={}",
                    request.receiverUserId(), request.bizType());
            return;
        }

        NotificationDeliveryEntity delivery = new NotificationDeliveryEntity();
        delivery.setId(IdWorker.getId());
        delivery.setDedupKey(request.dedupKey());
        delivery.setUserId(request.receiverUserId());
        delivery.setBizType(request.bizType());
        delivery.setChannel(CHANNEL);
        delivery.setStatus(STATUS_PENDING);
        delivery.setPayloadCiphertext(encryptPayload(new PendingMessage(config.getId(), config.getAppId(),
                config.getReceiverOpenId(), request)));
        delivery.setRetryCount(0);
        delivery.fillCreateCommonField(request.receiverUserId());
        deliveryMapper.insertIfAbsent(delivery);
    }

    @Override
    public void retryPending() {
        List<NotificationDeliveryEntity> deliveries = deliveryMapper.selectList(
                new LambdaQueryWrapper<NotificationDeliveryEntity>()
                        .eq(NotificationDeliveryEntity::getChannel, CHANNEL)
                        .and(wrapper -> wrapper
                                .eq(NotificationDeliveryEntity::getStatus, STATUS_PENDING)
                                .or(retry -> retry
                                        .in(NotificationDeliveryEntity::getStatus, STATUS_RETRY, STATUS_SENDING)
                                        .le(NotificationDeliveryEntity::getNextRetryTime, LocalDateTime.now())))
                        .orderByAsc(NotificationDeliveryEntity::getCreateTime, NotificationDeliveryEntity::getId)
                        .last("LIMIT 50"));
        for (NotificationDeliveryEntity delivery : deliveries) {
            try {
                if (NotificationBizType.HOME_CARD_REMINDER.name().equals(delivery.getBizType())) {
                    if (delivery.getCreateTime().toLocalDate().isBefore(LocalDateTime.now().toLocalDate())) {
                        markFailed(delivery, "EXPIRED", "首页卡片提醒已过期");
                        continue;
                    }
                }
                NotificationChannelConfigEntity config = findConfig(delivery.getUserId());
                if (config == null || !Integer.valueOf(1).equals(config.getIsEnabled())) {
                    markFailed(delivery, "CHANNEL_DISABLED", "飞书渠道已关闭");
                    continue;
                }
                var preference = findPreference(delivery.getUserId(), delivery.getBizType(), CHANNEL);
                if (preference != null && !Integer.valueOf(1).equals(preference.getIsEnabled())) {
                    markFailed(delivery, "CHANNEL_DISABLED", "已关闭该类飞书通知");
                    continue;
                }
                PendingMessage message;
                try {
                    message = objectMapper.readValue(
                            cryptoService.decrypt(delivery.getPayloadCiphertext()), PendingMessage.class);
                } catch (Exception e) {
                    markFailed(delivery, "PAYLOAD_ERROR", "通知重试载荷解析失败");
                    log.error("飞书通知载荷解析失败，deliveryId={}", delivery.getId(), LogSafeException.withoutMessages(e));
                    continue;
                }
                if (message == null || !message.matches(config, delivery)) {
                    markFailed(delivery, "RECIPIENT_CHANGED", "飞书接收人已变更或无法确认");
                    continue;
                }
                if (NotificationBizType.FEEDBACK_ADMIN.name().equals(delivery.getBizType())
                        && !feedbackRecipients.canDeliver(delivery.getUserId())) {
                    markFailed(delivery, "RECIPIENT_REVOKED", "已无反馈管理通知接收资格");
                    continue;
                }
                attempt(delivery, config, message.request());
            } catch (Exception e) {
                // 数据库故障或发送中断不能改写取消状态；已领取的任务到期后可再次领取。
                log.error("飞书通知重试失败，deliveryId={}", delivery.getId(), LogSafeException.withoutMessages(e));
            }
        }
    }

    private void attempt(NotificationDeliveryEntity delivery, NotificationChannelConfigEntity config,
                         NotificationRequest request) {
        // 批次快照仅用于筛选。发送前原子核对当前任务与绑定，外部请求不持有数据库锁。
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseUntil = now.plusMinutes(SEND_LEASE_MINUTES).withNano(0);
        if (deliveryMapper.claimFeishu(delivery, config, now, leaseUntil) != 1) return;
        delivery.setStatus(STATUS_SENDING);
        delivery.setNextRetryTime(leaseUntil);
        FeishuAppClient.SendResult result;
        try {
            result = send(config, request);
        } catch (IllegalArgumentException | IllegalStateException invalidConfig) {
            markFailed(delivery, "CONFIG_ERROR", "飞书凭证或接收人无效");
            return;
        }
        if (result.success()) {
            updateDelivery(delivery, STATUS_SUCCESS, result.providerCode(), null, null, delivery.getRetryCount());
            log.info("飞书通知发送成功，deliveryId={}, userId={}, bizType={}",
                    delivery.getId(), delivery.getUserId(), delivery.getBizType());
            return;
        }
        int retryCount = delivery.getRetryCount() + 1;
        if (result.retryable() && retryCount <= MAX_RETRIES) {
            LocalDateTime nextRetry = LocalDateTime.now().plusMinutes(RETRY_MINUTES[retryCount - 1]);
            updateDelivery(delivery, STATUS_RETRY, result.providerCode(), result.errorMessage(), nextRetry, retryCount);
        } else {
            updateDelivery(delivery, STATUS_FAILED, result.providerCode(), result.errorMessage(), null, retryCount);
        }
        log.warn("飞书通知发送失败，deliveryId={}, userId={}, bizType={}, code={}, retryable={}",
                delivery.getId(), delivery.getUserId(), delivery.getBizType(), result.providerCode(), result.retryable());
    }

    private FeishuAppClient.SendResult send(NotificationChannelConfigEntity config, NotificationRequest request) {
        String appSecret = cryptoService.decrypt(config.getAppSecretCiphertext());
        return feishuAppClient.send(config.getAppId(), appSecret, config.getReceiverOpenId(), request);
    }

    private void updateDelivery(NotificationDeliveryEntity delivery, String status, String providerCode,
                                String errorMessage, LocalDateTime nextRetryTime, int retryCount) {
        // 发送前的失效判断只能终止原快照，发送后的结果只能完成本次租约。
        LocalDateTime expectedTime = delivery.getNextRetryTime();
        deliveryMapper.update(null, new LambdaUpdateWrapper<NotificationDeliveryEntity>()
                .eq(NotificationDeliveryEntity::getId, delivery.getId())
                .eq(NotificationDeliveryEntity::getUserId, delivery.getUserId())
                .eq(NotificationDeliveryEntity::getChannel, CHANNEL)
                .eq(NotificationDeliveryEntity::getStatus, delivery.getStatus())
                .eq(NotificationDeliveryEntity::getRetryCount, delivery.getRetryCount())
                .isNull(expectedTime == null, NotificationDeliveryEntity::getNextRetryTime)
                .eq(expectedTime != null, NotificationDeliveryEntity::getNextRetryTime, expectedTime)
                .set(NotificationDeliveryEntity::getStatus, status)
                .set(NotificationDeliveryEntity::getRetryCount, retryCount)
                .set(NotificationDeliveryEntity::getProviderCode, providerCode)
                .set(NotificationDeliveryEntity::getErrorMessage, errorMessage)
                .set(NotificationDeliveryEntity::getNextRetryTime, nextRetryTime)
                .set(NotificationDeliveryEntity::getUpdateUser, delivery.getUserId())
                .set(NotificationDeliveryEntity::getUpdateTime, LocalDateTime.now()));
    }

    private void markFailed(NotificationDeliveryEntity delivery, String providerCode, String errorMessage) {
        updateDelivery(delivery, STATUS_FAILED, providerCode, errorMessage, null, delivery.getRetryCount());
    }

    private NotificationChannelConfigEntity requireConfig(
            long userId, boolean requireBinding, boolean requireEnabled) {
        NotificationChannelConfigEntity config = findConfig(userId);
        if (config == null) {
            throw new IllegalArgumentException("请先配置飞书应用");
        }
        if (requireBinding && !StringUtils.hasText(config.getReceiverOpenId())) {
            throw new IllegalArgumentException("请先选择飞书通知接收人");
        }
        if (requireEnabled && !Integer.valueOf(1).equals(config.getIsEnabled())) {
            throw new IllegalArgumentException("请先启用飞书通知");
        }
        return config;
    }

    private NotificationChannelConfigEntity findConfig(long userId) {
        return configMapper.selectOne(new LambdaQueryWrapper<NotificationChannelConfigEntity>()
                .eq(NotificationChannelConfigEntity::getUserId, userId)
                .eq(NotificationChannelConfigEntity::getChannel, CHANNEL));
    }

    private NotificationPreferenceEntity findPreference(long userId, String bizType, String channel) {
        return preferenceMapper.selectOne(new LambdaQueryWrapper<NotificationPreferenceEntity>()
                .eq(NotificationPreferenceEntity::getUserId, userId)
                .eq(NotificationPreferenceEntity::getBizType, bizType)
                .eq(NotificationPreferenceEntity::getChannel, channel));
    }

    private boolean deliveryExists(String dedupKey, long userId, String channel) {
        // 先查询当前事务，识别本事务尚未提交的入队，避免同一事务内重复插入。
        if (deliveryExistsInCurrentContext(dedupKey, userId, channel)) {
            return true;
        }
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return false;
        }

        // 外层事务可能持有旧的 REPEATABLE READ 快照。仅挂起事务进行一次普通查询，
        // 读取最新已提交记录；恢复后仍在原事务中插入，回滚语义保持不变。
        // 此时仍持有 Redisson 事件锁，其他实例不能并发插入同一事件。
        TransactionTemplate committedRead = new TransactionTemplate(transactionManager);
        committedRead.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        return Boolean.TRUE.equals(committedRead.execute(status ->
                deliveryExistsInCurrentContext(dedupKey, userId, channel)));
    }

    private boolean deliveryExistsInCurrentContext(String dedupKey, long userId, String channel) {
        return !deliveryMapper.selectList(new LambdaQueryWrapper<NotificationDeliveryEntity>()
                .select(NotificationDeliveryEntity::getId)
                .eq(NotificationDeliveryEntity::getDedupKey, dedupKey)
                .eq(NotificationDeliveryEntity::getUserId, userId)
                .eq(NotificationDeliveryEntity::getChannel, channel)
                .last("LIMIT 1")).isEmpty();
    }

    private String encryptPayload(PendingMessage request) {
        try {
            return cryptoService.encrypt(objectMapper.writeValueAsString(request));
        } catch (Exception e) {
            throw new IllegalStateException("通知载荷加密失败", e);
        }
    }

    private void validateNotification(NotificationRequest request) {
        if (request == null || request.receiverUserId() == null) {
            throw new IllegalArgumentException("通知接收用户不能为空");
        }
        NotificationBizType.fromName(request.bizType());
        if (!StringUtils.hasText(request.title()) || !StringUtils.hasText(request.textContent())) {
            throw new IllegalArgumentException("通知标题和内容不能为空");
        }
        if (!StringUtils.hasText(request.dedupKey()) || request.dedupKey().length() > 128) {
            throw new IllegalArgumentException("通知去重键不能为空且长度不能超过 128");
        }
    }

    private String maskOpenId(String openId) {
        if (!StringUtils.hasText(openId)) {
            return null;
        }
        if (openId.length() <= 10) {
            return "ou_…";
        }
        return openId.substring(0, 6) + "…" + openId.substring(openId.length() - 4);
    }

    private void clearBinding(NotificationChannelConfigEntity entity) {
        entity.setReceiverOpenId(null);
        entity.setReceiverName(null);
        entity.setIsEnabled(0);
    }

    private void bindRecipient(NotificationChannelConfigEntity entity, String openId, String name) {
        entity.setReceiverOpenId(openId);
        entity.setReceiverName(StringUtils.hasText(name) ? name : null);
    }

}
