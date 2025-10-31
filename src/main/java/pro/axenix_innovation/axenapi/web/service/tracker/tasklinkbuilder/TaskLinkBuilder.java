package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder;

import pro.axenix_innovation.axenapi.web.entity.TrackerType;

public interface TaskLinkBuilder {
    TrackerType getSupportedType();

    String buildLink(String baseUrl, String projectId, String taskId);
}