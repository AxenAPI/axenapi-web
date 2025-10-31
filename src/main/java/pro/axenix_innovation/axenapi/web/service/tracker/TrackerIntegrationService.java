package pro.axenix_innovation.axenapi.web.service.tracker;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.model.ProjectInfo;
import pro.axenix_innovation.axenapi.web.model.TaskCreateRequest;
import pro.axenix_innovation.axenapi.web.model.TaskUpdateRequest;

import java.util.List;
import java.util.Map;

/**
 * Service that encapsulates tracker integration concerns including:
 * - Client selection based on tracker type
 * - AUS (Authentication, URL, Settings) data preparation
 * - Request execution with error handling
 * - Common tracker operations
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrackerIntegrationService {

    private final TrackerSettingsService trackerSettingsService;
    private final TaskTrackerToolServiceRegistry taskTrackerRegistry;

    /**
     * Gets all projects from a tracker using connection parameters
     *
     * @param baseUrl Base URL of the tracker
     * @param authData Authentication data map
     * @param trackerType Type of tracker
     * @return List of projects
     */
    public List<ProjectInfo> getAllProjects(String baseUrl, Map<String, String> authData, TrackerType trackerType) {
        log.info("Getting all projects from tracker: {}", trackerType);

        try {
            TaskTrackerClient client = taskTrackerRegistry.getClient(trackerType);
            List<ProjectInfo> projects = client.getAllProjects(baseUrl, authData);
            log.debug("Retrieved {} projects from tracker: {}", projects.size(), trackerType);
            return projects;
        } catch (IllegalArgumentException e) {
            log.warn("Unsupported tracker type: {}", trackerType, e);
            throw new IllegalArgumentException("Unsupported tracker type: " + trackerType, e);
        } catch (Exception e) {
            log.error("Error getting projects from tracker: {}", trackerType, e);
            throw new RuntimeException("Error getting projects from tracker: " + trackerType, e);
        }
    }

    /**
     * Gets all projects from a tracker using stored settings
     *
     * @param repositoryId ID of the repository to get settings for
     * @return List of projects
     */
    public List<ProjectInfo> getAllProjectsFromSettings(String repositoryId) {
        log.info("Getting all projects from tracker using settings for repository: {}", repositoryId);

        TrackerSettingsDto settings = getTrackerSettings(repositoryId);
        return getAllProjects(settings.getBaseUrl(), settings.getAuthData(), settings.getTrackerType());
    }

    /**
     * Gets a specific task from a tracker
     *
     * @param baseUrl Base URL of the tracker
     * @param authData Authentication data map
     * @param externalProjectId Project ID in the external tracker
     * @param externalTaskId Task ID in the external tracker
     * @param trackerType Type of tracker
     * @return Task information
     */
    public TaskInfo getTask(String baseUrl, Map<String, String> authData, String externalProjectId, String externalTaskId, TrackerType trackerType) {
        log.info("Getting task {} from project {} in tracker: {}", externalTaskId, externalProjectId, trackerType);

        try {
            TaskTrackerClient client = taskTrackerRegistry.getClient(trackerType);
            TaskInfo task = client.getTask(baseUrl, authData, externalProjectId, externalTaskId);
            log.debug("Retrieved task: {} from tracker: {}", externalTaskId, trackerType);
            return task;
        } catch (IllegalArgumentException e) {
            log.warn("Unsupported tracker type: {}", trackerType, e);
            throw new IllegalArgumentException("Unsupported tracker type: " + trackerType, e);
        } catch (Exception e) {
            log.error("Error getting task {} from tracker: {}", externalTaskId, trackerType, e);
            throw new RuntimeException("Error getting task " + externalTaskId + " from tracker: " + trackerType, e);
        }
    }

    /**
     * Gets a specific task from a tracker using stored settings
     *
     * @param repositoryId ID of the repository to get settings for
     * @param externalTaskId Task ID in the external tracker
     * @return Task information
     */
    public TaskInfo getTaskFromSettings(String repositoryId, String externalTaskId) {
        log.info("Getting task {} from tracker using settings for repository: {}", externalTaskId, repositoryId);

        TrackerSettingsDto settings = getTrackerSettings(repositoryId);
        return getTask(settings.getBaseUrl(), settings.getAuthData(), settings.getProjectId(), externalTaskId, settings.getTrackerType());
    }

    /**
     * Creates a task in a tracker
     *
     * @param baseUrl Base URL of the tracker
     * @param authData Authentication data map
     * @param externalProjectId Project ID in the external tracker
     * @param request Task creation request
     * @param trackerType Type of tracker
     * @return External task ID of the created task
     */
    public String createTask(String baseUrl, Map<String, String> authData, String externalProjectId, TaskCreateRequest request, TrackerType trackerType) {
        log.info("Creating task in project {} in tracker: {}", externalProjectId, trackerType);

        try {
            TaskTrackerClient client = taskTrackerRegistry.getClient(trackerType);
            String externalTaskId = client.createTask(baseUrl, authData, externalProjectId, request);
            log.info("Created task with ID: {} in tracker: {}", externalTaskId, trackerType);
            return externalTaskId;
        } catch (IllegalArgumentException e) {
            log.warn("Unsupported tracker type: {}", trackerType, e);
            throw new IllegalArgumentException("Unsupported tracker type: " + trackerType, e);
        } catch (Exception e) {
            log.error("Error creating task in tracker: {}", trackerType, e);
            throw new RuntimeException("Error creating task in tracker: " + trackerType, e);
        }
    }

    /**
     * Creates a task in a tracker using stored settings
     *
     * @param repositoryId ID of the repository to get settings for
     * @param request Task creation request
     * @return External task ID of the created task
     */
    public String createTaskFromSettings(String repositoryId, TaskCreateRequest request) {
        log.info("Creating task in tracker using settings for repository: {}", repositoryId);

        TrackerSettingsDto settings = getTrackerSettings(repositoryId);
        return createTask(settings.getBaseUrl(), settings.getAuthData(), settings.getProjectId(), request, settings.getTrackerType());
    }

    /**
     * Updates a task in a tracker
     *
     * @param baseUrl Base URL of the tracker
     * @param authData Authentication data map
     * @param externalProjectId Project ID in the external tracker
     * @param externalTaskId Task ID in the external tracker
     * @param request Task update request
     * @param trackerType Type of tracker
     */
    public void updateTask(String baseUrl, Map<String, String> authData, String externalProjectId, String externalTaskId, TaskUpdateRequest request, TrackerType trackerType) {
        log.info("Updating task {} in project {} in tracker: {}", externalTaskId, externalProjectId, trackerType);

        try {
            TaskTrackerClient client = taskTrackerRegistry.getClient(trackerType);
            client.updateTask(baseUrl, authData, externalProjectId, externalTaskId, request);
            log.info("Updated task: {} in tracker: {}", externalTaskId, trackerType);
        } catch (IllegalArgumentException e) {
            log.warn("Unsupported tracker type: {}", trackerType, e);
            throw new IllegalArgumentException("Unsupported tracker type: " + trackerType, e);
        } catch (Exception e) {
            log.error("Error updating task {} in tracker: {}", externalTaskId, trackerType, e);
            throw new RuntimeException("Error updating task " + externalTaskId + " in tracker: " + trackerType, e);
        }
    }

    /**
     * Updates a task in a tracker using stored settings
     *
     * @param repositoryId ID of the repository to get settings for
     * @param externalTaskId Task ID in the external tracker
     * @param request Task update request
     */
    public void updateTaskFromSettings(String repositoryId, String externalTaskId, TaskUpdateRequest request) {
        log.info("Updating task {} in tracker using settings for repository: {}", externalTaskId, repositoryId);

        TrackerSettingsDto settings = getTrackerSettings(repositoryId);
        updateTask(settings.getBaseUrl(), settings.getAuthData(), settings.getProjectId(), externalTaskId, request, settings.getTrackerType());
    }

    /**
     * Deletes a task from a tracker
     *
     * @param baseUrl Base URL of the tracker
     * @param authData Authentication data map
     * @param externalProjectId Project ID in the external tracker
     * @param externalTaskId Task ID in the external tracker
     * @param trackerType Type of tracker
     */
    public void deleteTask(String baseUrl, Map<String, String> authData, String externalProjectId, String externalTaskId, TrackerType trackerType) {
        log.info("Deleting task {} from project {} in tracker: {}", externalTaskId, externalProjectId, trackerType);

        try {
            TaskTrackerClient client = taskTrackerRegistry.getClient(trackerType);
            client.deleteTask(baseUrl, authData, externalProjectId, externalTaskId);
            log.info("Deleted task: {} from tracker: {}", externalTaskId, trackerType);
        } catch (IllegalArgumentException e) {
            log.warn("Unsupported tracker type: {}", trackerType, e);
            throw new IllegalArgumentException("Unsupported tracker type: " + trackerType, e);
        } catch (Exception e) {
            log.error("Error deleting task {} from tracker: {}", externalTaskId, trackerType, e);
            throw new RuntimeException("Error deleting task " + externalTaskId + " from tracker: " + trackerType, e);
        }
    }

    /**
     * Deletes a task from a tracker using stored settings
     *
     * @param repositoryId ID of the repository to get settings for
     * @param externalTaskId Task ID in the external tracker
     */
    public void deleteTaskFromSettings(String repositoryId, String externalTaskId) {
        log.info("Deleting task {} from tracker using settings for repository: {}", externalTaskId, repositoryId);

        TrackerSettingsDto settings = getTrackerSettings(repositoryId);
        deleteTask(settings.getBaseUrl(), settings.getAuthData(), settings.getProjectId(), externalTaskId, settings.getTrackerType());
    }

    /**
     * Helper method to get tracker settings with error handling
     *
     * @param repositoryId ID of the repository
     * @return Tracker settings
     */
    private TrackerSettingsDto getTrackerSettings(String repositoryId) {
        try {
            return trackerSettingsService.getTrackerSettings(repositoryId);
        } catch (NotFoundException e) {
            log.warn("Tracker settings not found for repository: {}", repositoryId);
            throw new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND, "Tracker settings not found for repository: " + repositoryId);
        } catch (Exception e) {
            log.error("Error retrieving tracker settings for repository: {}", repositoryId, e);
            throw new RuntimeException("Error retrieving tracker settings for repository: " + repositoryId, e);
        }
    }
}