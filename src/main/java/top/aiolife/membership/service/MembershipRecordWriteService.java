package top.aiolife.membership.service;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.membership.mapper.IMembershipMapper;
import top.aiolife.membership.pojo.entity.MembershipProviderEntity;
import top.aiolife.membership.pojo.entity.MembershipRecordEntity;
import top.aiolife.membership.pojo.req.MembershipReq;
import top.aiolife.membership.pojo.vo.MembershipProviderVO;
import top.aiolife.membership.pojo.vo.MembershipStatsVO;
import top.aiolife.membership.pojo.vo.MembershipVO;

/** 记录所有权、平台引用和持久化必须处于同一事务。 */
@Service
@RequiredArgsConstructor
public class MembershipRecordWriteService {
    private static final String STATUS_ACTIVE = "active";
    private static final String STATUS_RENEWING = "renewing";
    private static final String STATUS_EXPIRING = "expiring";
    private static final String STATUS_EXPIRED = "expired";
    private static final long DEFAULT_REMIND_DAYS = 7;
    private static final String LIFETIME = "lifetime";
    private static final String DEFAULT_BILLING_CYCLE = "month";
    private static final BigDecimal DAYS_PER_MONTH = BigDecimal.valueOf(30);
    private static final Map<String, Period> BILLING_CYCLES = Map.of(
            "week", Period.ofWeeks(1),
            "two_weeks", Period.ofWeeks(2),
            "month", Period.ofMonths(1),
            "two_months", Period.ofMonths(2),
            "quarter", Period.ofMonths(3),
            "half_year", Period.ofMonths(6),
            "year", Period.ofYears(1),
            "two_years", Period.ofYears(2),
            "three_years", Period.ofYears(3),
            "five_years", Period.ofYears(5));

    private final IMembershipMapper mapper;
    private final MembershipProviderService providers;

    public List<MembershipRecordEntity> list(long userId) {
        return mapper.listOrdered(userId, LocalDate.now());
    }

    /** 当前用户订阅列表，附带平台信息、状态和剩余天数。 */
    public List<MembershipVO> listVOs(long userId) {
        LocalDate today = LocalDate.now();
        var entities = mapper.listOrdered(userId, today);
        Map<Long, MembershipProviderVO> platformMap = providers.findAll(
                entities.stream().map(MembershipRecordEntity::getProviderId).toList());
        return entities.stream()
                .map(entity -> toVO(
                        entity, today, entity.getProviderId() == null ? null : platformMap.get(entity.getProviderId())))
                .toList();
    }

    public MembershipRecordEntity getOwned(long userId, Long id) {
        return mapper.selectOne(new LambdaQueryWrapper<MembershipRecordEntity>()
                .eq(MembershipRecordEntity::getId, id)
                .eq(MembershipRecordEntity::getUserId, userId));
    }

    /** 当前用户订阅详情；不存在时返回 null。 */
    public MembershipVO detailVO(long userId, long id) {
        return toVO(getOwned(userId, id), LocalDate.now());
    }

    /** 新增订阅并返回完整视图。 */
    @Transactional
    public MembershipVO createVO(long userId, MembershipReq req) {
        return toVO(create(userId, req), LocalDate.now());
    }

    /** 更新订阅并返回完整视图。 */
    @Transactional
    public MembershipVO updateVO(long userId, MembershipReq req) {
        return toVO(update(userId, req), LocalDate.now());
    }

    public String status(MembershipRecordEntity entity, LocalDate today) {
        return calcStatus(entity, today);
    }

    public MembershipStatsVO stats(long userId) {
        return stats(userId, LocalDate.now());
    }

    MembershipStatsVO stats(long userId, LocalDate today) {
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        var totals = mapper.aggregateStats(userId, today, today.plusDays(DEFAULT_REMIND_DAYS), monthEnd);
        MembershipStatsVO vo = new MembershipStatsVO();
        vo.setActiveCount(Math.toIntExact(totals.getActiveCount()));
        vo.setExpiringCount(Math.toIntExact(totals.getExpiringCount()));
        vo.setRenewingCount(Math.toIntExact(totals.getRenewingCount()));
        vo.setExpiredCount(Math.toIntExact(totals.getExpiredCount()));
        vo.setExpiringThisMonthCount(Math.toIntExact(totals.getExpiringThisMonthCount()));
        vo.setRenewingThisMonthCount(Math.toIntExact(totals.getRenewingThisMonthCount()));
        vo.setMonthlyAmount(totals.getMonthlyAmount());
        return vo;
    }

