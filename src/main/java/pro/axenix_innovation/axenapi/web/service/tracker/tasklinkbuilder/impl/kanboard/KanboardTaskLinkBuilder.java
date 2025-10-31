package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.kanboard;

import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskLinkBuilder;

@Component
public class KanboardTaskLinkBuilder implements TaskLinkBuilder {

    @Override
    public TrackerType getSupportedType() {
        return TrackerType.KANBOARD;
    }

    @Override
    public String buildLink(String baseUrl, String projectId, String taskId) {
        return String.format("%s/?controller=TaskViewController&action=show&task_id=%s&project_id=%s",
                baseUrl, taskId, projectId);
    }
}