package pro.axenix_innovation.axenapi.web.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "documentation_page_tasks",
        uniqueConstraints = @UniqueConstraint(columnNames = {"page_id", "task_id"}))
public class DocumentationPageTask {

    @EmbeddedId
    private DocumentationPageTaskId id;

    public DocumentationPageTask() {}

    public DocumentationPageTask(UUID pageId, UUID taskId) {
        this.id = new DocumentationPageTaskId(pageId, taskId);
    }

    public DocumentationPageTaskId getId() {
        return id;
    }

    public void setId(DocumentationPageTaskId id) {
        this.id = id;
    }

    public UUID getPageId() {
        return id != null ? id.getPageId() : null;
    }

    public UUID getTaskId() {
        return id != null ? id.getTaskId() : null;
    }
}