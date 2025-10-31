package pro.axenix_innovation.axenapi.web.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.model.BaseResponse;
import pro.axenix_innovation.axenapi.web.model.TrackerSettingsConnectionRequest;
import pro.axenix_innovation.axenapi.web.model.TrackerTypeInfo;
import pro.axenix_innovation.axenapi.web.service.tracker.TrackerIntegrationService;
import pro.axenix_innovation.axenapi.web.service.tracker.TrackerSettingsService;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Контроллер для управления настройками интеграции репозитория с трекером задач
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class RepositoryTrackerApiController implements RepositoryTrackerApi {

    private final TrackerSettingsService trackerSettingsService;
    private final TrackerIntegrationService trackerIntegrationService;
    /**
     * DELETE /git/{repositoryId}/tracker-settings
     * Удаление (деактивация) настроек трекера для репозитория
     */
    @Override
    public ResponseEntity gitRepositoryIdTrackerSettingsDelete(UUID repositoryId) {
        log.info("Deleting tracker settings for repository: {}", repositoryId);
        
        try {
            trackerSettingsService.deleteTrackerSettings(repositoryId.toString());
            
            BaseResponse response = new BaseResponse();
            response.setStatus("OK");
            response.setMessage("Tracker settings successfully deleted");
            response.setCode(200);
            
            return ResponseEntity.ok(response);
            
        } catch (NotFoundException e) {
            log.warn("Tracker settings not found for repository: {}", repositoryId);
            
            BaseResponse response = new BaseResponse();
            response.setStatus("ERROR");
            response.setMessage("Tracker settings not found for repository: " + repositoryId);
            response.setCode(404);
            
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
            
        } catch (Exception e) {
            log.error("Error deleting tracker settings for repository: {}", repositoryId, e);
            
            BaseResponse response = new BaseResponse();
            response.setStatus("ERROR");
            response.setMessage("Internal error while deleting tracker settings: " + e.getMessage());
            response.setCode(500);
            
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * GET /git/{repositoryId}/tracker-settings
     * Получение текущих настроек трекера для репозитория
     */
    @Override
    public ResponseEntity<pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto> gitRepositoryIdTrackerSettingsGet(UUID repositoryId) {
        log.info("Getting tracker settings for repository: {}", repositoryId);
        
        try {
            TrackerSettingsDto settings = trackerSettingsService.getTrackerSettings(repositoryId.toString());
            
            // Преобразуем DTO в model
            pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto modelSettings = 
                convertToModel(settings);
            
            return ResponseEntity.ok(modelSettings);
            
        } catch (NotFoundException e) {
            log.warn("Tracker settings not found for repository: {}", repositoryId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            
        } catch (Exception e) {
            log.error("Error getting tracker settings for repository: {}", repositoryId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * POST /git/{repositoryId}/tracker-settings
     * Создание настроек трекера для репозитория
     */
    @Override
    public ResponseEntity<pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto> gitRepositoryIdTrackerSettingsPost(
            UUID repositoryId,
            pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto trackerSettingsDto) {
        
        log.info("Creating tracker settings for repository: {}", repositoryId);
        
        try {
            // Преобразуем model в DTO
            TrackerSettingsDto dto = convertToDto(trackerSettingsDto);
            dto.setRepositoryId(repositoryId.toString());
            
            // Сохраняем настройки
            TrackerSettingsDto savedSettings = trackerSettingsService.saveTrackerSettings(
                repositoryId.toString(), 
                dto
            );
            
            // Преобразуем обратно в model
            pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto modelSettings = 
                convertToModel(savedSettings);
            
            return ResponseEntity.status(HttpStatus.CREATED).body(modelSettings);
            
        } catch (IllegalArgumentException e) {
            log.warn("Invalid tracker settings for repository: {}", repositoryId, e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
            
        } catch (NotFoundException e) {
            log.warn("Repository not found: {}", repositoryId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            
        } catch (Exception e) {
            log.error("Error creating tracker settings for repository: {}", repositoryId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * GET /git/{repositoryId}/tracker-settings/projects
     * Получение списка проектов из трекера для репозитория
     */
    @Override
    public ResponseEntity<List<pro.axenix_innovation.axenapi.web.model.ProjectInfo>>
    gitRepositoryIdTrackerSettingsProjectsPost(TrackerSettingsConnectionRequest request) {

        log.info("Getting projects from tracker: {}", request.getTrackerType());

        try {
            // Convert model tracker type to entity tracker type
            pro.axenix_innovation.axenapi.web.entity.TrackerType trackerType =
                    pro.axenix_innovation.axenapi.web.entity.TrackerType.valueOf(
                            request.getTrackerType().name()
                    );

            // Use the new service to get projects
            List<pro.axenix_innovation.axenapi.web.model.ProjectInfo> projects =
                    trackerIntegrationService.getAllProjects(request.getBaseUrl(), request.getAuthData(), trackerType);

            return ResponseEntity.ok(projects);

        } catch (IllegalArgumentException e) {
            log.warn("Unsupported tracker type: {}", request.getTrackerType(), e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        } catch (Exception e) {
            log.error("Error getting projects from tracker", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
    /**
     * Преобразование DTO в model
     */
    private pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto convertToModel(TrackerSettingsDto dto) {
        return pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto.builder()
                .trackerType(
                        pro.axenix_innovation.axenapi.web.model.TrackerType.valueOf(
                                dto.getTrackerType().name() // ← entity → name() → model
                        )
                )
                .baseUrl(dto.getBaseUrl())
                .projectId(dto.getProjectId())
                .projectName(dto.getProjectName())
                .authData(dto.getAuthData())
                .build();
    }

    /**
     * Преобразование model в DTO
     */
    private TrackerSettingsDto convertToDto(pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto model) {
        return TrackerSettingsDto.builder()
                .trackerType(
                        pro.axenix_innovation.axenapi.web.entity.TrackerType.valueOf(
                                model.getTrackerType().name()
                        )
                )
                .baseUrl(model.getBaseUrl())
                .projectId(model.getProjectId())
                .projectName(model.getProjectName())
                .authData(model.getAuthData())
                .isActive(true)
                .build();
    }

    /**
     * GET /tracker-types
     * Получение списка поддерживаемых типов трекеров
     */
    @Override
    public ResponseEntity<List<TrackerTypeInfo>> trackerTypesGet() {
        log.info("Getting list of supported tracker types");

        List<pro.axenix_innovation.axenapi.web.entity.TrackerType> supportedTypes =
                List.of(pro.axenix_innovation.axenapi.web.entity.TrackerType.values());

        List<TrackerTypeInfo> result = supportedTypes.stream()
                .map(type -> {
                    TrackerTypeInfo info = new TrackerTypeInfo();
                    // Конвертация entity → model
                    info.setType(
                            pro.axenix_innovation.axenapi.web.model.TrackerType.valueOf(type.name())
                    );
                    info.setDisplayName(type.name());
                    info.setDescription("Трекер задач: " + type.name());
                    return info;
                })
                .collect(Collectors.toList());

        return ResponseEntity.ok(result);
    }
//
//    /**
//     * Преобразование KanboardProject DTO в model
//     */
//    private pro.axenix_innovation.axenapi.web.model.KanboardProject convertProjectToModel(KanboardProject dto) {
//        pro.axenix_innovation.axenapi.web.model.KanboardProject model =
//            new pro.axenix_innovation.axenapi.web.model.KanboardProject();
//
//        model.setId(dto.getId());
//        model.setName(dto.getName());
//        model.setIdentifier(dto.getIdentifier());
//
//        return model;
//    }
}

