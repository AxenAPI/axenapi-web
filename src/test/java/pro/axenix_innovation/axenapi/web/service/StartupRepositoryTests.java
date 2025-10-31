package pro.axenix_innovation.axenapi.web.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.GitExceptionResolver;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.impl.GitCommandServiceImpl;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;


@ExtendWith(MockitoExtension.class)
class StartupRepositoryTests {

    @Nested
    class DocumentationRepositoryInitializerTest {
        @Mock
        LocalGitRepositoryService local;

        @Mock
        GitRepositoryService repoSvc;

        @Mock
        GitCommandService cmdSvc;

        @Mock
        org.springframework.core.env.Environment environment;

        DocumentationRepositoryInitializer init;

        @BeforeEach
        void setUp() {
            init = new DocumentationRepositoryInitializer(local, repoSvc, cmdSvc, environment);

            when(environment.getActiveProfiles()).thenReturn(new String[]{"local"});
        }

        @Test
        void run_activeDisabled_doesNothing() throws Exception {
            GitRepo repo = GitRepo.builder().enabled(false).build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);

            init.run(null);

            verifyNoInteractions(local);
            verifyNoInteractions(cmdSvc);
        }

        @Test
        void run_activeEnabled_andLocalMatches_callsClone_noDelete() throws Exception {
            GitRepo repo = GitRepo.builder().enabled(true).build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);
            when(local.isRepositoryExists()).thenReturn(true);
            when(local.isActiveRepositoryClonedAndMatches()).thenReturn(true);

            init.run(null);

            verify(local, never()).recloneRepository();
            verify(local, never()).deleteLocalRepository();
            verify(cmdSvc, never()).cloneProject();
        }

        @Test
        void run_activeEnabled_andLocalNotMatch_deletesAndClones() throws Exception {
            GitRepo repo = GitRepo.builder().enabled(true).build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);
            when(local.isRepositoryExists()).thenReturn(true);
            when(local.isActiveRepositoryClonedAndMatches()).thenReturn(false);
            doNothing().when(local).recloneRepository();

            init.run(null);

            verify(local, times(1)).recloneRepository();
        }
    }


    @Nested
    class GitCommandServiceImplMetaInitTest {
        @Mock MessageHelper messages;
        @Mock LocalGitRepositoryService local;
        @Mock DocumentationStatusService statusSvc;
        @Mock IndexJsonService indexSvc;
        @Mock
        LocalDocumentationProvider docSvc;
        @Mock pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService repoSvc;
        @Mock GitExceptionResolver gitExceptionResolver;
        @Mock GitRepositoryService gitRepositoryService;
        @Mock BranchService branchService;
        @TempDir
        Path tempDir;

        GitCommandServiceImpl service;

        @BeforeEach
        void setup() {
            service = new GitCommandServiceImpl(
                    messages,
                    local,
                    docSvc,
                    gitExceptionResolver,
                    branchService,
                    gitRepositoryService

            );
        }

        @Test
        void ensureRootMetaAfterClone_createsRootIndex_and_ProjectMarkdown() throws Exception {
            String repoUrl = "http://git/x/y/project.git";
            when(local.getRepositoryUrl()).thenReturn(repoUrl);

            Path repoPath = tempDir.resolve("project");
            Files.createDirectories(repoPath);
            String repoPathStr = repoPath.toString();

            Method m = GitCommandServiceImpl.class.getDeclaredMethod("ensureRootMetaAfterClone", String.class);
            m.setAccessible(true);
            m.invoke(service, repoPathStr);

            Path indexFile = repoPath.resolve("_index.json");
            Path mdFile = repoPath.resolve("project.md");

            assertTrue(Files.exists(indexFile), "Файл _index.json должен существовать");
            assertTrue(Files.exists(mdFile), "Файл project.md должен существовать");
        }

        @Test
        void ensureRootMetaAfterClone_repoPathMissing_noOps() throws Exception {
            String repoUrl = "http://git/x/y/project.git";
            lenient().when(local.getRepositoryUrl()).thenReturn(repoUrl);

            String base = "/documentation/articles";
            Path repoPath = Paths.get(base).toAbsolutePath().normalize();
            lenient().when(local.getRepositoryLocalPath()).thenReturn(repoPath.toString());

            try (MockedStatic<Files> files = Mockito.mockStatic(Files.class)) {
                files.when(() -> Files.exists(repoPath)).thenReturn(false);

                Method m = GitCommandServiceImpl.class.getDeclaredMethod("ensureRootMetaAfterClone", String.class);
                m.setAccessible(true);
                m.invoke(service, repoPath.toString());

                verifyNoInteractions(indexSvc);
            }
        }
    }

    @Nested
    class LocalGitRepositoryServiceTest {
        @Mock GitRepositoryService repoSvc;
        @Mock MessageHelper messageHelper;
        @Mock GitExceptionResolver gitExceptionResolver;

        LocalGitRepositoryService local;

        @BeforeEach
        void setUp() {
            local = Mockito.spy(new LocalGitRepositoryService(repoSvc, messageHelper, gitExceptionResolver));
        }

        @Test
        void isActiveRepositoryClonedAndMatches_true_whenUrlsEqualIgnoringGitAndSlash() {
            GitRepo repo = GitRepo.builder().enabled(true).url("http://git/space/repo").build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);
            doReturn(true).when(local).isRepositoryExists();
            doReturn(Optional.of("http://git/space/repo")).when(local).getLocalRemoteUrl();

            org.assertj.core.api.Assertions.assertThat(local.isActiveRepositoryClonedAndMatches()).isTrue();
        }

        @Test
        void isActiveRepositoryClonedAndMatches_false_whenLocalUrlMissing() {
            GitRepo repo = GitRepo.builder().enabled(true).url("http://git/space/repo").build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);
            doReturn(true).when(local).isRepositoryExists();
            doReturn(Optional.empty()).when(local).getLocalRemoteUrl();

            org.assertj.core.api.Assertions.assertThat(local.isActiveRepositoryClonedAndMatches()).isFalse();
        }

        @Test
        void isActiveRepositoryClonedAndMatches_false_whenDifferentUrls() {
            GitRepo repo = GitRepo.builder().enabled(true).url("http://git/space/repoA").build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);
            doReturn(true).when(local).isRepositoryExists();
            doReturn(Optional.of("http://git/space/repoB")).when(local).getLocalRemoteUrl();

            org.assertj.core.api.Assertions.assertThat(local.isActiveRepositoryClonedAndMatches()).isFalse();
        }
    }
}
