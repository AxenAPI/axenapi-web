package pro.axenix_innovation.axenapi.web.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;

import java.util.Map;
import java.util.UUID;

/**
 * DTO для передачи настроек трекера
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrackerSettingsDto {
    
    /**
     * ID настройки (опционально, для обновления)
     */
    private UUID id;
    
    /**
     * ID репозитория
     */
    private String repositoryId;
    
    /**
     * Тип трекера
     */
    private TrackerType trackerType;
    
    /**
     * Базовый URL трекера
     */
    private String baseUrl;
    
    /**
     * Данные авторизации (зависят от типа трекера)
     * Для KanbanBoard: username, apiToken
     * Для Jira: email, apiToken или token
     * Для GitHub: token
     * Для GitLab: token
     * Для Trello: apiKey, token
     * Для Asana: token
     */
    private Map<String, String> authData;
    
    /**
     * ID проекта в трекере
     */
    private String projectId;
    
    /**
     * Название проекта в трекере
     */
    private String projectName;
    
    /**
     * Активна ли интеграция
     */
    private Boolean isActive;
}