    public void delete(long userId, Long id) {
        mapper.update(
                null,
                new LambdaUpdateWrapper<MembershipRecordEntity>()
                        .eq(MembershipRecordEntity::getId, id)
                        .eq(MembershipRecordEntity::getUserId, userId)
                        .set(MembershipRecordEntity::getIsDeleted, 1)
                        .set(MembershipRecordEntity::getUpdateUser, userId)
                        .set(MembershipRecordEntity::getUpdateTime, LocalDateTime.now()));
    }

    private void normalizePeriod(MembershipReq req, MembershipRecordEntity previous) {
        String cycle =
                previous == null || req.getBillingCycle() != null ? req.getBillingCycle() : previous.getBillingCycle();
        if (LIFETIME.equals(cycle)) {
            boolean switching = previous == null || !LIFETIME.equals(previous.getBillingCycle());
            if (switching || req.hasField("expiryDate")) {
                req.setExpiryDate(null);
            }
            if (switching || req.getAutoRenew() != null) {
                req.setAutoRenew(0);
            }
            return;
        }
        LocalDate startDate =
                previous == null || req.hasField("startDate") ? req.getStartDate() : previous.getStartDate();
        LocalDate expiryDate =
                previous == null || req.hasField("expiryDate") ? req.getExpiryDate() : previous.getExpiryDate();
        if (expiryDate == null) {
            throw new IllegalArgumentException("到期日期不能为空");
        }
        if (startDate != null && expiryDate.isBefore(startDate)) {
            throw new IllegalArgumentException("到期日期不能早于开通日期");
        }
    }

    public void normalizeCost(MembershipReq req) {
        String billingCycle = req.getBillingCycle();
        if (billingCycle == null || billingCycle.isBlank()) {
            billingCycle = DEFAULT_BILLING_CYCLE;
            req.setBillingCycle(billingCycle);
        }
        if (req.getPrice() != null && req.getPrice().signum() < 0) {
            throw new IllegalArgumentException("支付金额不能小于0");
        }
        if (req.getMonthlyAmount() != null && req.getMonthlyAmount().signum() < 0) {
            throw new IllegalArgumentException("月均金额不能小于0");
        }
        if (LIFETIME.equals(billingCycle)) {
            req.setMonthlyAmount(BigDecimal.ZERO.setScale(2));
            return;
        }
        Period period = BILLING_CYCLES.get(billingCycle);
        if (period == null) {
            throw new IllegalArgumentException("不支持的计费周期");
        }
        if (req.getMonthlyAmount() == null) {
            req.setMonthlyAmount(calculateMonthlyAmount(req.getPrice(), period));
        } else {
            req.setMonthlyAmount(req.getMonthlyAmount().setScale(2, RoundingMode.HALF_UP));
        }
    }

    private String calcStatus(MembershipRecordEntity entity, LocalDate today) {
        if (entity.getExpiryDate() == null) {
            return STATUS_ACTIVE;
        }
        if (entity.getExpiryDate().isBefore(today)) {
            return STATUS_EXPIRED;
        }
        if (!entity.getExpiryDate().isAfter(today.plusDays(DEFAULT_REMIND_DAYS))) {
            return Integer.valueOf(1).equals(entity.getAutoRenew()) ? STATUS_RENEWING : STATUS_EXPIRING;
        }
        return STATUS_ACTIVE;
    }

    private BigDecimal calculateMonthlyAmount(BigDecimal price, Period period) {
        if (price == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        // 周付按每月 30 天折算，月付和年付按实际周期月数折算。
        if (period.getDays() > 0) {
            return price.multiply(DAYS_PER_MONTH).divide(BigDecimal.valueOf(period.getDays()), 2, RoundingMode.HALF_UP);
        }
        return price.divide(BigDecimal.valueOf(period.toTotalMonths()), 2, RoundingMode.HALF_UP);
    }

    @Transactional
    public MembershipRecordEntity create(long userId, MembershipReq req) {
        normalizePeriod(req, null);
        normalizeCost(req);
        MembershipProviderEntity provider = providers.lockForRecord(req.getProviderId(), null);
        MembershipRecordEntity entity = BeanUtil.copyProperties(req, MembershipRecordEntity.class);
        applyPlatform(entity, provider);
        entity.setId(null);
        if (entity.getIsPinned() == null) {
            entity.setIsPinned(0);
        }
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);
        mapper.insert(entity);
        return entity;
    }

