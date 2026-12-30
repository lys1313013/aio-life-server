package top.aiolife.record.client;

import java.util.HashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import top.aiolife.record.pojo.leetcode.QuestionDataResponse;
import top.aiolife.record.pojo.leetcode.RecentACSubmissionsResponse;
import top.aiolife.record.pojo.leetcode.TodayRecordResponse;
import top.aiolife.record.pojo.leetcode.UserCalendarResponse;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/05/02 19:07
 */
@Service
@AllArgsConstructor
public class LeetcodeClient {

    private final RestClient client;

    public static final String url = "https://leetcode.cn/graphql/";

    /**
     * 获取每日一题信息
     */
    public TodayRecordResponse getTodayRecord() {

        // 构建请求体
        Map<String, Object> requestBody = new HashMap<>();

        requestBody.put("query", """
                  query questionOfToday {
                  todayRecord {
                    date
                    userStatus
                    question {
                      questionId
                      frontendQuestionId: questionFrontendId
                      difficulty
                      title
                      titleCn: translatedTitle
                      titleSlug
                      paidOnly: isPaidOnly
                      freqBar
                      isFavor
                      acRate
                      status
                      solutionNum
                      hasVideoSolution
                      topicTags {
                        name
                        nameTranslated: translatedName
                        id
                      }
                      extra {
                        topCompanyTags {
                          imgUrl
                          slug
                          numSubscribed
                        }
                      }
                    }
                    lastSubmission {
                      id
                    }
                  }
                }
                """);
        return post(url, requestBody, TodayRecordResponse.class);
    }

    /**
     * 获取用户日历数据
     */
    public UserCalendarResponse getUserCalendar(String userSlug) {
        // 构建请求体
        Map<String, Object> requestBody = new HashMap<>();

        requestBody.put("query", """
                query userProfileCalendar($userSlug: String!, $year: Int) {
                  userCalendar(userSlug: $userSlug, year: $year) {
                    streak
                    totalActiveDays
                    submissionCalendar
                    activeYears
                    recentStreak
                  }
                }
                """);
        Map<String, Object> variables = new HashMap<>();
        variables.put("userSlug", userSlug);

        requestBody.put("variables", variables);
        return post(url + "noj-go/", requestBody, UserCalendarResponse.class);
    }

    /**
     * 获取题目数据
     */
    public QuestionDataResponse getQuestionData(String titleSlug) {
        // 构建请求体
        Map<String, Object> requestBody = new HashMap<>();

        requestBody.put("query", """
                query questionData($titleSlug: String!) {
                         question(titleSlug: $titleSlug) {
                           questionId
                           questionFrontendId
                           categoryTitle
                           boundTopicId
                           title
                           titleSlug
                           content
                           translatedTitle
                           translatedContent
                           isPaidOnly
                           difficulty
                           likes
                           dislikes
                           isLiked
                           similarQuestions
                           contributors {
                             username
                             profileUrl
                             avatarUrl
                             __typename
                           }
                           langToValidPlayground
                           topicTags {
                             name
                             slug
                             translatedName
                             __typename
                           }
                           companyTagStats
                           codeSnippets {
                             lang
                             langSlug
                             code
                             __typename
                           }
                           stats
                           hints
                           solution {
                             id
                             canSeeDetail
                             __typename
                           }
                           status
                           sampleTestCase
                           metaData
                           judgerAvailable
                           judgeType
                           mysqlSchemas
                           enableRunCode
                           envInfo
                           book {
                             id
                             bookName
                             pressName
                             source
                             shortDescription
                             fullDescription
                             bookImgUrl
                             pressImgUrl
                             productUrl
                             __typename
                           }
                           isSubscribed
                           isDailyQuestion
                           dailyRecordStatus
                           editorType
                           ugcQuestionId
                           style
                           exampleTestcases
                           jsonExampleTestcases
                           __typename
                         }
                       }
                """);
        Map<String, Object> variables = new HashMap<>();
        variables.put("titleSlug", titleSlug);

        requestBody.put("variables", variables);
        return post(url, requestBody, QuestionDataResponse.class);
    }

    public RecentACSubmissionsResponse fetchRecentAcSubmissions(String userSlug) {
        // 构建请求体
        Map<String, Object> requestBody = new HashMap<>();
        Map<String, Object> variables = new HashMap<>();
        variables.put("userSlug", userSlug);
        requestBody.put("variables", variables);

        requestBody.put("query", """
                query recentAcSubmissions($userSlug: String!) {
                  recentACSubmissions(userSlug: $userSlug) {
                    submissionId
                    submitTime
                    question {
                      title
                      translatedTitle
                      titleSlug
                      questionFrontendId
                    }
                  }
                }
                """);
        return post(url + "noj-go/", requestBody, RecentACSubmissionsResponse.class);
    }

    private <T> T post(String endpoint, Map<String, Object> body, Class<T> responseType) {
        return client.post()
                .uri(endpoint)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(responseType);
    }
}
