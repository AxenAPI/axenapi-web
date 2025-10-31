package pro.axenix_innovation.axenapi.web.service.git.impl;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.PushCommand;
import org.eclipse.jgit.api.errors.TransportException;
import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.MergeRequestApi;
import org.gitlab4j.api.UserApi;
import org.gitlab4j.api.models.MergeRequest;
import org.gitlab4j.api.models.Project;
import org.gitlab4j.api.models.User;
import org.junit.jupiter.api.Test;
import pro.axenix_innovation.axenapi.web.exception.git.GitException;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.IndexJsonService;
import pro.axenix_innovation.axenapi.web.service.LocalDocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitExceptionResolver;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class GitCommandServiceImplDefaultBranchTest {

    @Test
    void createMergeRequest_targets_project_default_branch_and_skips_when_source_is_default() throws Exception {
        MessageHelper messageHelper = mock(MessageHelper.class);
        LocalGitRepositoryService localGitRepositoryService = mock(LocalGitRepositoryService.class);
        DocumentationStatusService documentationStatusService = mock(DocumentationStatusService.class);
        IndexJsonService indexJsonService = mock(IndexJsonService.class);
        LocalDocumentationProvider localDocumentationProvider = mock(LocalDocumentationProvider.class);
        GitExceptionResolver gitExceptionResolver = mock(GitExceptionResolver.class);
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        BranchService branchService = mock(BranchService.class);

        GitCommandServiceImpl service = new GitCommandServiceImpl(
                messageHelper,
                localGitRepositoryService,
                localDocumentationProvider,
                gitExceptionResolver,
                branchService,
                gitRepositoryService
        );

        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);

        Git git = mock(Git.class);
        when(localGitRepositoryService.getClonedLocalGit()).thenReturn(git);

        PushCommand pushCommand = mock(PushCommand.class, RETURNS_SELF);
        when(git.push()).thenReturn(pushCommand);
        when(pushCommand.call()).thenReturn(Collections.emptyList());

        var jgitRepo = mock(org.eclipse.jgit.lib.Repository.class);
        when(localGitRepositoryService.getLocalGitRepository()).thenReturn(jgitRepo);
        when(jgitRepo.getBranch()).thenReturn("feature/foo");

        GitLabApi gitLabApi = mock(GitLabApi.class);
        Project project = mock(Project.class);
        MergeRequestApi mrApi = mock(MergeRequestApi.class);
        UserApi userApi = mock(UserApi.class);
        User user = mock(User.class);

        when(localGitRepositoryService.getGitLabApi()).thenReturn(gitLabApi);
        when(localGitRepositoryService.getGitLabApiProject()).thenReturn(project);
        when(project.getId()).thenReturn(1L);
        when(project.getDefaultBranch()).thenReturn("main");
        when(gitLabApi.getMergeRequestApi()).thenReturn(mrApi);
        when(gitLabApi.getUserApi()).thenReturn(userApi);
        when(userApi.getCurrentUser()).thenReturn(user);
        when(user.getId()).thenReturn(100L);

        MergeRequest mr = mock(MergeRequest.class);
        when(mr.getWebUrl()).thenReturn("http://mr.url");
        when(mrApi.createMergeRequest(eq(1L), eq("feature/foo"), eq("main"), anyString(), anyString(), eq(100L)))
                .thenReturn(mr);

        String url = service.createMergeRequest("title");

        assertEquals("http://mr.url", url);
        verify(mrApi).createMergeRequest(eq(1L), eq("feature/foo"), eq("main"), anyString(), anyString(), eq(100L));

        when(jgitRepo.getBranch()).thenReturn("main");
        String url2 = service.createMergeRequest("title2");

        assertEquals("", url2);
        verify(mrApi, times(1)).createMergeRequest(anyLong(), anyString(), anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void createMergeRequest_maps_non_fast_forward_push_to_400() throws Exception {
        MessageHelper messageHelper = mock(MessageHelper.class);
        LocalGitRepositoryService localGitRepositoryService = mock(LocalGitRepositoryService.class);
        DocumentationStatusService documentationStatusService = mock(DocumentationStatusService.class);
        IndexJsonService indexJsonService = mock(IndexJsonService.class);
        LocalDocumentationProvider localDocumentationProvider = mock(LocalDocumentationProvider.class);
        GitExceptionResolver gitExceptionResolver = mock(GitExceptionResolver.class);
        GitRepositoryService gitRepositoryService = mock(GitRepositoryService.class);
        BranchService branchService = mock(BranchService.class);

        GitCommandServiceImpl service = new GitCommandServiceImpl(
                messageHelper,
                localGitRepositoryService,
                localDocumentationProvider,
                gitExceptionResolver,
                branchService,
                gitRepositoryService
        );

        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);

        Git git = mock(Git.class);
        when(localGitRepositoryService.getClonedLocalGit()).thenReturn(git);

        PushCommand pushCommand = mock(PushCommand.class, RETURNS_SELF);
        when(git.push()).thenReturn(pushCommand);
        when(pushCommand.call()).thenThrow(new TransportException("non-fast-forward"));

        var jgitRepo = mock(org.eclipse.jgit.lib.Repository.class);
        when(localGitRepositoryService.getLocalGitRepository()).thenReturn(jgitRepo);
        when(jgitRepo.getBranch()).thenReturn("feature/foo");

        GitLabApi gitLabApi = mock(GitLabApi.class);
        when(localGitRepositoryService.getGitLabApi()).thenReturn(gitLabApi);
        Project project = mock(Project.class);
        when(localGitRepositoryService.getGitLabApiProject()).thenReturn(project);
        when(project.getDefaultBranch()).thenReturn("main");

        GitException ex = assertThrows(GitException.class, () -> service.createMergeRequest("title"));
        assertEquals(400, ex.getHttpStatus().value());
    }
}