    @Transactional
    public MembershipRecordEntity update(long userId, MembershipReq req) {
        MembershipRecordEntity previous = mapper.lockOwned(req.getId(), userId);
        if (previous == null) {
            throw new IllegalArgumentException("会员记录不存在");
        }
        normalizePeriod(req, previous);
        if (req.hasField("price") || req.getBillingCycle() != null || req.getMonthlyAmount() != null) {
            boolean priceChanged = req.hasField("price")
                    && (req.getPrice() == null
                            ? previous.getPrice() != null
                            : previous.getPrice() == null || req.getPrice().compareTo(previous.getPrice()) != 0);
            boolean cycleChanged =
                    req.getBillingCycle() != null && !req.getBillingCycle().equals(previous.getBillingCycle());
            if (req.getMonthlyAmount() == null && !priceChanged && !cycleChanged) {
                req.setMonthlyAmount(previous.getMonthlyAmount());
            }
            if (!req.hasField("price")) {
                req.setPrice(previous.getPrice());
            }
            if (req.getBillingCycle() == null) {
                req.setBillingCycle(previous.getBillingCycle());
            }
            normalizeCost(req);
        }
        Long providerId = req.hasProviderId() ? req.getProviderId() : previous.getProviderId();
        MembershipProviderEntity provider = providers.lockForRecord(providerId, previous.getProviderId());
        MembershipRecordEntity entity = BeanUtil.copyProperties(req, MembershipRecordEntity.class);
        entity.setProviderId(providerId);
        if (entity.getCategory() == null || entity.getCategory().isBlank()) {
            entity.setCategory(previous.getCategory());
        }
        if (req.hasProviderId() || req.hasField("provider")) {
            applyPlatform(entity, provider);
        }
        entity.fillUpdateCommonField(userId);
        // 非空值由实体写入，显式清空单独 set，避免重复赋值。
        mapper.update(
                entity,
                new LambdaUpdateWrapper<MembershipRecordEntity>()
                        .eq(MembershipRecordEntity::getId, previous.getId())
                        .eq(MembershipRecordEntity::getUserId, userId)
                        .set(req.hasProviderId() && providerId == null, MembershipRecordEntity::getProviderId, null)
                        .set(
                                req.hasField("provider") && entity.getProvider() == null,
                                MembershipRecordEntity::getProvider,
                                null)
                        .set(req.hasField("icon") && req.getIcon() == null, MembershipRecordEntity::getIcon, null)
                        .set(req.hasField("color") && req.getColor() == null, MembershipRecordEntity::getColor, null)
                        .set(
                                req.hasField("startDate") && req.getStartDate() == null,
                                MembershipRecordEntity::getStartDate,
                                null)
                        .set(
                                req.hasField("expiryDate") && req.getExpiryDate() == null,
                                MembershipRecordEntity::getExpiryDate,
                                null)
                        .set(req.hasField("price") && req.getPrice() == null, MembershipRecordEntity::getPrice, null)
                        .set(
                                req.hasField("remark") && req.getRemark() == null,
                                MembershipRecordEntity::getRemark,
                                null));
        return mapper.selectById(previous.getId());
    }

    private void applyPlatform(MembershipRecordEntity entity, MembershipProviderEntity provider) {
        if (provider != null) {
            entity.setProvider(provider.getName());
            if (entity.getCategory() == null || entity.getCategory().isBlank()) {
                entity.setCategory(provider.getCategory());
            }
        }
    }

    private MembershipVO toVO(MembershipRecordEntity entity, LocalDate today) {
        MembershipProviderVO provider = entity == null || entity.getProviderId() == null
                ? null
                : providers.findAll(List.of(entity.getProviderId())).get(entity.getProviderId());
        return toVO(entity, today, provider);
    }

    private MembershipVO toVO(MembershipRecordEntity entity, LocalDate today, MembershipProviderVO provider) {
        if (entity == null) {
            return null;
        }
        MembershipVO vo = BeanUtil.copyProperties(entity, MembershipVO.class);
        if (provider != null) {
            vo.setProviderName(provider.getName());
            vo.setProviderIconKey(provider.getIconKey());
            vo.setProviderIconColor(provider.getIconColor());
        }
        vo.setStatus(status(entity, today));
        if (entity.getExpiryDate() != null) {
            vo.setRemainingDays(ChronoUnit.DAYS.between(today, entity.getExpiryDate()));
        }
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<String> move(long userId, ItemMoveReq request) {
        return ItemOrder.move(
                mapper.lockOrder(userId, LocalDate.now()), request, changes -> mapper.updateOrder(userId, changes));
    }
}
