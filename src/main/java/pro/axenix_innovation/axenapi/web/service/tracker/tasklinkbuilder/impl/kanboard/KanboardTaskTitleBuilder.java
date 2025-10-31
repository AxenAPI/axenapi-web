package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.kanboard;

import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskTitleBuilder;

@Component
public class KanboardTaskTitleBuilder implements TaskTitleBuilder {

    @Override
    public TrackerType getSupportedType() {
        return TrackerType.KANBOARD;
    }

    @Override
    public String buildTitle(String taskId, String title) {
        return "#%s %s".formatted(taskId, title);
    }
}