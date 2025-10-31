package pro.axenix_innovation.axenapi.web.entity;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class TaskInfo {
    private String externalId;
    private String title;
    private String description;
    private String status;
    private String assigneeId;
    private String url;
    private List<String> tags;
}