package pro.axenix_innovation.axenapi.web.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskDocumentationService;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerClient;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerToolServiceRegistry;
import pro.axenix_innovation.axenapi.web.service.tracker.TrackerSettingsService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;

import java.util.List;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@RestController
@RequiredArgsConstructor
@Profile("local")
public class TaskTrackerApiController implements TaskTrackerApi {

    private final TrackerSettingsService trackerSettingsService;
    private final TaskTrackerToolServiceRegistry taskTrackerRegistry;
    private final TaskDocumentationService taskDocumentationService;
    private final GitRepositoryService gitRepositoryService;

    @Override
    public ResponseEntity<TaskResponse> gitRepositoryIdTasksPost(
            UUID repositoryId,
            TaskCreateRequest taskCreateRequest) {

        log.info("Creating task in tracker for repository: {}", repositoryId);

        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId.toString());

        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        // Создаём задачу через клиента
        String externalTaskId = client.createTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskCreateRequest
        );

        // Формируем ответ
        TaskResponse response = TaskResponse.builder()
                .id(externalTaskId)
                .name(taskCreateRequest.getName())
                .description(taskCreateRequest.getDescription())
                .tags(taskCreateRequest.getTags())
                .build();

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Override
    public ResponseEntity<TaskResponse> gitRepositoryIdTasksTaskIdGet(
            UUID repositoryId,
            String taskId) {

        log.info("Fetching task {} for repository: {}", taskId, repositoryId);

        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId.toString());

        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        TaskInfo taskInfo = client.getTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskId
        );

        TaskResponse response = TaskResponse.builder()
                .id(taskInfo.getExternalId())
                .name(taskInfo.getTitle())
                .description(taskInfo.getDescription())
                .tags(taskInfo.getTags())
                .build();

        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<TaskResponse> gitRepositoryIdTasksTaskIdPut(
            UUID repositoryId,
            String taskId,
            TaskUpdateRequest taskUpdateRequest) {

        log.info("Updating task {} for repository: {}", taskId, repositoryId);

        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId.toString());

        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        client.updateTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskId,
                taskUpdateRequest // ← передаём DTO
        );

        // Возвращаем обновлённую задачу, получая актуальные данные из трекера
        TaskInfo updatedTaskInfo = client.getTask(
                settings.getBaseUrl(),
                settings.getAuthData(),
                settings.getProjectId(),
                taskId
        );

        TaskResponse response = TaskResponse.builder()
                .id(updatedTaskInfo.getExternalId())
                .name(updatedTaskInfo.getTitle())
                .description(updatedTaskInfo.getDescription())
                .tags(updatedTaskInfo.getTags())
                .build();

        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<Void> gitRepositoryIdTasksTaskIdDelete(
            UUID repositoryId,
            String taskId) {

        log.info("Deleting task {} for repository: {}", taskId, repositoryId);

        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId.toString());
        TaskTrackerClient client = taskTrackerRegistry.getClient(settings.getTrackerType());

        try {
            client.deleteTask(
                    settings.getBaseUrl(),
                    settings.getAuthData(),
                    settings.getProjectId(),
                    taskId
            );
            return ResponseEntity.noContent().build();

        } catch (UnsupportedOperationException e) {
            log.warn("Task deletion not supported for tracker {}: {}", settings.getTrackerType(), e.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }
    // --- Остальные методы без изменений (они не используют трекер напрямую) ---

    @Override
    public ResponseEntity gitTasksPagesGet(String relativePath) {
        log.info("Fetching tasks linked to documentation page: {}", relativePath);
        List<TaskView> tasks = taskDocumentationService.getTasksByPagePath(relativePath);
        return ResponseEntity.ok(tasks);
    }

    @Override
    public ResponseEntity gitPagesTasksGet(String externalTaskId) {
        log.info("Fetching pages for external task: {}", externalTaskId);
        List<String> pages = taskDocumentationService.getPagePathsByExternalTaskId(externalTaskId);
        return ResponseEntity.ok(pages);
    }

    @Override
    public ResponseEntity<Void> gitPagesTasksPost(GitPagesTasksPostRequest request) {
        log.info("Linking task {} to documentation page: {}", request.getExternalTaskId(), request.getRelativePath());
        taskDocumentationService.linkTaskToPageByPath(request.getRelativePath(), request);
        return ResponseEntity.ok().build();
    }

    @Override
    public ResponseEntity<Void> gitPagesTasksDelete(String taskId, String relativePath) {
        log.info("Unlinking task {} from documentation page: {}", taskId, relativePath);
        taskDocumentationService.unlinkTaskFromPageByPath(relativePath, taskId);
        return ResponseEntity.noContent().build();
    }
}