package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder;

import pro.axenix_innovation.axenapi.web.entity.TrackerType;

public interface TaskTitleBuilder {
    TrackerType getSupportedType();

    String buildTitle(String taskId, String title);
}