package pro.axenix_innovation.axenapi.web.entity;

import lombok.Data;

@Data
public class GitLabTreeEntry {
    private String id;
    private String name;
    private String type;
    private String path;
    private String mode;
}