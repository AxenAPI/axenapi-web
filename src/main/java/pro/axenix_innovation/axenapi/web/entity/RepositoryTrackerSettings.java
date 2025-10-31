package pro.axenix_innovation.axenapi.web.entity;

import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entity для хранения настроек интеграции репозитория с трекером задач
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RepositoryTrackerSettings {
    
    /**
     * Уникальный идентификатор записи
     */
    private UUID id;
    
    /**
     * ID репозитория документации (внешний ключ на gitrepo)
     */
    private String repositoryId;
    
    /**
     * Тип трекера (KANBANBOARD, JIRA, GITHUB и т.д.)
     */
    private TrackerType trackerType;
    
    /**
     * Базовый URL трекера
     */
    private String baseUrl;
    
    /**
     * JSON конфигурация авторизации (зависит от типа трекера)
     * Хранится в виде JSON строки
     */
    private String authConfig;
    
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
    
    /**
     * Дата создания настройки
     */
    private LocalDateTime createdAt;
    
    /**
     * Дата последнего обновления
     */
    private LocalDateTime updatedAt;
}
