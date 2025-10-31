package pro.axenix_innovation.axenapi.web.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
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
    private final Environment environment;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        boolean isLocalProfile = false;
        for (String profile : environment.getActiveProfiles()) {
            if ("local".equals(profile)) {
                isLocalProfile = true;
                break;
            }
        }

        if (!isLocalProfile) {
            log.info("Профиль 'local' не активен — пропускаем клонирование репозитория");
            return;
        }

        var active = gitRepositoryService.getDocumentationGitRepository();
        if (active == null || Boolean.FALSE.equals(active.getEnabled())) {
            log.info("No active documentation repository configured or it is disabled");
            return;
        }

        if (!localGitRepositoryService.isRepositoryExists() || !localGitRepositoryService.isActiveRepositoryClonedAndMatches()) {
            log.info("Local repository does not exist or does not match settings. Attempting to clone...");
            try {
                localGitRepositoryService.recloneRepository();
                String localPath = localGitRepositoryService.getRepositoryLocalPath();
                log.info("Documentation repository ready at: {}", localPath);
                try {
                    System.setProperty("axenapi.docs.baseDir", java.nio.file.Paths.get(localPath).toAbsolutePath().normalize().toString());
                    log.info("Set system property axenapi.docs.baseDir to {}", System.getProperty("axenapi.docs.baseDir"));
                } catch (Exception ex) {
                    log.debug("Failed to set axenapi.docs.baseDir: {}", ex.getMessage());
                }
            } catch (Exception e) {
                log.warn("Documentation repository clone skipped: {}", e.getMessage());
                log.warn("Application startup continues without a local documentation repository");
            }
        } else {
            log.info("Local repository already exists and matches settings. Skipping clone.");
            String localPath = localGitRepositoryService.getRepositoryLocalPath();
            try {
                System.setProperty("axenapi.docs.baseDir", java.nio.file.Paths.get(localPath).toAbsolutePath().normalize().toString());
                log.info("Set system property axenapi.docs.baseDir to {}", System.getProperty("axenapi.docs.baseDir"));
            } catch (Exception ex) {
                log.debug("Failed to set axenapi.docs.baseDir: {}", ex.getMessage());
            }
        }
    }
}