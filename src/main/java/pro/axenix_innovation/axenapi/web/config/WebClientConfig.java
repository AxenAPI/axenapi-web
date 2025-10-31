package pro.axenix_innovation.axenapi.web.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import org.springframework.web.reactive.function.client.WebClient;
@Profile("cloud")
@Configuration
public class WebClientConfig {
 @Bean
    public WebClient adminServiceWebClient(WebClient.Builder webClientBuilder, AppProperties appProperties) {
        return webClientBuilder
                .baseUrl(appProperties.admin().baseUrl())
                .build();
    }
}