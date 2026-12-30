package top.aiolife.record.service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Category;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Metric;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO.Time;

/** 时间去向按本期分钟数排序，增减按两期分钟差比较，避免用整周总时长评价变化。 */
final class WeeklyTimeAnalysis {
    record Usage(String name, int minutes, int previousMinutes) {
        int delta() {
            return minutes - previousMinutes;
        }
    }

    private WeeklyTimeAnalysis() {}

    /** 投递和查看共用同一口径，仅用快照内两期分类分钟数，不回查历史业务数据。 */
    static Time fromSnapshot(Time time) {
        if (time == null) {
            return null;
        }
        return analyze(time.categories().stream()
                .map(c -> new Usage(c.name(), c.minutes(), c.previousMinutes()))
                .toList());
    }

    static Time analyze(List<Usage> usage) {
        int current = usage.stream().mapToInt(Usage::minutes).sum();
        int previous = usage.stream().mapToInt(Usage::previousMinutes).sum();
        var ordered = usage.stream()
                .sorted(Comparator.comparingInt(Usage::minutes).reversed().thenComparing(Usage::name))
                .toList();
        var categories = ordered.stream()
                .map(c -> new Category(
                        c.name(),
                        c.minutes(),
                        c.previousMinutes(),
                        duration(c.minutes()),
                        duration(c.previousMinutes()),
                        share(c.minutes(), current),
                        current == 0 || previous == 0 ? "—" : change(c.delta())))
                .toList();
        Metric metric;
        if (current == 0) {
            String insight = previous == 0 ? "本期暂无时迹记录。" : "本期暂无时迹记录，暂不比较。";
            metric = new Metric("时迹", "暂无记录", "", "", insight);
        } else {
            var top = categories.getFirst();
            String insight = top.name() + "用时最多，共" + top.value() + "，占记录时间的" + top.share() + "。";
            int delta = top.minutes() - top.previousMinutes();
            String comparison = delta == 0 ? "与上一周持平" : "比上一周" + (delta > 0 ? "多" : "少") + duration(Math.abs(delta));
            metric = new Metric(
                    "时迹 · " + top.name(),
                    top.value(),
                    previous == 0 ? "" : top.change(),
                    previous == 0 ? "" : comparison,
                    insight + changes(ordered, previous));
        }
        return new Time(metric, current, previous, duration(previous), categories);
    }

    private static String changes(List<Usage> usage, int previous) {
        if (previous == 0) {
            return "上一周暂无记录，暂不比较。";
        }
        var more = usage.stream().max(Comparator.comparingInt(Usage::delta)).orElseThrow();
        var less = usage.stream().min(Comparator.comparingInt(Usage::delta)).orElseThrow();
        if (more.delta() == 0 && less.delta() == 0) {
            return "各分类用时与上一周持平。";
        }
        String gain = more.delta() > 0 ? more.name() + "增加最多（" + duration(more.delta()) + "）" : "";
        String loss = less.delta() < 0 ? less.name() + "减少最多（" + duration(-less.delta()) + "）" : "";
        return "与上一周相比，" + gain + (gain.isEmpty() || loss.isEmpty() ? "" : "，") + loss + "。";
    }

    private static String change(int delta) {
        return delta == 0 ? "持平" : (delta > 0 ? "↑ " : "↓ ") + duration(Math.abs(delta));
    }

    static String duration(int minutes) {
        if (minutes < 60) {
            return minutes + "分钟";
        }
        return minutes / 60 + "小时" + (minutes % 60 == 0 ? "" : minutes % 60 + "分");
    }

    private static String share(int minutes, int total) {
        if (total == 0) {
            return "—";
        }
        if (minutes > 0 && minutes * 1000 < total) {
            return "<0.1%";
        }
        return String.format(Locale.ROOT, "%.1f", minutes * 100.0 / total).replaceFirst("\\.0$", "") + "%";
    }
}
