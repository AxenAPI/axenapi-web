package pro.axenix_innovation.axenapi.web.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentationRepositoryInitializer implements ApplicationRunner {

    private final LocalGitRepositoryService localGitRepositoryService;
    private final GitRepositoryService gitRepositoryService;
    private final GitCommandService gitCommandService;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        var active = gitRepositoryService.getDocumentationGitRepository();
        if (active == null || Boolean.FALSE.equals(active.getEnabled())) {
            log.info("No active documentation repository configured or it is disabled");
            return;
        }

        boolean matches = localGitRepositoryService.isActiveRepositoryClonedAndMatches();
        if (matches) {
            log.info("Local documentation repository is present and matches the configured remote; skipping clone");
            return;
        }

        if (localGitRepositoryService.isRepositoryExists()) {
            try {
                localGitRepositoryService.deleteLocalRepository();
                log.info("Removed outdated local documentation repository");
            } catch (Exception e) {
                log.warn("Failed to remove local documentation repository before reclone: {}", e.getMessage());
            }
        }

        try {
            String localPath = gitCommandService.cloneProject();
            log.info("Documentation repository ready at: {}", localPath);
        } catch (Exception e) {
            log.warn("Documentation repository clone skipped: {}", e.getMessage());
            log.warn("Application startup continues without a local documentation repository");
        }
    }
}
