package top.aiolife.record.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.core.query.PaginationRequest;
import top.aiolife.record.client.PlatformHttpClient;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.vo.GithubCommitVO;
import top.aiolife.record.service.IGithubService;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/**
 * GitHub 数据服务实现
 *
 * @author Lys
 * @date 2026-01-02 23:24
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GithubServiceImpl implements IGithubService {

    private final PlatformHttpClient http;
    private final IUserThirdPartyAccountService userThirdPartyAccountService;

    @Override
    public List<GithubCommitVO> searchRecentCommitsForUser(long userId, int page, int perPage) {
        PaginationRequest.validate(page, perPage, 100);
        UserThirdPartyAccountEntity bind = userThirdPartyAccountService.getBindByUserIdAndPlatform(userId, "github");
        if (bind == null || bind.getPlatformUsername() == null) {
            return List.of();
        }
        return searchRecentCommits(bind.getPlatformUsername(), bind.getAccessToken(), page, perPage);
    }

    @Override
    public List<GithubCommitVO> searchRecentCommits(String username, String token, int page, int perPage) {
        if (username == null || username.isEmpty()) {
            return Collections.emptyList();
        }
        if (page <= 0) {
            page = 1;
        }
        if (perPage <= 0) {
            perPage = 20;
        }
        if (perPage > 100) {
            perPage = 100;
        }

        String url = "https://api.github.com/search/commits"
                + "?q=author:" + URLEncoder.encode(username, StandardCharsets.UTF_8)
                + "&sort=committer-date"
                + "&order=desc"
                + "&page=" + page
                + "&per_page=" + perPage;

        var request = HttpRequest.newBuilder(URI.create(url))
                .GET()
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "aio-life-server");
        if (token != null && !token.isEmpty()) {
            request.header("Authorization", "Bearer " + token);
        }

        var response = http.send(request);
        if (response.statusCode() / 100 != 2) {
            log.warn("GitHub search commits failed: status={}", response.statusCode());
            throw new IllegalStateException("GitHub 最近提交查询失败，请稍后重试");
        }
        JSONObject body = JSON.parseObject(response.body());
        if (body == null || !(body.get("items") instanceof JSONArray)) {
            throw new IllegalStateException("GitHub 最近提交响应异常，请稍后重试");
        }
        JSONArray items = body.getJSONArray("items");
        if (items.isEmpty()) {
            return Collections.emptyList();
        }

        List<GithubCommitVO> result = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            JSONObject item = items.getJSONObject(i);
            JSONObject repo = item.getJSONObject("repository");
            JSONObject commit = item.getJSONObject("commit");
            JSONObject author = item.getJSONObject("author");
            JSONObject commitAuthor = commit == null ? null : commit.getJSONObject("author");

            GithubCommitVO vo = new GithubCommitVO();
            vo.setId(item.getString("sha"));
            vo.setRepo(repo == null ? null : repo.getString("name"));
            vo.setRepoUrl(repo == null ? null : repo.getString("html_url"));
            vo.setCommitUrl(item.getString("html_url"));
            vo.setMessage(commit == null ? null : commit.getString("message"));
            vo.setDate(commitAuthor == null ? null : commitAuthor.getString("date"));
            vo.setAvatar(author == null ? null : author.getString("avatar_url"));
            vo.setActor(author == null ? username : author.getString("login"));
            result.add(vo);
        }
        return result;
    }
}
