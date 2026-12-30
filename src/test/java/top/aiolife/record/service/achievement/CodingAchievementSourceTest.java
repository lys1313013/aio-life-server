package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.record.client.GithubAchievementClient;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.pojo.entity.AchievementDayEntity;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.CodingPlatformService;
import top.aiolife.record.service.IUserThirdPartyAccountService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CodingAchievementSourceTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 1, 6);
    private static final JsonMapper JSON =
            JsonMapper.builderWithJackson2Defaults().build();
    private final IUserThirdPartyAccountService bindings = mock(IUserThirdPartyAccountService.class);
    private final AchievementDayMapper days = mock(AchievementDayMapper.class);
    private final CodingPlatformService leet = mock(CodingPlatformService.class);
    private final GithubAchievementClient git = mock(GithubAchievementClient.class);
    private final GithubAchievementSource github = new GithubAchievementSource(bindings, git, days);
    private final LeetcodeAchievementSource leetcode = new LeetcodeAchievementSource(bindings, leet, days);

    private UserThirdPartyAccountEntity bind(String platform) {
        var account = UserThirdPartyAccountEntity.builder()
                .platform(platform)
                .platformUsername("author")
                .build();
        when(bindings.getBindByUserIdAndPlatform(7L, platform)).thenReturn(account);
        return account;
    }

    @Test
    void 未绑定不触发网络请求和历史读取() {
        assertEquals(Map.of(), github.evaluate(7L, TODAY));
        assertEquals(Map.of(), leetcode.evaluate(7L, TODAY));
        verifyNoInteractions(git, leet, days);
    }

    @Test
    void 力扣按难度合计通过数且不叠加汇总行_历史同步按北京时间去重() throws Exception {
        var account = bind("leetcode");
        String key = AchievementAccount.key(account);
        when(leet.leetcodeForBinding(account, "profile")).thenReturn(JSON.readTree("""
                {"userProfileUserQuestionProgress":{"numAcceptedQuestions":[
                  {"difficulty":"EASY","count":80},{"difficulty":"MEDIUM","count":10},
                  {"difficulty":"HARD","count":10},{"difficulty":"ALL","count":100}]}}
                """));
        long midnight = TODAY.atStartOfDay(ZoneId.of("Asia/Shanghai")).toEpochSecond();
        when(leet.leetcodeForBinding(account, "recent"))
                .thenReturn(JSON.readTree("""
                {"recentACSubmissions":[{"submissionId":"1","submitTime":%d},{"submissionId":"2","submitTime":"%d"},
                 {"submissionId":"3","submitTime":%d},{"submissionId":"4","submitTime":"wrong"},
                 {"submissionId":"5","submitTime":%d}]}
                """.formatted(midnight, midnight + 1, midnight - 1, midnight + 86400)));
        when(days.listDays(7L, "leetcode", key))
                .thenReturn(
                        IntStream.rangeClosed(1, 6).mapToObj(TODAY::minusDays).toList());
        var result = leetcode.evaluate(7L, TODAY);
        assertEquals(14, result.size());
        assertEquals(new AchievementProgress(100, null), result.get("94"));
        assertEquals(new AchievementProgress(10, null), result.get("103"));
        assertEquals(new AchievementProgress(7, TODAY, TODAY.minusDays(6)), result.get("98"));
        assertNull(result.get("99").reachedOn());
        verify(days).recordDays(7L, "leetcode", key, List.of(TODAY.minusDays(1), TODAY));
    }

    @Test
    void 力扣普通提交不证明解题_未覆盖的历史不补零() throws Exception {
        var account = bind("leetcode");
        when(leet.leetcodeForBinding(account, "profile")).thenReturn(JSON.readTree("""
                {"userProfileUserQuestionProgress":{"numAcceptedQuestions":[{"difficulty":"HARD","count":3}]}}
                """));
        when(leet.leetcodeForBinding(account, "recent")).thenReturn(JSON.readTree("""
                {"submissionCalendar":{"123":999},"streak":31,"recentACSubmissions":[]}
                """));
        var result = leetcode.evaluate(7L, TODAY);
        assertEquals(3, result.size());
        assertFalse(result.containsKey("91"));
        assertFalse(result.containsKey("98"));
        assertEquals(3, result.get("102").current());
    }

    @Test
    void 同日提交跨仓去重_按作者排除他人_提交与自然年贡献独立_开源必须有本人提交和许可证() throws Exception {
        var account = bind("github");
        String key = AchievementAccount.key(account);
        var sample = IntStream.rangeClosed(1, 6)
                .mapToObj(i -> {
                    var row = new AchievementDayEntity();
                    row.setActivityDate(TODAY.minusDays(i));
                    row.setActivityCount(i == 1 ? 3 : 1);
                    return row;
                })
                .toList();
        when(days.listCounts(7L, "github_commit", key)).thenReturn(sample);
        when(git.commits(account, TODAY.minusDays(1), 1)).thenReturn(JSON.readTree("""
                {"total_count":5,"items":[
                  {"author":{"login":"AUTHOR"},"sha":"aa","commit":{"committer":{"date":"2026-01-05T16:00:00Z"}}},
                  {"author":{"login":"author"},"sha":"aa","commit":{"committer":{"date":"2026-01-05T16:00:00Z"}}},
                  {"author":{"login":"other"},"sha":"bb","commit":{"committer":{"date":"2026-01-05T16:00:00Z"}}},
                  {"author":{"login":"author"},"sha":"cc","commit":{"committer":{"date":"2026-01-05T15:59:59Z"}}},
                  {"author":{"login":"author"},"sha":"dd","commit":{"committer":{"date":"2026-01-06T08:00:00Z"}}}
                ]}
                """));
        when(git.profile(account)).thenReturn(JSON.readTree("""
                {"id":"abc","contributionsCollection":{"contributionYears":[2026,2025]}}
                """));
        when(git.calendars(account, List.of(2025, 2026))).thenReturn(JSON.readTree("""
                {"y2025":{"contributionCalendar":{"weeks":[{"contributionDays":[
                  {"date":"2025-12-31","contributionCount":120},{"date":"2026-01-01","contributionCount":800}]}]}},
                 "y2026":{"contributionCalendar":{"weeks":[{"contributionDays":[
                  {"date":"2026-01-01","contributionCount":200},{"date":"2026-01-02","contributionCount":70},
                  {"date":"2026-01-07","contributionCount":1000}]}]}}}
                """));
        var repo = JSON.readTree("""
                {"id":"r1","owner":{"id":"abc"},"isPrivate":false,"isFork":false,"licenseInfo":{"spdxId":"MIT"},
                 "defaultBranchRef":{"target":{"history":{"nodes":[{"oid":"ccc"}]}}}}
                """);
        var page = JSON.createObjectNode();
        var projects = page.putObject("repositories");
        projects.putObject("pageInfo").put("hasNextPage", true).put("endCursor", "p2");
        var nodes = projects.putArray("nodes");
        nodes.add(repo);
        nodes.add(JSON.readTree(repo.toString().replace("r1", "r2").replace("MIT", "NOASSERTION")));
        nodes.add(JSON.readTree(repo.toString().replace("r1", "r3").replace("isFork\":false", "isFork\":true")));
        nodes.add(JSON.readTree(repo.toString().replace("r1", "r4").replace("ccc", "")));
        nodes.add(JSON.readTree(repo.toString().replace("r1", "r5").replace("abc", "other")));
        nodes.add(JSON.readTree(repo.toString().replace("r1", "r6").replace("isPrivate\":false", "isPrivate\":true")));
        when(git.projects(account, "abc", null)).thenReturn(page);
        when(git.projects(account, "abc", "p2")).thenReturn(JSON.readTree("""
                {"repositories":{"pageInfo":{"hasNextPage":false},"nodes":[%s]}}
                """.formatted(repo)));
        var result = github.evaluate(7L, TODAY);
        assertEquals(16, result.size());
        assertEquals(new AchievementProgress(10, TODAY, TODAY.minusDays(6)), result.get("76"));
        assertEquals(new AchievementProgress(7, TODAY, TODAY.minusDays(6)), result.get("84"));
        assertEquals(270, result.get("80").current());
        assertEquals(TODAY.minusDays(6), result.get("80").reachedOn());
        assertNull(result.get("81").reachedOn());
        assertEquals(new AchievementProgress(1, null), result.get("88"));
        verify(days).recordCounts(7L, "github_commit", key, Map.of(TODAY.minusDays(1), 1, TODAY, 2));
    }

    @Test
    void 提交历史多页去重_无日历时不显示贡献数() throws Exception {
        var account = bind("github");
        var page = JSON.createObjectNode().put("total_count", 102);
        var items = page.putArray("items");
        for (int i = 0; i < 100; i++) {
            items.addObject().put("sha", "s" + i).putObject("author").put("login", "author");
            items.get(i).withObject("/commit/committer").put("date", "2026-01-02T07:00:00Z");
        }
        when(git.commits(account, null, 1)).thenReturn(page);
        when(git.commits(account, null, 2)).thenReturn(JSON.readTree("""
                {"total_count":102,"items":[%s,%s]}
                """.formatted(
                        items.get(99), items.get(99).toString().replace("s99", "s100"))));
        var result = github.evaluate(7L, TODAY);
        assertEquals(101, result.get("77").current());
        assertEquals(1, result.get("84").current());
        assertFalse(result.containsKey("80"));
    }

    @Test
    void 绑定账号无有效返回时告知调度保留旧快照() {
        bind("github");
        bind("leetcode");
        assertThrows(IllegalStateException.class, () -> github.evaluate(7L, TODAY));
        assertThrows(IllegalStateException.class, () -> leetcode.evaluate(7L, TODAY));
    }
}
