package pro.axenix_innovation.axenapi.web.entity;


import com.fasterxml.jackson.annotation.JsonProperty;

public class McpGitRepoView {

    @JsonProperty("id")
    private String id;

    @JsonProperty("url")
    private String url;

    @JsonProperty("localPath")
    private String localPath;

    @JsonProperty("enabled")
    private Boolean enabled;

    @JsonProperty("status")
    private String status;

    @JsonProperty("authType")
    private String authType;

    @JsonProperty("type")
    private String type;

    public McpGitRepoView() {}

    public McpGitRepoView(String id, String url, String localPath, Boolean enabled, String status, String authType, String type) {
        this.id = id;
        this.url = url;
        this.localPath = localPath;
        this.enabled = enabled;
        this.status = status;
        this.authType = authType;
        this.type = type;
    }

    // Геттеры и сеттеры
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }

    public String getLocalPath() { return localPath; }
    public void setLocalPath(String localPath) { this.localPath = localPath; }

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getAuthType() { return authType; }
    public void setAuthType(String authType) { this.authType = authType; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
}