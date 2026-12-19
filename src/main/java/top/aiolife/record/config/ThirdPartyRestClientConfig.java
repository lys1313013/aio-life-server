package top.aiolife.record.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import top.aiolife.record.client.ThirdPartyJson;

@Configuration(proxyBeanMethods = false)
public class ThirdPartyRestClientConfig {

    @Bean
    RestClient thirdPartyRestClient() {
        return builder().build();
    }

    /** 力扣和 MBTI 沿用 JDK URLConnection 的网络行为，独立处理第三方 JSON。 */
    public static RestClient.Builder builder() {
        return RestClient.builder()
                .requestFactory(new SimpleClientHttpRequestFactory())
                .defaultHeader(HttpHeaders.ACCEPT, "application/json, application/*+json")
                .configureMessageConverters(converters -> converters.withJsonConverter(ThirdPartyJson.converter()));
    }
}
