package pro.axenix_innovation.axenapi.web.entity;

import jakarta.persistence.Embeddable;
import lombok.EqualsAndHashCode;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
@EqualsAndHashCode
public class DocumentationPageTaskId implements Serializable {

    private UUID pageId;
    private UUID taskId;

    public DocumentationPageTaskId() {}

    public DocumentationPageTaskId(UUID pageId, UUID taskId) {
        this.pageId = pageId;
        this.taskId = taskId;
    }

    public UUID getPageId() { return pageId; }
    public void setPageId(UUID pageId) { this.pageId = pageId; }
    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }
}