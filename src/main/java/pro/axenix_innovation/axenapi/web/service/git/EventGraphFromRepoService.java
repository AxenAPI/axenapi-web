package pro.axenix_innovation.axenapi.web.service.git;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.exception.git.GitCloneException;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.ImportEventGraphFromRepoPostRequest;

import java.nio.file.Files;
import java.nio.file.Path;

@Service
@RequiredArgsConstructor
public class EventGraphFromRepoService {
    private final LocalGitRepositoryService  localGitRepositoryService;
    private final GitCommandService  gitCommandService;
    public EventGraphDTO importEventGraphFromRepo(
            String repository,
            ImportEventGraphFromRepoPostRequest.AuthTypeEnum authType,
            String token,
            String username,
            String password
    ) throws Exception {
        try {
            localGitRepositoryService.setRepositoryUrlOverride(repository);
            UsernamePasswordCredentialsProvider creds = null;
            if (authType == ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN) {
                String raw = token == null ? "" : token.trim();
                if (raw.toLowerCase().startsWith("bearer ")) raw = raw.substring(7).trim();
                creds = new UsernamePasswordCredentialsProvider("git", raw);
            } else if (authType == ImportEventGraphFromRepoPostRequest.AuthTypeEnum.BASIC) {
                creds = new UsernamePasswordCredentialsProvider(
                        username == null ? "" : username,
                        password == null ? "" : password
                );
            }
            localGitRepositoryService.setLocalCredentialsProviderOverride(creds);

            String repoRoot;
            try {
                repoRoot = gitCommandService.cloneProject();
            } catch (GitCloneException e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
            Path repoPath = Path.of(repoRoot);

            Path egDir = repoPath.resolve("_eventgraph");
            if (!Files.isDirectory(egDir)) {
                throw new IllegalArgumentException("invalid_repo_format: _eventgraph folder not found");
            }

            Path egJson = egDir.resolve("eventgraph.json");
            if (!Files.isRegularFile(egJson)) {
                throw new IllegalArgumentException("invalid_repo_format: _eventgraph/eventgraph.json not found");
            }

            String json = Files.readString(egJson);
            ObjectMapper mapper = new ObjectMapper();
            return mapper.readValue(json, EventGraphDTO.class);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RuntimeException("Import failed: " + ex.getMessage(), ex);
        }
    }
}
