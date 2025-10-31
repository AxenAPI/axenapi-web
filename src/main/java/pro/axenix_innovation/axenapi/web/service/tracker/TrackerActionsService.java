package pro.axenix_innovation.axenapi.web.service.tracker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.model.TaskCreateRequest;
import pro.axenix_innovation.axenapi.web.model.TaskUpdateRequest;

@Service
@RequiredArgsConstructor
@Slf4j
public class TrackerActionsService {

    private final TrackerSettingsService trackerSettingsService;
    private final TaskTrackerToolServiceRegistry taskTrackerRegistry;

    public TaskInfo createTask(String repositoryId, TaskCreateRequest taskCreateRequest) {
        log.info("Creating task for repository: {}", repositoryId);
        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId);
        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        String externalTaskId = client.createTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskCreateRequest
        );

        return TaskInfo.builder()
                .externalId(externalTaskId)
                .title(taskCreateRequest.getName())
                .description(taskCreateRequest.getDescription())
                .build();
    }

    public TaskInfo getTask(String repositoryId, String taskId) {
        log.info("Fetching task {} for repository: {}", taskId, repositoryId);
        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId);
        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        return client.getTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskId
        );
    }

    public TaskInfo updateTask(String repositoryId, String taskId, TaskUpdateRequest taskUpdateRequest) {
        log.info("Updating task {} for repository: {}", taskId, repositoryId);
        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId);
        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        client.updateTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskId,
                taskUpdateRequest
        );

        // Возвращаем обновлённую задачу (можно запросить повторно или собрать из запроса)
        return TaskInfo.builder()
                .externalId(taskId)
                .title(taskUpdateRequest.getName())
                .description(taskUpdateRequest.getDescription())
                .build();
    }

    public void deleteTask(String repositoryId, String taskId) {
        log.info("Deleting task {} for repository: {}", taskId, repositoryId);
        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId);
        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        client.deleteTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskId
        );
    }
}
