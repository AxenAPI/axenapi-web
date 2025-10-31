package pro.axenix_innovation.axenapi.web.service.tracker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;
import pro.axenix_innovation.axenapi.web.entity.*;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.repository.DocumentationPageTaskRepository;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;
import pro.axenix_innovation.axenapi.web.repository.TaskRepository;
import pro.axenix_innovation.axenapi.web.service.IndexJsonService;
import pro.axenix_innovation.axenapi.web.service.LocalDocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskLinkBuilder;
import pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.TaskTitleBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;
@Slf4j
@Service
@RequiredArgsConstructor
@Profile("local")
public class TaskDocumentationService {

    private final TaskRepository taskRepository;
    private final DocumentationPageTaskRepository pageTaskRepository;
    private final TaskBuilderRegistry builderRegistry;
    private final LocalDocumentationProvider localDocumentationProvider;
    private final ObjectMapper objectMapper;
    private final TrackerSettingsService trackerSettingsService;
    private final GitRepository gitRepository;
    private final IndexJsonService indexJsonService;
    private final GitRepositoryService gitRepositoryService;

    public List<TaskView> getTasksByPagePath(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IllegalArgumentException("Относительный путь не может быть пустым");
        }

        DocumentationPageInfo pageInfo;
        try {
            pageInfo = localDocumentationProvider.getPageInfoByContentPath(relativePath);
        } catch (PageNotFoundException e) {
            throw new NotFoundException(AppCodeMessageKey.ERROR_DOCUMENTATION_PAGE_NOT_FOUND, String.valueOf(e));
        }

        UUID pageId = pageInfo.getId();
        if (pageId == null) {
            throw new IllegalStateException("Страница не содержит UUID в _index.json");
        }

        List<UUID> taskIds = pageTaskRepository.findTaskIdsByPageId(pageId);
        if (taskIds.isEmpty()) {
            return List.of();
        }

        List<TaskEntity> tasks = taskRepository.findAllById(taskIds);
        if (tasks.isEmpty()) {
            return List.of();
        }

        for (TaskEntity task : tasks) {
            if (task.getId() == null) throw new IllegalStateException("Task has NULL id");
            if (task.getRepositoryUuid() == null) throw new IllegalStateException("Task " + task.getId() + " has NULL repositoryUuid");
            if (task.getTrackerType() == null) throw new IllegalStateException("Task " + task.getId() + " has NULL trackerType");
            if (task.getExternalTaskId() == null) throw new IllegalStateException("Task " + task.getId() + " has NULL externalTaskId");
            if (task.getExternalProjectId() == null) throw new IllegalStateException("Task " + task.getId() + " has NULL externalProjectId");
            if (task.getTitle() == null) throw new IllegalStateException("Task " + task.getId() + " has NULL title");
        }

        String repositoryId = tasks.get(0).getRepositoryUuid();
        if (repositoryId == null) {
            throw new IllegalArgumentException("У задачи не указан repositoryUuid");
        }

        TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId);
        if (settings == null) {
            throw new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND);
        }

        String baseUrl = settings.getBaseUrl();
        String projectId = settings.getProjectId();
        TrackerType settingsTrackerType = settings.getTrackerType();

        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("trackerSettings.baseUrl is null or empty");
        }
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("trackerSettings.projectId is null or empty");
        }
        if (settingsTrackerType == null) {
            throw new IllegalArgumentException("trackerSettings.trackerType is null");
        }

        return tasks.stream().map(task -> {
            if (task.getTrackerType() == null) {
                throw new IllegalStateException("Task " + task.getId() + " has null trackerType (in stream)");
            }

            TaskLinkBuilder linkBuilder = builderRegistry.getLinkBuilder(task.getTrackerType());
            TaskTitleBuilder titleBuilder = builderRegistry.getTitleBuilder(task.getTrackerType());

            if (linkBuilder == null) {
                throw new IllegalStateException("No TaskLinkBuilder for tracker type: " + task.getTrackerType());
            }
            if (titleBuilder == null) {
                throw new IllegalStateException("No TaskTitleBuilder for tracker type: " + task.getTrackerType());
            }

            String externalTaskId = Objects.requireNonNull(task.getExternalTaskId(), "externalTaskId is null");
            String externalProjectId = Objects.requireNonNull(task.getExternalProjectId(), "externalProjectId is null");

            String link = linkBuilder.buildLink(baseUrl, externalProjectId, externalTaskId);
            String displayTitle = titleBuilder.buildTitle(externalTaskId, task.getTitle());

            // For now, we'll initialize an empty list of tags since the TaskEntity doesn't store tags
            // Tags would need to be fetched from the tracker itself
            return new TaskView(task.getId(), task.getTitle(), displayTitle, link, List.of());
        }).toList();
    }

    /**
     * Возвращает относительные пути страниц, привязанных к задаче с заданным внешним ID (например, "3" из Kanboard).
     * Используется активный документационный репозиторий для генерации внутреннего UUID задачи.
     */
    public List<String> getPagePathsByExternalTaskId(String externalTaskId) {
        if (externalTaskId == null || externalTaskId.isBlank()) {
            throw new IllegalArgumentException("Внешний ID задачи не может быть пустым");
        }

        GitRepo activeRepo = gitRepositoryService.getDocumentationGitRepository();
        if (activeRepo == null || activeRepo.getId() == null) {
            throw new IllegalStateException("Активный документационный репозиторий не настроен");
        }

        UUID internalTaskId = generateTaskUuid(externalTaskId, activeRepo.getId());

        List<UUID> pageIds = pageTaskRepository.findPageIdsByTaskId(internalTaskId);
        if (pageIds.isEmpty()) {
            return List.of();
        }

        return pageIds.stream()
                .map(pageId -> {
                    try {
                        Path pageDir = localDocumentationProvider.findPageDirById(pageId);

                        ObjectNode index = indexJsonService.read(pageDir);
                        String title = index.has("title") ? index.get("title").asText() : pageDir.getFileName().toString();

                        String contentPath = localDocumentationProvider.resolveContentPath(pageDir, title);

                        if (contentPath == null || contentPath.isBlank()) {
                            log.warn("Не удалось определить контент-файл для страницы {}", pageId);
                            return null;
                        }

                        return contentPath;
                    } catch (Exception e) {
                        log.warn("Ошибка при получении пути для страницы {}: {}", pageId, e.getMessage());
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Отвязывает задачу от страницы по относительному пути и внешнему ID задачи (например, "3" из Kanboard).
     * Используется активный документационный репозиторий.
     */
    @Transactional
    public void unlinkTaskFromPageByPath(String relativePath, String externalTaskId) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Относительный путь не может быть пустым"));
        }
        if (externalTaskId == null || externalTaskId.isBlank()) {
            throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Внешний ID задачи не может быть пустым"));
        }

        GitRepo activeRepo = gitRepositoryService.getDocumentationGitRepository();
        if (activeRepo == null || activeRepo.getId() == null) {
            throw new IllegalStateException("Активный документационный репозиторий не настроен");
        }
        String repositoryUuid = activeRepo.getId();

        DocumentationPageInfo pageInfo;
        try {
            pageInfo = localDocumentationProvider.getPageInfoByContentPath(relativePath);
        } catch (PageNotFoundException e) {
            throw new NotFoundException(AppCodeMessageKey.ERROR_DOCUMENTATION_PAGE_NOT_FOUND, String.valueOf(e));
        }

        UUID pageId = pageInfo.getId();
        if (pageId == null) {
            throw new IllegalStateException("Страница не содержит UUID в _index.json: " + relativePath);
        }

        UUID internalTaskId = generateTaskUuid(externalTaskId, repositoryUuid);

        boolean exists = pageTaskRepository.existsByPageIdAndTaskId(pageId, internalTaskId);
        if (!exists) {
            throw new NotFoundException(AppCodeMessageKey.ERROR_TASK_NOT_LINKED_TO_PAGE);
        }

        pageTaskRepository.deleteByPageIdAndTaskId(pageId, internalTaskId);

        Path rootIndexPath = Paths.get(activeRepo.getLocalPath()).resolve("_index.json").normalize();
        removeTaskFromPageIndex(rootIndexPath, pageId, internalTaskId);
    }

    /**
     * Привязывает задачу к странице по относительному пути к .md файлу.
     */
    public void linkTaskToPageByPath(String relativePath, GitPagesTasksPostRequest request) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new BadRequestException(RESP_TASK_LINK_PAGE_FILE_PATH_EMPTY);
        }

        DocumentationPageInfo pageInfo;
        try {
            pageInfo = localDocumentationProvider.getPageInfoByContentPath(relativePath);
        } catch (PageNotFoundException e) {
            throw new BadRequestException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", relativePath));
        }

        UUID pageId = pageInfo.getId();
        if (pageId == null) {
            throw new IllegalStateException("Страница не содержит UUID в _index.json: " + relativePath);
        }

        var active = gitRepositoryService.getDocumentationGitRepository();

        log.info("Начало привязки задачи к странице: pageId={}, externalTaskId={}, repositoryUuid={}",
                pageId, request.getExternalTaskId(), active.getId());

        String repoIdStr = active.getId().toString();
        GitRepo taskRepo = gitRepository.findById(repoIdStr)
                .orElseThrow(() -> new BadRequestException(
                        RESP_INVALID_PATH,
                        Map.of("0", "Репозиторий не найден: " + repoIdStr)
                ));

        if (taskRepo.getLocalPath() == null || taskRepo.getLocalPath().isBlank()) {
            throw new BadRequestException(RESP_TASK_LINK_REPOSITORY_LOCAL_PATH_MISSING);
        }

        Path repoLocalPath = Paths.get(taskRepo.getLocalPath()).normalize();

        Path pageFullPath = repoLocalPath.resolve(relativePath).normalize();
        if (!pageFullPath.startsWith(repoLocalPath) || !Files.isRegularFile(pageFullPath)) {
            throw new BadRequestException(RESP_TASK_LINK_PAGE_NOT_IN_REPO);
        }

        Path rootIndexPath = repoLocalPath.resolve("_index.json");
        log.info("Путь к корневому _index.json: {}", rootIndexPath);

        if (!Files.exists(rootIndexPath)) {
            log.warn("_index.json не найден по пути: {}", rootIndexPath);
            throw new BadRequestException(RESP_TASK_LINK_INDEX_JSON_NOT_FOUND);
        }

        UUID internalTaskUuid = generateTaskUuid(request.getExternalTaskId(), repoIdStr);
        log.info("Сгенерирован internalTaskUuid для externalId='{}', repo='{}': {}",
                request.getExternalTaskId(), repoIdStr, internalTaskUuid);

        TaskEntity task = taskRepository.findById(internalTaskUuid)
                .orElseThrow(() -> {
                    log.warn("Попытка привязать несуществующую задачу к документации. externalTaskId={}, repositoryUuid={}",
                            request.getExternalTaskId(), repoIdStr);
                    return new NotFoundException(AppCodeMessageKey.ERROR_TASK_NOT_FOUND);
                });

        if (pageTaskRepository.existsByPageIdAndTaskId(pageId, task.getId())) {
            log.warn("Попытка повторной привязки задачи {} к странице {}", task.getId(), pageId);
            throw new BadRequestException(RESP_TASK_LINK_DUPLICATE);
        }

        DocumentationPageTask link = new DocumentationPageTask();
        link.setId(new DocumentationPageTaskId(pageId, task.getId()));
        pageTaskRepository.save(link);
        log.info("Связь сохранена в БД: pageId={}, taskId={}", pageId, task.getId());

        addTaskToPageIndex(rootIndexPath, pageId, task.getId());
        log.info("Метод linkTaskToPageByPath завершён успешно");
    }

    private void addTaskToPageIndex(Path rootIndexPath, UUID pageId, UUID taskId) {
        log.debug("Добавление задачи {} к странице {} в корневое поле tasks", taskId, pageId);
        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(Files.readString(rootIndexPath, StandardCharsets.UTF_8));

            ObjectNode tasksRoot = root.has("tasks") && root.get("tasks").isObject()
                    ? (ObjectNode) root.get("tasks")
                    : root.putObject("tasks");

            ArrayNode pageTasks = tasksRoot.has(pageId.toString()) && tasksRoot.get(pageId.toString()).isArray()
                    ? (ArrayNode) tasksRoot.get(pageId.toString())
                    : tasksRoot.putArray(pageId.toString());

            boolean exists = false;
            for (JsonNode t : pageTasks) {
                if (taskId.toString().equals(t.asText())) {
                    exists = true;
                    break;
                }
            }

            if (!exists) {
                pageTasks.add(taskId.toString());
            }

            Files.writeString(rootIndexPath, objectMapper.writeValueAsString(root), StandardCharsets.UTF_8);
            log.debug("Задача {} успешно привязана к странице {} в корневом _index.json", taskId, pageId);
        } catch (IOException e) {
            log.error("Ошибка при записи задачи в корневой _index.json: {}", e.getMessage(), e);
        }
    }

    private void removeTaskFromPageIndex(Path rootIndexPath, UUID pageId, UUID taskId) {
        log.debug("Удаление задачи {} у страницы {} из корневого поля tasks", taskId, pageId);
        try {
            ObjectNode root = (ObjectNode) objectMapper.readTree(Files.readString(rootIndexPath, StandardCharsets.UTF_8));

            if (!root.has("tasks") || !root.get("tasks").isObject()) {
                return;
            }

            ObjectNode tasksRoot = (ObjectNode) root.get("tasks");
            String pageIdStr = pageId.toString();

            if (!tasksRoot.has(pageIdStr) || !tasksRoot.get(pageIdStr).isArray()) {
                return;
            }

            ArrayNode pageTasks = (ArrayNode) tasksRoot.get(pageIdStr);

            boolean removed = false;
            for (int i = pageTasks.size() - 1; i >= 0; i--) {
                if (taskId.toString().equals(pageTasks.get(i).asText())) {
                    pageTasks.remove(i);
                    removed = true;
                }
            }

            if (!removed) {
                return;
            }

            if (pageTasks.isEmpty()) {
                tasksRoot.remove(pageIdStr);
            }

            if (tasksRoot.isEmpty()) {
                root.remove("tasks");
            }

            Files.writeString(rootIndexPath, objectMapper.writeValueAsString(root), StandardCharsets.UTF_8);
            log.debug("Задача {} успешно отвязана от страницы {} в _index.json", taskId, pageId);

        } catch (IOException e) {
            log.error("Ошибка при удалении задачи из корневого _index.json: {}", e.getMessage(), e);
        }
    }

    private UUID generateTaskUuid(String externalTaskId, String repositoryId) {
        return UUID.nameUUIDFromBytes((externalTaskId + "@" + repositoryId).getBytes(StandardCharsets.UTF_8));
    }
}