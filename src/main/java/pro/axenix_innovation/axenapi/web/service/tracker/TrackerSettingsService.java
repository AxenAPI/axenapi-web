package pro.axenix_innovation.axenapi.web.service.tracker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.RepositoryTrackerSettings;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.repository.RepositoryTrackerSettingsRepository;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Сервис для управления настройками интеграции репозитория с трекером задач
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrackerSettingsService {
    
    private final RepositoryTrackerSettingsRepository settingsRepository;
    private final ObjectMapper objectMapper;
    
    /**
     * Сохранить настройки трекера для репозитория
     */
    public TrackerSettingsDto saveTrackerSettings(String repositoryId, TrackerSettingsDto dto) {
        log.info("Saving tracker settings for repository: {}", repositoryId);
        
        // Проверяем, существуют ли уже настройки для этого репозитория
        Optional<RepositoryTrackerSettings> existingSettings = 
            settingsRepository.findByRepositoryId(repositoryId);
        
        RepositoryTrackerSettings settings;
        if (existingSettings.isPresent()) {
            settings = existingSettings.get();
            log.info("Updating existing tracker settings with id: {}", settings.getId());
        } else {
            settings = new RepositoryTrackerSettings();
            settings.setRepositoryId(repositoryId);
            log.info("Creating new tracker settings for repository: {}", repositoryId);
        }
        
        settings.setTrackerType(dto.getTrackerType());
        settings.setBaseUrl(dto.getBaseUrl());
        settings.setProjectId(dto.getProjectId());
        settings.setProjectName(dto.getProjectName());
        settings.setIsActive(dto.getIsActive() != null ? dto.getIsActive() : true);
        
        // Преобразуем authData в JSON строку
        String authConfigJson = convertAuthDataToJson(dto.getAuthData());
        settings.setAuthConfig(authConfigJson);
        
        RepositoryTrackerSettings savedSettings = settingsRepository.save(settings);
        log.info("Tracker settings saved successfully with id: {}", savedSettings.getId());
        
        return convertToDto(savedSettings);
    }
    
    /**
     * Получить настройки трекера для репозитория
     */
    public TrackerSettingsDto getTrackerSettings(String repositoryId) {
        log.info("Getting tracker settings for repository: {}", repositoryId);
        
        RepositoryTrackerSettings settings = settingsRepository
            .findByRepositoryIdAndIsActive(repositoryId, true)
            .orElseThrow(() -> new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND, 
                "for repository: " + repositoryId));
        
        return convertToDto(settings);
    }
    
    /**
     * Получить настройки трекера по ID
     */
    public TrackerSettingsDto getTrackerSettingsById(UUID id) {
        log.info("Getting tracker settings by id: {}", id);
        
        RepositoryTrackerSettings settings = settingsRepository
            .findById(id)
            .orElseThrow(() -> new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND, 
                "with id: " + id));
        
        return convertToDto(settings);
    }
    
    /**
     * Обновить настройки трекера
     */
    public TrackerSettingsDto updateTrackerSettings(String repositoryId, TrackerSettingsDto dto) {
        log.info("Updating tracker settings for repository: {}", repositoryId);
        
        RepositoryTrackerSettings settings = settingsRepository
            .findByRepositoryId(repositoryId)
            .orElseThrow(() -> new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND, 
                "for repository: " + repositoryId));
        
        settings.setTrackerType(dto.getTrackerType());
        settings.setBaseUrl(dto.getBaseUrl());
        settings.setProjectId(dto.getProjectId());
        settings.setProjectName(dto.getProjectName());
        
        if (dto.getIsActive() != null) {
            settings.setIsActive(dto.getIsActive());
        }
        
        // Обновляем authConfig если предоставлены новые данные
        if (dto.getAuthData() != null && !dto.getAuthData().isEmpty()) {
            String authConfigJson = convertAuthDataToJson(dto.getAuthData());
            settings.setAuthConfig(authConfigJson);
        }
        
        RepositoryTrackerSettings updatedSettings = settingsRepository.save(settings);
        log.info("Tracker settings updated successfully");
        
        return convertToDto(updatedSettings);
    }
    
    /**
     * Удалить настройки трекера для репозитория
     */
    public void deleteTrackerSettings(String repositoryId) {
        log.info("Deleting tracker settings for repository: {}", repositoryId);
        
        settingsRepository.deleteByRepositoryId(repositoryId);
        log.info("Tracker settings deleted successfully");
    }
    
        /**
         * Деактивировать настройки трекера
         */
        public void deactivateTrackerSettings(String repositoryId) {
            log.info("Deactivating tracker settings for repository: {}", repositoryId);
    
            RepositoryTrackerSettings settings = settingsRepository
                .findByRepositoryId(repositoryId)
                .orElseThrow(() -> new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND,
                    "for repository: " + repositoryId));
    
            settingsRepository.deactivate(settings.getId());
            log.info("Tracker settings deactivated successfully");
        }
    
        /**
         * Активировать настройки трекера
         */
        public void activateTrackerSettings(String repositoryId) {
            log.info("Activating tracker settings for repository: {}", repositoryId);
    
            RepositoryTrackerSettings settings = settingsRepository
                .findByRepositoryId(repositoryId)
                .orElseThrow(() -> new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND,
                    "for repository: " + repositoryId));
    
            settingsRepository.activate(settings.getId());
            log.info("Tracker settings activated successfully");
        }
    
        /**
         * Обновить только аутентификационные данные трекера для репозитория.
         * Используется, например, при автоматическом получении нового токена.
         */
        public void updateTrackerAuthData(String repositoryId, Map<String, String> newAuthData) {
            log.info("Updating tracker auth data for repository: {}", repositoryId);
    
            RepositoryTrackerSettings settings = settingsRepository
                .findByRepositoryId(repositoryId)
                .orElseThrow(() -> new NotFoundException(AppCodeMessageKey.ERROR_TRACKER_SETTINGS_NOT_FOUND,
                    "for repository: " + repositoryId));
    
            String authConfigJson = convertAuthDataToJson(newAuthData);
            settings.setAuthConfig(authConfigJson);
    
            settingsRepository.save(settings);
            log.info("Tracker auth data updated successfully for repository: {}", repositoryId);
        }
        
    /**
     * Проверить существование настроек для репозитория
     */
    public boolean hasTrackerSettings(String repositoryId) {
        return settingsRepository.existsByRepositoryId(repositoryId);
    }
    
    /**
     * Преобразовать Entity в DTO
     */
        private TrackerSettingsDto convertToDto(RepositoryTrackerSettings settings) {
            Map<String, String> authData = convertJsonToAuthData(settings.getAuthConfig());
            authData.put("repositoryId", settings.getRepositoryId()); // Add repositoryId to authData
    
            return TrackerSettingsDto.builder()
                .id(settings.getId())
                .repositoryId(settings.getRepositoryId())
                .trackerType(settings.getTrackerType())
                .baseUrl(settings.getBaseUrl())
                .authData(authData)
                .projectId(settings.getProjectId())
                .projectName(settings.getProjectName())
                .isActive(settings.getIsActive())
                .build();
        }    
    /**
     * Преобразовать authData Map в JSON строку
     */
    private String convertAuthDataToJson(Map<String, String> authData) {
        try {
            return objectMapper.writeValueAsString(authData);
        } catch (JsonProcessingException e) {
            log.error("Error converting authData to JSON", e);
            throw new IllegalArgumentException("Invalid auth data format", e);
        }
    }
    
    /**
     * Преобразовать JSON строку в authData Map
     */
    @SuppressWarnings("unchecked")
    private Map<String, String> convertJsonToAuthData(String authConfigJson) {
        try {
            return objectMapper.readValue(authConfigJson, Map.class);
        } catch (JsonProcessingException e) {
            log.error("Error converting JSON to authData", e);
            return new HashMap<>();
        }
    }
}
