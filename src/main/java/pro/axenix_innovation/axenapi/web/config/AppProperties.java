package pro.axenix_innovation.axenapi.web.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String mode,
        Admin admin,
        CloudDocs cloudDocs
) {
    public boolean isCloudMode() {
        return "cloud".equalsIgnoreCase(mode);
    }

    public record Admin(String baseUrl) {}

    public record CloudDocs(
            String repositoryUrl,
            String token,
            String defaultRef
    ) {}
}