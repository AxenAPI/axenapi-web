package pro.axenix_innovation.axenapi.web.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class GitLabFileContent {
    @JsonProperty("file_name")
    private String fileName;

    @JsonProperty("file_path")
    private String filePath;

    @JsonProperty("size")
    private Long size;

    @JsonProperty("encoding")
    private String encoding;

    @JsonProperty("content")
    private String content;

    @JsonProperty("blob_id")
    private String blobId;

    @JsonProperty("commit_id")
    private String commitId;

    @JsonProperty("ref")
    private String ref;
}
