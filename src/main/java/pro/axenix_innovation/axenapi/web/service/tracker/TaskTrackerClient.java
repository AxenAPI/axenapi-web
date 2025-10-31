// pro.axenix_innovation.axenapi.web.service.tracker.TaskTrackerClient
package pro.axenix_innovation.axenapi.web.service.tracker;

import pro.axenix_innovation.axenapi.web.model.ProjectInfo;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.entity.TaskInfo;
import pro.axenix_innovation.axenapi.web.model.TaskCreateRequest;
import pro.axenix_innovation.axenapi.web.model.TaskUpdateRequest;

import java.util.List;
import java.util.Map;

public interface TaskTrackerClient {

    List<ProjectInfo> getAllProjects(String baseUrl, Map<String, String> authData);

    TrackerType getSupportedType();

    TaskInfo getTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            String externalTaskId
    );

    String createTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            TaskCreateRequest request
    );

    void updateTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            String externalTaskId,
            TaskUpdateRequest request
    );

    void deleteTask(
            String baseUrl,
            Map<String, String> authData,
            String externalProjectId,
            String externalTaskId
    );
}