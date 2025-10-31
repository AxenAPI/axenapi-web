package pro.axenix_innovation.axenapi.web.service.git;

import org.eclipse.jgit.api.FetchCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ListBranchCommand;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.RefDatabase;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.ProjectApi;
import org.gitlab4j.api.models.Project;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.*;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.LocalBranchService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.doReturn;

public class LocalGitRepositoryServiceTest {

    @InjectMocks
    private LocalGitRepositoryService localGitRepositoryService;

    @Mock
    private GitRepositoryService gitRepositoryServiceMock;

    @Mock
    private GitRepo gitRepoMock;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void testGetRepositoryUrlSuccess() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(gitRepoMock);
        when(gitRepoMock.getUrl()).thenReturn("url");

        assertEquals(localGitRepositoryService.getRepositoryUrl(), gitRepoMock.getUrl());
        assertNotNull(gitRepoMock);
    }

    @Test
    void testGetRepositoryUrlWithException() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(null);

        assertThrows(RuntimeException.class, () -> localGitRepositoryService.getRepositoryUrl());
    }

    @Test
    void testGetRepositoryTokenSuccess() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(gitRepoMock);
        when(gitRepoMock.getToken()).thenReturn("token");

        assertEquals(localGitRepositoryService.getRepositoryToken(), gitRepoMock.getToken());
        assertNotNull(gitRepoMock);
    }

    @Test
    void testGetRepositoryTokenWithException() {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(null);

        assertThrows(RuntimeException.class, () -> localGitRepositoryService.getRepositoryToken());
    }

    @Test
    void testGetGitLabApiProjectWithException() throws GitLabApiException {
        when(gitRepositoryServiceMock.getDocumentationGitRepository()).thenReturn(gitRepoMock);
        when(gitRepoMock.getUrl()).thenReturn("http://url/url");
        GitLabApi gitLabApiMock = mock(GitLabApi.class);
        ProjectApi projectApiMock = mock(ProjectApi.class);

        when(gitLabApiMock.getProjectApi()).thenReturn(projectApiMock);
        when(projectApiMock.getProject("url", "url")).thenReturn(mock(Project.class));

        assertThrows(GitLabApiException.class, () -> localGitRepositoryService.getGitLabApiProject());
    }

    @Test
    void getBranches_uses_remote_HEAD_as_base() throws Exception {
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        MessageHelper messageHelper = mock(MessageHelper.class);
        GitExceptionResolver gitExceptionResolver = mock(GitExceptionResolver.class);
        LocalGitRepositoryService localGitService = new LocalGitRepositoryService(
                gitRepositoryService, messageHelper, gitExceptionResolver
        );

        LocalBranchService branchService = new LocalBranchService(
                gitRepositoryService,
                messageHelper,
                gitExceptionResolver,
                localGitService
        );

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        repo.setUrl("http://gitlab.example/group/project");
        repo.setToken("token");
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);

        Git git = mock(Git.class);
        Repository repository = mock(Repository.class);
        when(git.getRepository()).thenReturn(repository);

        // Fetch
        FetchCommand fetchCommand = mock(FetchCommand.class, RETURNS_SELF);
        when(git.fetch()).thenReturn(fetchCommand);
        when(fetchCommand.call()).thenReturn(null);

        // Branch listing
        ListBranchCommand localBranchList = mock(ListBranchCommand.class, RETURNS_SELF);
        ListBranchCommand remoteBranchList = mock(ListBranchCommand.class, RETURNS_SELF);
        when(git.branchList()).thenReturn(localBranchList);
        when(git.branchList().setListMode(ListBranchCommand.ListMode.REMOTE)).thenReturn(remoteBranchList);

        Ref localFeature = mock(Ref.class);
        when(localFeature.getName()).thenReturn("refs/heads/feature");
        when(localBranchList.call()).thenReturn(List.of(localFeature));

        Ref remoteMain = mock(Ref.class);
        when(remoteMain.getName()).thenReturn("refs/remotes/origin/main");
        Ref remoteFeature = mock(Ref.class);
        when(remoteFeature.getName()).thenReturn("refs/remotes/origin/feature");
        when(remoteBranchList.call()).thenReturn(List.of(remoteMain, remoteFeature));

        when(repository.getBranch()).thenReturn("feature");

        // RefDatabase (для getDefaultBranch)
        RefDatabase refDb = mock(RefDatabase.class);
        when(repository.getRefDatabase()).thenReturn(refDb);

        Ref localHeadRef = mock(Ref.class);
        when(localHeadRef.getName()).thenReturn("refs/heads/feature");
        when(localHeadRef.getObjectId()).thenReturn(mock(ObjectId.class));

        Ref remoteMainRef = mock(Ref.class);
        when(remoteMainRef.getName()).thenReturn("refs/remotes/origin/main");
        when(remoteMainRef.getObjectId()).thenReturn(mock(ObjectId.class));

        when(refDb.getRefsByPrefix("refs/heads/")).thenReturn(List.of(localHeadRef));
        when(refDb.getRefsByPrefix("refs/remotes/origin/")).thenReturn(List.of(remoteMainRef, mock(Ref.class)));

        // HEAD reference (для getDefaultBranch)
        Ref headRef = mock(Ref.class);
        Ref targetRef = mock(Ref.class);
        when(targetRef.getName()).thenReturn("refs/remotes/origin/main");
        when(headRef.getTarget()).thenReturn(targetRef);
        when(repository.exactRef("refs/remotes/origin/HEAD")).thenReturn(headRef);

        // Resolving commits
        ObjectId mainId = mock(ObjectId.class);
        ObjectId featureId = mock(ObjectId.class);
        when(repository.resolve("main")).thenReturn(mainId);
        when(repository.resolve("feature")).thenReturn(featureId);
        when(repository.resolve("origin/main")).thenReturn(mainId);

        Ref featureRef = mock(Ref.class);
        when(featureRef.getObjectId()).thenReturn(featureId);
        when(repository.findRef("refs/heads/feature")).thenReturn(featureRef);
        when(repository.findRef("refs/remotes/origin/main")).thenReturn(mock(Ref.class));

        // Commit info
        PersonIdent authorIdent = mock(PersonIdent.class);
        when(authorIdent.getWhen()).thenReturn(Date.from(Instant.now()));
        RevCommit mockCommit = mock(RevCommit.class);
        when(mockCommit.getAuthorIdent()).thenReturn(authorIdent);
        when(mockCommit.getId()).thenReturn(mock(ObjectId.class));

        try (MockedConstruction<RevWalk> mockedRevWalk = mockConstruction(RevWalk.class, (revWalk, context) -> {
            doAnswer(inv -> mockCommit).when(revWalk).parseCommit(any());
            doNothing().when(revWalk).markStart((RevCommit) any());
            doNothing().when(revWalk).markUninteresting(any()); // ← ДОБАВЛЕНО
            when(revWalk.next()).thenReturn(mockCommit).thenReturn(null);
            doNothing().when(revWalk).close();
        })) {
            // Создаём spy от LocalGitRepositoryService
            LocalGitRepositoryService localGitSpy = spy(localGitService);
            doReturn(true).when(localGitSpy).isRepositoryExists();
            doReturn(git).when(localGitSpy).getClonedLocalGit();
            doReturn(new UsernamePasswordCredentialsProvider("user", "token"))
                    .when(localGitSpy).getLocalCredentialsProvider();

            // Мокаем getDefaultBranch — критически важно!
            doReturn("main").when(localGitSpy).getDefaultBranch(git);
            
            // Также мокаем isActiveRepositoryClonedAndMatches, чтобы избежать вызова recloneRepository
            doReturn(true).when(localGitSpy).isActiveRepositoryClonedAndMatches();

            // Подменяем зависимость в LocalBranchService через Reflection
            Field field = LocalBranchService.class.getDeclaredField("localGitRepositoryService");
            field.setAccessible(true);
            field.set(branchService, localGitSpy);

            // Выполняем тест
            List<BranchInfo> branches = branchService.getBranches();

            assertNotNull(branches);
            assertFalse(branches.isEmpty());
            Set<String> names = branches.stream().map(BranchInfo::getName).collect(Collectors.toSet());
            assertTrue(names.contains("main"));
            assertTrue(names.contains("feature"));
        }
    }

    @Test
    void isActiveRepositoryClonedAndMatches_normalizes_urls() {
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        MessageHelper messageHelper = mock(MessageHelper.class);
        GitExceptionResolver gitExceptionResolver = mock(GitExceptionResolver.class);

        LocalGitRepositoryService service = new LocalGitRepositoryService(gitRepositoryService, messageHelper,gitExceptionResolver);

        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        repo.setUrl("https://gitlab.com/group/project.git");
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);

        LocalGitRepositoryService spyService = spy(service);
        doReturn(true).when(spyService).isRepositoryExists();
        doReturn(Optional.of("https://gitlab.com/group/project")).when(spyService).getLocalRemoteUrl();

        assertTrue(spyService.isActiveRepositoryClonedAndMatches());

        // mismatch
        doReturn(Optional.of("https://gitlab.com/group/another")).when(spyService).getLocalRemoteUrl();
        assertFalse(spyService.isActiveRepositoryClonedAndMatches());
    }

    @Test
    void getLocalRemoteUrl_empty_when_repo_not_exists() {
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        MessageHelper messageHelper = mock(MessageHelper.class);
        GitExceptionResolver gitExceptionResolver = mock(GitExceptionResolver.class);
        LocalGitRepositoryService service = new LocalGitRepositoryService(gitRepositoryService, messageHelper, gitExceptionResolver);
        LocalGitRepositoryService spyService = spy(service);

        doReturn(false).when(spyService).isRepositoryExists();
        assertTrue(spyService.getLocalRemoteUrl().isEmpty());
    }

    @Test
    void defaultBranch_falls_back_to_gitlab_project_default() throws Exception {
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        MessageHelper messageHelper = mock(MessageHelper.class);
        GitExceptionResolver gitExceptionResolver = mock(GitExceptionResolver.class);
        LocalGitRepositoryService service = new LocalGitRepositoryService(gitRepositoryService, messageHelper, gitExceptionResolver);
        LocalGitRepositoryService spyService = spy(service);

        // Avoid reading origin/HEAD
        doReturn(false).when(spyService).isRepositoryExists();
        Project project = mock(Project.class);
        when(project.getDefaultBranch()).thenReturn("main");
        doReturn(project).when(spyService).getGitLabApiProject();

        assertEquals("main", spyService.getDefaultBranch());
    }
}
