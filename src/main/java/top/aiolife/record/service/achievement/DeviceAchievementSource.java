package top.aiolife.record.service.achievement;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.mapper.DeviceAchievementMapper;
import top.aiolife.record.mapper.DeviceAchievementMapper.Device;

/** 160–168。录入件数按创建日期回算，使用时长、日均费用和退役按同一台设备的日期判定。 */
@Component
@RequiredArgsConstructor
public class DeviceAchievementSource implements AchievementSource {
    private static final int MIN_SERVICE_DAYS = 365;
    private final DeviceAchievementMapper mapper;

    @Override
    public String requiredMenu() {
        return "/my-hub/device";
    }

    @Override
    public Map<String, AchievementProgress> evaluate(long userId, LocalDate today) {
        var tally = new AchievementTally();
        var types = new HashSet<String>();
        int total = 0;
        int configured = 0;
        int photos = 0;
        tally.observe(null, 0, "160", "161", "165", "166", "167", "168");
        for (var device : mapper.devices(userId, today)) {
            tally.observe(device.day(), ++total, "160", "161");
            if (device.typeId() != null) {
                types.add(device.typeId());
            }
            configured += device.configured();
            photos += device.photographed();
            serviceLife(tally, device, today);
        }
        tally.observe(null, types.size(), "162");
        tally.observe(null, configured, "163");
        tally.observe(null, photos, "164");
        return tally.result();
    }

    private static void serviceLife(AchievementTally tally, Device device, LocalDate today) {
        LocalDate start = device.purchaseDate();
        if (start == null || start.isAfter(today)) {
            return;
        }
        boolean retired = device.endDate() != null && !device.endDate().isAfter(today);
        if (!retired && !"1".equals(device.status())) {
            return;
        }
        LocalDate end = retired ? device.endDate() : today;
        if (end.isBefore(start)) {
            return;
        }

        int days = Math.toIntExact(Math.max(1, ChronoUnit.DAYS.between(start, end)));
        tally.observe(start.plusDays(AchievementCatalog.get("165").target()), days, "165");
        if (days < MIN_SERVICE_DAYS) {
            return;
        }

        // 日均不超过 1 元的首日取购入价向上取整后的天数，避免把四舍五入后的 1.00 当成达标。
        if (device.price() != null && device.price().signum() > 0) {
            int requiredDays = Math.max(
                    MIN_SERVICE_DAYS,
                    device.price().setScale(0, RoundingMode.CEILING).intValueExact());
            if (days >= requiredDays) {
                tally.observe(start.plusDays(requiredDays), 1, "166");
            }
        }
        if (retired) {
            tally.observe(end, 1, "167");
        } else if (device.rating() == 5 && !start.plusYears(5).isAfter(today)) {
            // 无历史评分，不能将获得日期倒推到第五个周年日。
            tally.observe(null, 1, "168");
        }
    }
}
