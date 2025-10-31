package pro.axenix_innovation.axenapi.web.service.git;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.ImportEventGraphFromRepoPostRequest;
import pro.axenix_innovation.axenapi.web.service.git.EventGraphFromRepoService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.Map;
import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
public class GitImportService {

    private final EventGraphFromRepoService eventGraphFromRepoService;
    private final MessageHelper messageHelper;

    public EventGraphDTO importEventGraphFromRepo(String repository, ImportEventGraphFromRepoPostRequest.AuthTypeEnum authType, String token, String username, String password) {
        try {
            return eventGraphFromRepoService.importEventGraphFromRepo(
                    repository,
                    authType,
                    token,
                    username,
                    password
            );
        } catch (IllegalStateException e) {
            // Handle authentication/token issues
            log.warn("Git authorization failed for repository: {}", repository, e);
            throw new BadRequestException(AppCodeMessageKey.ERROR_GIT_AUTH_FAILED, Map.of("message", e.getMessage()));
        } catch (IllegalArgumentException e) {
            // Handle invalid repository URL or format issues
            log.warn("Invalid Git repository format or URL: {}", repository, e);
            throw new BadRequestException(AppCodeMessageKey.ERROR_GIT_REPO_INVALID_FORMAT, Map.of("message", e.getMessage()));
        } catch (Exception e) {
            // Catch-all for other unexpected errors during import
            log.error("Unexpected error during Git repository import for: {}", repository, e);
            throw new BadRequestException(AppCodeMessageKey.RESP_UNEXPECTED_ERROR, Map.of("message", "An unexpected error occurred during Git repository import: " + e.getMessage()));
        }
    }
}