package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.impl.GitCommandServiceImpl;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService.DOC_REPOSITORY_PATH;

@ExtendWith(MockitoExtension.class)
class StartupRepositoryTests {

    @Nested
    class DocumentationRepositoryInitializerTest {
        @Mock LocalGitRepositoryService local;
        @Mock GitRepositoryService repoSvc;
        @Mock GitCommandService cmdSvc;

        DocumentationRepositoryInitializer init;

        @BeforeEach
        void setUp() {
            init = new DocumentationRepositoryInitializer(local, repoSvc, cmdSvc);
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
            when(local.isActiveRepositoryClonedAndMatches()).thenReturn(true);

            init.run(null);

            verify(local, never()).deleteLocalRepository();
            verify(cmdSvc, never()).cloneProject();
        }

        @Test
        void run_activeEnabled_andLocalNotMatch_deletesAndClones() throws Exception {
            GitRepo repo = GitRepo.builder().enabled(true).build();
            when(repoSvc.getDocumentationGitRepository()).thenReturn(repo);
            when(local.isActiveRepositoryClonedAndMatches()).thenReturn(false);
            when(local.isRepositoryExists()).thenReturn(true);

            init.run(null);

            InOrder order = Mockito.inOrder(local, cmdSvc);
            order.verify(local, times(1)).deleteLocalRepository();
            order.verify(cmdSvc, times(1)).cloneProject();
            verifyNoMoreInteractions(local, cmdSvc);
        }
    }

    @Nested
    class GitCommandServiceImplMetaInitTest {
        @Mock MessageHelper messages;
        @Mock LocalGitRepositoryService local;
        @Mock DocumentationStatusService statusSvc;
        @Mock IndexJsonService indexSvc;
        @Mock DocumentationService docSvc;
        @Mock pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService repoSvc;

        GitCommandServiceImpl service;

        @BeforeEach
        void setup() {
            service = new GitCommandServiceImpl(messages, local, statusSvc, indexSvc, docSvc);
        }

        @Test
        void ensureRootMetaAfterClone_createsRootIndex_and_ProjectMarkdown() throws Exception {
            String repoUrl = "http://git/x/y/project.git";
            when(local.getRepositoryUrl()).thenReturn(repoUrl);

            Path repoPath = Paths.get(DOC_REPOSITORY_PATH).toAbsolutePath().normalize();
            Path projectMd = repoPath.resolve("project.md");

            ObjectNode root = new ObjectMapper().createObjectNode();
            when(indexSvc.ensureIndex(eq(repoPath), eq("project"))).thenReturn(root);

            try (MockedStatic<Files> files = Mockito.mockStatic(Files.class)) {
                files.when(() -> Files.exists(repoPath)).thenReturn(true);
                files.when(() -> Files.exists(projectMd)).thenReturn(false);
                files.when(() -> Files.list(repoPath)).thenReturn(java.util.stream.Stream.empty());
                files.when(() -> Files.writeString(eq(projectMd), anyString())).thenReturn(projectMd);

                // invoke private ensureRootMetaAfterClone via reflection
                Method m = GitCommandServiceImpl.class.getDeclaredMethod("ensureRootMetaAfterClone");
                m.setAccessible(true);
                m.invoke(service);

                // depth/level fields applied
                org.assertj.core.api.Assertions.assertThat(root.get("depth").asInt()).isEqualTo(0);
                org.assertj.core.api.Assertions.assertThat(root.get("level").asInt()).isEqualTo(0);

                // write called for root index and markdown created
                verify(indexSvc, times(1)).write(eq(repoPath), same(root));
                files.verify(() -> Files.writeString(eq(projectMd), anyString()), times(1));
            }
        }

        @Test
        void ensureRootMetaAfterClone_repoPathMissing_noOps() throws Exception {
            String repoUrl = "http://git/x/y/project.git";
            lenient().when(local.getRepositoryUrl()).thenReturn(repoUrl);

            Path repoPath = Paths.get(DOC_REPOSITORY_PATH).toAbsolutePath().normalize();

            try (MockedStatic<Files> files = Mockito.mockStatic(Files.class)) {
                files.when(() -> Files.exists(repoPath)).thenReturn(false);

                Method m = GitCommandServiceImpl.class.getDeclaredMethod("ensureRootMetaAfterClone");
                m.setAccessible(true);
                m.invoke(service);

                verifyNoInteractions(indexSvc);
            }
        }
    }

    @Nested
    class LocalGitRepositoryServiceTest {
        @Mock GitRepositoryService repoSvc;
        @Mock MessageHelper messageHelper;

        LocalGitRepositoryService local;

        @BeforeEach
        void setUp() {
            local = Mockito.spy(new LocalGitRepositoryService(repoSvc, messageHelper));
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
