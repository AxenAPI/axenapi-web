package pro.axenix_innovation.axenapi.web.service.tracker.tasklinkbuilder.impl.kanboard;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import pro.axenix_innovation.axenapi.web.dto.KanboardProject;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.model.ProjectInfo;
import pro.axenix_innovation.axenapi.web.model.TaskCreateRequest;
import pro.axenix_innovation.axenapi.web.model.TaskUpdateRequest;
import pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@Component
@RequiredArgsConstructor
public class KanboardTaskTrackerClient implements TaskTrackerClient {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public TrackerType getSupportedType() {
        return TrackerType.KANBOARD;
    }

    @Override
    public TaskInfo getTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            String externalTaskId) {

        String username = authData.get("username");
        String apiToken = authData.get("apiToken");

        if (username == null || apiToken == null) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        Integer taskId;
        try {
            taskId = Integer.valueOf(externalTaskId);
        } catch (NumberFormatException e) {
            throw new BadRequestException(ERROR_KANBOARD_TASK_ID_INVALID);
        }

        Map<String, Object> rawTask = getTaskFromApi(baseUrl, username, apiToken, taskId);

        String title = (String) rawTask.getOrDefault("title", "");
        String description = (String) rawTask.getOrDefault("description", "");
        String status = (String) rawTask.getOrDefault("column_title", "Unknown");
        String assigneeId = rawTask.get("owner_id") != null ? String.valueOf(rawTask.get("owner_id")) : null;

        // Extract tags using Kanboard's native tag API
        List<String> tags = getTaskTags(baseUrl, username, apiToken, externalTaskId);

        return TaskInfo.builder()
                .externalId(externalTaskId)
                .title(title)
                .description(description)
                .status(status)
                .assigneeId(assigneeId)
                .tags(tags)
                .build();
    }

    @Override
    public String createTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            TaskCreateRequest request) {

        String username = authData.get("username");
        String apiToken = authData.get("apiToken");

        if (username == null || apiToken == null) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        Integer taskId = createTaskInApi(
                baseUrl,
                username,
                apiToken,
                externalProjectId,
                request.getName(),
                request.getDescription(),
                request.getTags()
        );

        // Set tags for the task using Kanboard's native tag API
        if (request.getTags() != null && !request.getTags().isEmpty()) {
            setTaskTags(baseUrl, username, apiToken, externalProjectId, taskId.toString(), request.getTags());
        }

        return String.valueOf(taskId);
    }

    @Override
    public void updateTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            String externalTaskId,
            TaskUpdateRequest request) {

        String username = authData.get("username");
        String apiToken = authData.get("apiToken");

        if (username == null || apiToken == null) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        Integer taskId;
        try {
            taskId = Integer.valueOf(externalTaskId);
        } catch (NumberFormatException e) {
            throw new BadRequestException(ERROR_KANBOARD_TASK_ID_INVALID);
        }

        boolean success = updateTaskInApi(
                baseUrl,
                username,
                apiToken,
                taskId,
                request.getName(),
                request.getDescription(),
                request.getTags()
        );

        // Update tags for the task using Kanboard's native tag API
        if (request.getTags() != null) {
            setTaskTags(baseUrl, username, apiToken, externalProjectId, externalTaskId, request.getTags());
        }

        if (!success) {
            throw new RuntimeException(String.valueOf(ERROR_KANBOARD_TASK_UPDATE_FAILED));
        }
    }

    @Override
    public void deleteTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            String externalTaskId) {

        String username = authData.get("username");
        String apiToken = authData.get("apiToken");

        if (username == null || apiToken == null) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        Integer taskId;
        try {
            taskId = Integer.valueOf(externalTaskId);
        } catch (NumberFormatException e) {
            throw new BadRequestException(ERROR_KANBOARD_TASK_ID_INVALID);
        }

        boolean success = deleteTaskInApi(baseUrl, username, apiToken, taskId);
        if (!success) {
            throw new RuntimeException(ERROR_KANBOARD_TASK_DELETE_FAILED.getMessageKey());
        }
    }


    @Override
    public List<ProjectInfo> getAllProjects(String baseUrl, Map<String, String> authData) {
        String username = authData.get("username");
        String apiToken = authData.get("apiToken");

        if (username == null || apiToken == null) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        List<KanboardProject> kanboardProjects = fetchAllProjectsFromApi(baseUrl, username, apiToken);

        return kanboardProjects.stream()
                .map(p -> ProjectInfo.builder()
                        .id(p.getId())
                        .name(p.getName())
                        .key(p.getIdentifier())
                        .build())
                .collect(Collectors.toList());
    }
    private List<KanboardProject> fetchAllProjectsFromApi(String baseUrl, String username, String apiToken) {
        log.info("Getting all projects from Kanboard: {}", baseUrl);

        String cleanBaseUrl = baseUrl != null ? baseUrl.trim() : "";
        String cleanUsername = username != null ? username.trim() : "";
        String cleanApiToken = apiToken != null ? apiToken.trim() : "";

        if (cleanBaseUrl.isEmpty() || cleanUsername.isEmpty() || cleanApiToken.isEmpty()) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        try {
            Map<String, Object> jsonRpcRequest = new HashMap<>();
            jsonRpcRequest.put("jsonrpc", "2.0");
            jsonRpcRequest.put("method", "getAllProjects");
            jsonRpcRequest.put("id", 1);
            jsonRpcRequest.put("params", new Object[]{});

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBasicAuth(cleanUsername, cleanApiToken);

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(jsonRpcRequest, headers);
            String url = cleanBaseUrl + "/jsonrpc.php";
            log.debug("Fetching projects from URL: {}", url);

            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null) {
                log.error("Empty response from Kanboard API");
                throw new IllegalStateException(ERROR_KANBOARD_EMPTY_RESPONSE.getMessageKey());
            }

            if (body.containsKey("error")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> error = (Map<String, Object>) body.get("error");
                String errorMessage = (String) error.get("message");
                int errorCode = (int) error.get("code");

                log.error("Kanboard API error while fetching projects - code: {}, message: {}", errorCode, errorMessage);
                throw new RuntimeException("Error fetching projects: " + errorMessage);
            }

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> projects = (List<Map<String, Object>>) body.get("result");

            if (projects == null) {
                log.warn("No projects found in Kanboard (result is null)");
                return Collections.emptyList();
            }

            log.info("Found {} project(s) in Kanboard", projects.size());

            return projects.stream()
                    .filter(p -> "1".equals(String.valueOf(p.get("is_active"))))
                    .map(p -> KanboardProject.builder()
                            .id(String.valueOf(p.get("id")))
                            .name(String.valueOf(p.get("name")))
                            .identifier(p.get("identifier") != null ? String.valueOf(p.get("identifier")) : null)
                            .description(p.get("description") != null ? String.valueOf(p.get("description")) : null)
                            .build())
                    .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("Unexpected error while fetching projects from Kanboard", e);
            throw new RuntimeException("Failed to get projects from Kanboard: " + e.getMessage(), e);
        }
    }




    private Map<String, Object> getTaskFromApi(String baseUrl, String username, String apiToken, Integer taskId) {
        log.info("Getting task {} from Kanboard: {}", taskId, baseUrl);

        Map<String, Object> jsonRpcRequest = new HashMap<>();
        jsonRpcRequest.put("jsonrpc", "2.0");
        jsonRpcRequest.put("method", "getTask");
        jsonRpcRequest.put("id", 1);

        Map<String, Object> params = new HashMap<>();
        params.put("task_id", taskId);
        jsonRpcRequest.put("params", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(username, apiToken);
        String url = baseUrl.trim() + "/jsonrpc.php";
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(jsonRpcRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
        Map<String, Object> body = response.getBody();

        if (body == null) {
            log.error("Empty response from Kanboard API for task {}", taskId);
            throw new IllegalStateException(ERROR_KANBOARD_EMPTY_RESPONSE.getMessageKey());
        }

        if (body.containsKey("error")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> error = (Map<String, Object>) body.get("error");
            int errorCode = (int) error.get("code");

            if (errorCode == 1013) {
                throw new NotFoundException(ERROR_KANBOARD_TASK_NOT_FOUND);
            }

            throw new RuntimeException("Kanboard API error: " + error.get("message"));
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> task = (Map<String, Object>) body.get("result");

        if (task == null || task.isEmpty()) {
            throw new NotFoundException(ERROR_KANBOARD_TASK_NOT_FOUND);
        }

        return task;
    }

    private Integer createTaskInApi(String baseUrl, String username, String apiToken,
                                    String projectId, String title, String description, List<String> tags) {
        log.info("=== Kanboard createTaskInApi called ===");
        log.info("Raw Base URL: '{}'", baseUrl);
        log.info("Username: '{}'", username);
        log.info("API Token length (raw): {}", apiToken != null ? apiToken.length() : "NULL");

        String cleanBaseUrl = baseUrl != null ? baseUrl.trim() : "";
        String cleanApiToken = apiToken != null ? apiToken.trim() : "";
        String cleanUsername = username != null ? username.trim() : "";

        if (cleanBaseUrl.isEmpty() || cleanApiToken.isEmpty() || cleanUsername.isEmpty()) {
            throw new BadRequestException(ERROR_KANBOARD_AUTH_MISSING);
        }

        if (!projectId.matches("\\d+")) {
            throw new BadRequestException(ERROR_KANBOARD_PROJECT_ID_INVALID);
        }
        Integer projectIdInt = Integer.parseInt(projectId);

        Map<String, Object> jsonRpcRequest = new HashMap<>();
        jsonRpcRequest.put("jsonrpc", "2.0");
        jsonRpcRequest.put("method", "createTask");
        jsonRpcRequest.put("id", 1);

        Map<String, Object> params = new HashMap<>();
        params.put("title", title);
        params.put("project_id", projectIdInt);
        if (description != null && !description.trim().isEmpty()) {
            params.put("description", description.trim());
        }
        // Add tags if present - Kanboard uses the category field for tags
        if (tags != null && !tags.isEmpty()) {
            // For Kanboard, we'll use the category field to represent tags
            String category = String.join(", ", tags); // Join all tags with comma
            params.put("category_name", category);
        }
        jsonRpcRequest.put("params", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(cleanUsername, cleanApiToken);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(jsonRpcRequest, headers);
        String url = cleanBaseUrl + "/jsonrpc.php";
        log.info("Final Kanboard API URL: '{}'", url);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null) {
                log.error("Empty response from Kanboard API when creating task");
                throw new IllegalStateException(ERROR_KANBOARD_EMPTY_RESPONSE.getMessageKey());
            }

            if (body.containsKey("error")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> error = (Map<String, Object>) body.get("error");
                int errorCode = (int) error.get("code");
                String errorMessage = (String) error.get("message");

                log.warn("Kanboard API error (code={}): {}", errorCode, errorMessage);

                if (errorCode == 1012) {
                    throw new NotFoundException(ERROR_KANBOARD_PROJECT_NOT_FOUND);
                }
                if (errorCode == 1007) {
                    throw new BadRequestException(ERROR_KANBOARD_TASK_TITLE_INVALID);
                }

                throw new RuntimeException("Kanboard API error: " + errorMessage);
            }

            Object result = body.get("result");
            if (result instanceof Integer) {
                return (Integer) result;
            } else if (result instanceof String) {
                return Integer.parseInt((String) result);
            } else {
                log.error("Unexpected result type: {}", result);
                throw new IllegalStateException(ERROR_KANBOARD_TASK_CREATE_UNEXPECTED_RESULT.getMessageKey());
            }
        } catch (Exception e) {
            log.error("Failed to create task in Kanboard", e);
            throw new RuntimeException("Failed to create task in Kanboard: " + e.getMessage(), e);
        }
    }

    private boolean updateTaskInApi(String baseUrl, String username, String apiToken,
                                    Integer taskId, String title, String description, List<String> tags) {
        String cleanBaseUrl = baseUrl.trim();
        String cleanUsername = username.trim();
        String cleanApiToken = apiToken.trim();

        String url = cleanBaseUrl + "/jsonrpc.php";

        Map<String, Object> params = new HashMap<>();
        params.put("id", taskId);
        if (title != null) params.put("title", title);
        if (description != null) params.put("description", description);
        // Add tags if present - Kanboard uses the category field for tags
        if (tags != null) {
            // For Kanboard, we'll use the category field to represent tags
            String category = tags.isEmpty() ? "" : String.join(", ", tags); // Join all tags with comma or empty if none
            params.put("category_name", category);
        }

        Map<String, Object> request = new HashMap<>();
        request.put("jsonrpc", "2.0");
        request.put("method", "updateTask");
        request.put("id", 1);
        request.put("params", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(cleanUsername, cleanApiToken);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null) {
                throw new IllegalStateException(ERROR_KANBOARD_EMPTY_RESPONSE.getMessageKey());
            }

            if (body.containsKey("error")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> error = (Map<String, Object>) body.get("error");
                int errorCode = (int) error.get("code");

                if (errorCode == 1013) {
                    throw new NotFoundException(ERROR_KANBOARD_TASK_NOT_FOUND);
                }

                log.warn("Kanboard update error: {}", error.get("message"));
                throw new BadRequestException(ERROR_TASK_UPDATE_FAILED);
            }

            return body.get("result") instanceof Boolean && (Boolean) body.get("result");

        } catch (Exception e) {
            log.error("Failed to update task in Kanboard", e);
            throw new RuntimeException(ERROR_TASK_UPDATE_FAILED.getMessageKey(), e);
        }
    }

    private boolean deleteTaskInApi(String baseUrl, String username, String apiToken, Integer taskId) {
        String cleanBaseUrl = baseUrl.trim();
        String cleanUsername = username.trim();
        String cleanApiToken = apiToken.trim();

        String url = cleanBaseUrl + "/jsonrpc.php";

        Map<String, Object> params = new HashMap<>();
        params.put("task_id", taskId);

        Map<String, Object> request = new HashMap<>();
        request.put("jsonrpc", "2.0");
        request.put("method", "removeTask");
        request.put("id", 1);
        request.put("params", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(cleanUsername, cleanApiToken);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null) {
                throw new IllegalStateException(ERROR_KANBOARD_EMPTY_RESPONSE.getMessageKey());
            }

            if (body.containsKey("error")) {
                @SuppressWarnings("unchecked")
                Map<String, Object> error = (Map<String, Object>) body.get("error");
                int errorCode = (int) error.get("code");

                if (errorCode == 1013) {
                    throw new NotFoundException(ERROR_KANBOARD_TASK_NOT_FOUND);
                }

                throw new RuntimeException(ERROR_KANBOARD_TASK_FETCH_FAILED.getMessageKey());
            }

            return body.get("result") instanceof Boolean && (Boolean) body.get("result");

        } catch (Exception e) {
            log.error("Failed to delete task in Kanboard", e);
            throw new RuntimeException(ERROR_KANBOARD_TASK_FETCH_FAILED.getMessageKey(), e);
        }
    }


    /**
     * Sets tags for a task using Kanboard's native tag API
     */
    private void setTaskTags(String baseUrl, String username, String apiToken, String projectId, String taskId, List<String> tags) {
        String cleanBaseUrl = baseUrl.trim();
        String cleanUsername = username.trim();
        String cleanApiToken = apiToken.trim();

        String url = cleanBaseUrl + "/jsonrpc.php";

        Map<String, Object> jsonRpcRequest = new HashMap<>();
        jsonRpcRequest.put("jsonrpc", "2.0");
        jsonRpcRequest.put("method", "setTaskTags");
        jsonRpcRequest.put("id", 1);

        // Convert taskId to integer for the API call
        Integer taskIdInt;
        try {
            taskIdInt = Integer.valueOf(taskId);
        } catch (NumberFormatException e) {
            log.error("Invalid task ID for setTaskTags: {}", taskId);
            return;
        }

        // Convert projectId to integer for the API call
        Integer projectIdInt;
        try {
            projectIdInt = Integer.valueOf(projectId);
        } catch (NumberFormatException e) {
            log.error("Invalid project ID for setTaskTags: {}", projectId);
            return;
        }

        // Prepare the parameters for the API call
        List<Object> params = new ArrayList<>();
        params.add(projectIdInt);  // project_id
        params.add(taskIdInt);     // task_id
        params.add(tags);          // tags list

        jsonRpcRequest.put("params", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(cleanUsername, cleanApiToken);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(jsonRpcRequest, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null) {
                log.error("Empty response when setting tags for task '{}' in Kanboard", taskId);
                return;
            }

            if (body.containsKey("error")) {
                log.warn("Error setting tags for task '{}' in Kanboard: {}", taskId, body.get("error"));
                return;
            }

            log.debug("Successfully set tags for task '{}' in Kanboard", taskId);

        } catch (Exception e) {
            log.error("Failed to set tags for task '{}' in Kanboard", taskId, e);
        }
    }

    /**
     * Gets tags for a task using Kanboard's native tag API
     */
    private List<String> getTaskTags(String baseUrl, String username, String apiToken, String taskId) {
        String cleanBaseUrl = baseUrl.trim();
        String cleanUsername = username.trim();
        String cleanApiToken = apiToken.trim();

        String url = cleanBaseUrl + "/jsonrpc.php";

        Map<String, Object> jsonRpcRequest = new HashMap<>();
        jsonRpcRequest.put("jsonrpc", "2.0");
        jsonRpcRequest.put("method", "getTaskTags");
        jsonRpcRequest.put("id", 1);

        // Convert taskId to integer for the API call
        Integer taskIdInt;
        try {
            taskIdInt = Integer.valueOf(taskId);
        } catch (NumberFormatException e) {
            log.error("Invalid task ID for getTaskTags: {}", taskId);
            return new ArrayList<>();
        }

        // Prepare the parameters for the API call
        List<Object> params = new ArrayList<>();
        params.add(taskIdInt);  // task_id

        jsonRpcRequest.put("params", params);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBasicAuth(cleanUsername, cleanApiToken);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(jsonRpcRequest, headers);

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> body = response.getBody();

            if (body == null) {
                log.error("Empty response when getting tags for task '{}' from Kanboard", taskId);
                return new ArrayList<>();
            }

            if (body.containsKey("error")) {
                log.warn("Error getting tags for task '{}' from Kanboard: {}", taskId, body.get("error"));
                return new ArrayList<>();
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> result = (Map<String, Object>) body.get("result");

            if (result == null) {
                log.debug("No tags found for task '{}' in Kanboard", taskId);
                return new ArrayList<>();
            }

            // Convert the map of id->name to a list of tag names
            List<String> tags = new ArrayList<>();
            for (Object value : result.values()) {
                if (value instanceof String) {
                    tags.add((String) value);
                }
            }

            log.debug("Successfully retrieved tags for task '{}' from Kanboard: {}", taskId, tags);
            return tags;

        } catch (Exception e) {
            log.error("Failed to get tags for task '{}' from Kanboard", taskId, e);
            return new ArrayList<>();
        }
    }
}