package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.NotFoundException;
import pro.axenix_innovation.axenapi.web.exception.git.*;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;
import pro.axenix_innovation.axenapi.web.service.BranchService;
import pro.axenix_innovation.axenapi.web.service.MarkdownService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.EventGraphFromRepoService;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandServiceProvider;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.hamcrest.Matchers.*;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@SpringBootTest
@AutoConfigureMockMvc
public class AxenAPIControllerGitTest {

    private final List<Path> createdFiles = new ArrayList<>();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GitRepository gitRepository;

    @MockitoBean
    private MessageHelper messageHelper;

    @MockitoBean
    private MarkdownService markdownService;

    @MockitoBean
    private BranchService gitBranchService;

    @MockitoBean
    private LocalGitRepositoryService localGitRepositoryService;

    @MockitoBean
    private GitCommandService gitCommandService;

    @MockitoBean
    private GitCommandServiceProvider gitCommandServiceProvider;

    @MockitoBean
    private pro.axenix_innovation.axenapi.web.service.git.status.DocumentationStatusService documentationStatusService;

    @MockitoBean
    private EventGraphFromRepoService eventGraphFromRepoService;

    @AfterEach
    public void cleanup() throws IOException {
        for (Path path : createdFiles) {
            if (Files.exists(path)) {
                Files.delete(path);
            }
        }
        createdFiles.clear();
    }
    
    @AfterEach
    void after() {
        gitRepository.deleteAll();
    }

    private GitRepo createGitRepo() {
        return createGitRepo(true);
    }

    private GitRepo createGitRepo(boolean enabled) {
        return createRepo("testUrl", "testToken", GitRepoType.CODE, enabled);
    }

    private GitRepoDto createGitRepoDto(String id) {
        return GitRepoDto.builder()
                .id(id)
                .url("http://gitlab-common.ru-central1.internal/axenapi/axenapi-web")
                .token("glpat-MzzCh1dbsnxAPKPkRTUM")
                .type(GitRepoDto.TypeEnum.CODE)
                //.enabled(true)
                .build();
    }

    //////////////////////////////////////////--- SaveMarkdown ---/////////////////////////////////////////

    @Test
    public void testSaveMarkdownPost_Success() throws Exception {
        String markdownText = "# Hello, world";

        String uniqueFileName = "readme_" + UUID.randomUUID() + ".md";
        String relativePath = "markdown/" + uniqueFileName;

        String tempDir = System.getProperty("java.io.tmpdir");
        Path filePath = Paths.get(tempDir, relativePath);
        Path parentDir = filePath.getParent();

        SaveMarkdownPost201Response response = new SaveMarkdownPost201Response();
        response.setMessage(messageHelper.getMessage(RESP_OK_MD_FILE_SAVED.getMessageKey()));
        response.setCode(RESP_OK_MD_FILE_SAVED.getCode());
        response.setFilePath(filePath.toAbsolutePath().toString());

        when(markdownService.saveMarkdownToFile(markdownText, relativePath)).thenAnswer(invocation -> {
            if (!Files.exists(parentDir)) {
                Files.createDirectories(parentDir);
            }
            Files.writeString(filePath, markdownText);
            createdFiles.add(filePath);
            return response;
        });

        String requestJson = String.format("""
            {
                "markdown": "%s",
                "filePath": "%s"
            }
            """, markdownText, relativePath);

        mockMvc.perform(post("/saveMarkdown")
                        .header("Authorization", "Bearer test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message").value(messageHelper.getMessage(RESP_OK_MD_FILE_SAVED.getMessageKey())))
                .andExpect(jsonPath("$.code").value(RESP_OK_MD_FILE_SAVED.getCode()))
                .andExpect(jsonPath("$.filePath").value(filePath.toAbsolutePath().toString()));

        verify(markdownService, times(1)).saveMarkdownToFile(markdownText, relativePath);
    }

    @Test
    public void testSaveMarkdownPost_EmptyMarkdown() throws Exception {
        String markdownText = " ";
        String relativePath = "markdown/readme_" + UUID.randomUUID() + ".md";

        String requestJson = String.format("""
            {
                "markdown": "%s",
                "filePath": "%s"
            }
            """, markdownText, relativePath);

        when(markdownService.saveMarkdownToFile(markdownText, relativePath))
                .thenThrow(new IllegalArgumentException("Markdown content is empty"));

        mockMvc.perform(post("/saveMarkdown")
                        .header("Authorization", "Bearer test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Markdown content is empty"));

        verify(markdownService, times(1)).saveMarkdownToFile(markdownText, relativePath);
    }

    @Test
    public void testSaveMarkdownPost_InternalServerError() throws Exception {
        String markdownText = "# crash";
        String relativePath = "markdown/readme_" + UUID.randomUUID() + ".md";

        String requestJson = String.format("""
            {
                "markdown": "%s",
                "filePath": "%s"
            }
            """, markdownText, relativePath);

        when(markdownService.saveMarkdownToFile(markdownText, relativePath))
                .thenThrow(new MarkdownException("Failed to save Markdown file", HttpStatus.INTERNAL_SERVER_ERROR));

        mockMvc.perform(post("/saveMarkdown")
                        .header("Authorization", "Bearer test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Failed to save Markdown file"));

        verify(markdownService, times(1)).saveMarkdownToFile(markdownText, relativePath);
    }


    //////////////////////////////////////////--- GitBranch ---/////////////////////////////////////////

    @Test
    void testBranchesGetReturnsOkWithPublishedBranch() throws Exception {
        BranchInfo info = new BranchInfo(
                "feature/foo",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED,
                BranchInfo.BaseStatusEnum.ACTUAL,
                "2025-09-09T10:45:21Z"
        );

        when(gitBranchService.getBranches()).thenReturn(List.of(info));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("feature/foo"))
                .andExpect(jsonPath("$[0].remoteStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$[0].baseStatus").value("ACTUAL"))
                .andExpect(jsonPath("$[0].lastCommit").value("2025-09-09T10:45:21Z"));
    }

    @Test
    void testBranchesGetWithLocalOnlyBranch() throws Exception {
        BranchInfo info = new BranchInfo(
                "feature/LOCAL",
                true,
                BranchInfo.RemoteStatusEnum.LOCAL,
                BranchInfo.BaseStatusEnum.OUTDATED,
                null
        );

        when(gitBranchService.getBranches()).thenReturn(List.of(info));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("feature/LOCAL"))
                .andExpect(jsonPath("$[0].remoteStatus").value("LOCAL"))
                .andExpect(jsonPath("$[0].baseStatus").value("OUTDATED"))
                .andExpect(jsonPath("$[0].lastCommit").doesNotExist());
    }

    @Test
    void testBranchesGetWithRemoteOnlyBranch() throws Exception {
        BranchInfo info = new BranchInfo(
                "feature/REMOTE",
                true,
                BranchInfo.RemoteStatusEnum.REMOTE,
                BranchInfo.BaseStatusEnum.ACTUAL,
                null
        );

        when(gitBranchService.getBranches()).thenReturn(List.of(info));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("feature/REMOTE"))
                .andExpect(jsonPath("$[0].remoteStatus").value("REMOTE"))
                .andExpect(jsonPath("$[0].baseStatus").value("ACTUAL"))
                .andExpect(jsonPath("$[0].lastCommit").doesNotExist());
    }

    @Test
    void testBranchesGetWithEmptyList() throws Exception {
        when(gitBranchService.getBranches()).thenReturn(List.of());

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void testBranchesGetHandlesNotFoundException() throws Exception {
        NotFoundException exception = new NotFoundException(
                AppCodeMessageKey.BRANCHES_ERROR_NOT_FOUND,
                Map.of("0", "develop")
        );

        when(gitBranchService.getBranches()).thenThrow(exception);

        when(messageHelper.getMessage(BRANCHES_ERROR_NOT_FOUND.getMessageKey(), exception.getMessage()))
                .thenReturn("Not found: Base branch 'develop' not found");

        mockMvc.perform(get("/git/branches")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(BRANCHES_ERROR_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value("Not found: Base branch 'develop' not found"));
    }

    @Test
    void testBranchesGetHandlesBadRequestException() throws Exception {
        String branchName = "develop";

        BadRequestException exception = new BadRequestException(
                AppCodeMessageKey.BRANCHES_ERROR_BAD_REQUEST,
                Map.of("0", branchName)
        );

        when(gitBranchService.getBranches()).thenThrow(exception);

        when(messageHelper.getMessage(exception.getAppCodeMessageKey().getMessageKey(), exception.getMessage()))
                .thenReturn("Bad request while fetching branches: " + branchName);

        mockMvc.perform(get("/git/branches")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(BRANCHES_ERROR_BAD_REQUEST.getCode()))
                .andExpect(jsonPath("$.message").value("Bad request while fetching branches: " + branchName));
    }

    @Test
    void testBranchesGetHandlesGenericException() throws Exception {
        when(gitBranchService.getBranches())
                .thenThrow(new GitBranchesException("", ERROR_BRANCH_INTERNAL));
        when(messageHelper.getMessage(eq("axenapi.resp.error.branches.internal")))
                .thenReturn("Error while fetching branches");

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(ERROR_BRANCH_INTERNAL.getCode()))
                .andExpect(jsonPath("$.message").value("Error while fetching branches"));
    }

    @Test
    void testBranchesGetMultipleBranches() throws Exception {
        BranchInfo b1 = new BranchInfo(
                "feature/foo",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED,
                BranchInfo.BaseStatusEnum.ACTUAL,
                "2025-09-09T10:45:21Z"
        );
        BranchInfo b2 = new BranchInfo(
                "feature/LOCAL",
                true,
                BranchInfo.RemoteStatusEnum.LOCAL,
                BranchInfo.BaseStatusEnum.OUTDATED,
                null
        );
        BranchInfo b3 = new BranchInfo(
                "feature/REMOTE",
                true,
                BranchInfo.RemoteStatusEnum.REMOTE,
                BranchInfo.BaseStatusEnum.ACTUAL,
                "2025-09-08T08:15:00Z"
        );

        when(gitBranchService.getBranches()).thenReturn(List.of(b1, b2, b3));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].name", containsInAnyOrder("feature/foo", "feature/LOCAL", "feature/REMOTE")))
                .andExpect(jsonPath("$[?(@.name=='feature/foo')].remoteStatus").value(hasItem("PUBLISHED")))
                .andExpect(jsonPath("$[?(@.name=='feature/LOCAL')].remoteStatus").value(hasItem("LOCAL")))
                .andExpect(jsonPath("$[?(@.name=='feature/REMOTE')].remoteStatus").value(hasItem("REMOTE")))
                .andExpect(jsonPath("$[?(@.name=='feature/foo')].baseStatus").value(hasItem("ACTUAL")))
                .andExpect(jsonPath("$[?(@.name=='feature/LOCAL')].baseStatus").value(hasItem("OUTDATED")))
                .andExpect(jsonPath("$[?(@.name=='feature/REMOTE')].baseStatus").value(hasItem("ACTUAL")))
                .andExpect(jsonPath("$[?(@.name=='feature/foo')].lastCommit").value(hasItem("2025-09-09T10:45:21Z")))
                .andExpect(jsonPath("$[?(@.name=='feature/LOCAL')].lastCommit").value(hasItem(nullValue())))
                .andExpect(jsonPath("$[?(@.name=='feature/REMOTE')].lastCommit").value(hasItem("2025-09-08T08:15:00Z")));
    }

    @Test
    void testBranchesGetWithNullLastCommit() throws Exception {
        BranchInfo branch = new BranchInfo(
                "hotfix/nullcommit",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED,
                BranchInfo.BaseStatusEnum.ACTUAL,
                null
        );

        when(gitBranchService.getBranches()).thenReturn(List.of(branch));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("hotfix/nullcommit"))
                .andExpect(jsonPath("$[0].lastCommit").doesNotExist());
    }

    @Test
    void testBranchesGetWithMixedLocalRemoteBranches() throws Exception {
        BranchInfo LOCALOnly = new BranchInfo("feature/LOCALOnly",
                true,
                BranchInfo.RemoteStatusEnum.LOCAL, BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-09T12:00:00Z");
        BranchInfo remoteOnly = new BranchInfo("feature/remoteOnly",
                true,
                BranchInfo.RemoteStatusEnum.REMOTE, BranchInfo.BaseStatusEnum.ACTUAL, null);
        BranchInfo PUBLISHED = new BranchInfo("feature/PUBLISHED",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED, BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-08T08:15:00Z");

        when(gitBranchService.getBranches()).thenReturn(List.of(LOCALOnly, remoteOnly, PUBLISHED));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[?(@.name=='feature/LOCALOnly')].remoteStatus").value(hasItem("LOCAL")))
                .andExpect(jsonPath("$[?(@.name=='feature/remoteOnly')].remoteStatus").value(hasItem("REMOTE")))
                .andExpect(jsonPath("$[?(@.name=='feature/PUBLISHED')].remoteStatus").value(hasItem("PUBLISHED")));
    }

    @Test
    void testBranchesGetReturnsCorrectISO8601Date() throws Exception {
        String dateStr = "2025-09-09T12:00:00Z";
        BranchInfo branch = new BranchInfo("feature/dateTest",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED, BranchInfo.BaseStatusEnum.ACTUAL, dateStr);

        when(gitBranchService.getBranches()).thenReturn(List.of(branch));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].lastCommit").value(dateStr));
    }

    @Test
    void testBranchesGetWithNullOrEmptyName() throws Exception {
        BranchInfo nullName = new BranchInfo(null,
                true,
                BranchInfo.RemoteStatusEnum.LOCAL, BranchInfo.BaseStatusEnum.ACTUAL, null);
        BranchInfo emptyName = new BranchInfo("",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED, BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-09T12:00:00Z");

        when(gitBranchService.getBranches()).thenReturn(List.of(nullName, emptyName));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").doesNotExist())
                .andExpect(jsonPath("$[1].name").value(""));
    }

    @Test
    void testBranchesGetEnsuresJsonFieldsAlwaysPresent() throws Exception {
        BranchInfo branch = new BranchInfo("feature/fields",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED, BranchInfo.BaseStatusEnum.ACTUAL, null);

        when(gitBranchService.getBranches()).thenReturn(List.of(branch));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("feature/fields"))
                .andExpect(jsonPath("$[0].remoteStatus").value("PUBLISHED"))
                .andExpect(jsonPath("$[0].baseStatus").value("ACTUAL"))
                .andExpect(jsonPath("$[0].lastCommit").doesNotExist());
    }

    @Test
    void testBranchesGetWithLargeNumberOfBranches() throws Exception {
        List<BranchInfo> branches = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            branches.add(new BranchInfo("feature/" + i,
                    true,
                    BranchInfo.RemoteStatusEnum.LOCAL, BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-09T12:00:00Z"));
        }

        when(gitBranchService.getBranches()).thenReturn(branches);

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(100)));
    }

    @Test
    void shouldReturnUnknownBaseStatusIfDefaultBranchMissing() throws Exception {
        BranchInfo feature = new BranchInfo(
                "feature/test",
                true,
                BranchInfo.RemoteStatusEnum.LOCAL,
                BranchInfo.BaseStatusEnum.UNKNOWN,
                "2025-09-09T10:45:21Z"
        );

        when(gitBranchService.getBranches())
                .thenReturn(List.of(feature));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("feature/test"))
                .andExpect(jsonPath("$[0].baseStatus").value("UNKNOWN")); // проверяем что UNKNOWN отдался
    }

    @Test
    void shouldMarkBranchAsPublishedIfExistsBothLocallyAndRemote() throws Exception {
        BranchInfo branch = new BranchInfo(
                "feature/dup",
                true,
                BranchInfo.RemoteStatusEnum.PUBLISHED,
                BranchInfo.BaseStatusEnum.ACTUAL,
                "2025-09-09T10:45:21Z"
        );

        when(gitBranchService.getBranches())
                .thenReturn(List.of(branch));

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("feature/dup"))
                .andExpect(jsonPath("$[0].remoteStatus").value("PUBLISHED"));
    }

    @Test
    void shouldHandleLargeNumberOfBranches() throws Exception {
        List<BranchInfo> branches = IntStream.range(0, 1000)
                .mapToObj(i -> new BranchInfo(
                        "feature/branch-" + i,
                        true,
                        BranchInfo.RemoteStatusEnum.LOCAL,
                        BranchInfo.BaseStatusEnum.ACTUAL,
                        null
                ))
                .toList();

        when(gitBranchService.getBranches()).thenReturn(branches);

        long start = System.currentTimeMillis();

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1000)))
                .andExpect(jsonPath("$[0].name", startsWith("feature/branch-")));

        long duration = System.currentTimeMillis() - start;
        assert(duration < 5000);
    }


    @Test
    void testBranchesGetReturnsServiceUnavailableOnNetworkError() throws Exception {
        when(gitBranchService.getBranches())
                .thenThrow(new GitBranchesException("Network error", ERROR_BRANCH_INTERNAL));
        when(messageHelper.getMessage(eq("axenapi.resp.error.branches.internal")))
                .thenReturn("Error while fetching branches");

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ERROR_BRANCH_INTERNAL.getCode()))
                .andExpect(jsonPath("$.message").value("Error while fetching branches"));
    }

    @Test
    void testBranchesGetReturnsBadGatewayOnGitApiError() throws Exception {
        when(gitBranchService.getBranches())
                .thenThrow(new GitBranchesException("Git API error", ERROR_BRANCH_INTERNAL));
        when(messageHelper.getMessage(eq("axenapi.resp.error.branches.internal")))
                .thenReturn("Error while fetching branches");

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value(ERROR_BRANCH_INTERNAL.getCode()))
                .andExpect(jsonPath("$.message").value("Error while fetching branches"));
    }

    @Test
    void testBranchesGetReturnsUnauthorizedOnInvalidToken() throws Exception {
        when(gitBranchService.getBranches())
                .thenThrow(new GitAuthorizationException("unauthorized", ERROR_BRANCH_UNAUTHORIZED));
        when(messageHelper.getMessage(eq(ERROR_BRANCH_UNAUTHORIZED.getMessageKey())))
                .thenReturn("Unauthorized");

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ERROR_BRANCH_UNAUTHORIZED.getCode()))
                .andExpect(jsonPath("$.message").value("Unauthorized"));
    }

    @Test
    void testBranchesGetReturnsForbiddenOnInsufficientPermissions() throws Exception {
        when(gitBranchService.getBranches())
                .thenThrow(new GitAuthorizationException("forbidden", ERROR_BRANCH_UNAUTHORIZED));
        when(messageHelper.getMessage(eq(ERROR_BRANCH_UNAUTHORIZED.getMessageKey())))
                .thenReturn("Forbidden");

        mockMvc.perform(get("/git/branches"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ERROR_BRANCH_UNAUTHORIZED.getCode()))
                .andExpect(jsonPath("$.message").value("Forbidden"));
    }

    @Test
    void testAllAppCodeMessageKeysExistInMessageBundles() {
        var en = java.util.ResourceBundle.getBundle("messages", java.util.Locale.ENGLISH);
        var ru = java.util.ResourceBundle.getBundle("messages", new java.util.Locale("ru"));

        java.util.Set<String> missingEn = new java.util.HashSet<>();
        java.util.Set<String> missingRu = new java.util.HashSet<>();

        for (AppCodeMessageKey key : AppCodeMessageKey.values()) {
            String msgKey = key.getMessageKey();
            if (msgKey == null || msgKey.isBlank()) {
                continue;
            }
            if (!en.containsKey(msgKey)) {
                missingEn.add(msgKey);
            }
            if (!ru.containsKey(msgKey)) {
                missingRu.add(msgKey);
            }
        }

        assertTrue(missingEn.isEmpty(), "Missing EN message keys: " + missingEn);
        assertTrue(missingRu.isEmpty(), "Missing RU message keys: " + missingRu);
    }


    private GitRepo createRepo(String url, String token, GitRepoType type, boolean enabled) {
        GitRepo repo = new GitRepo();
        repo.setUrl(url);
        repo.setToken(token);
        repo.setType(type);
        repo.setEnabled(enabled);
        return gitRepository.save(repo);
    }

    @Test
    void gitPost_RepositorySuccess() {
        try {
            GitRepoDto dto = createGitRepoDto(null);
            
            // Mock token validation
            when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
            
            MvcResult result = mockMvc.perform(post("/git")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(dto)))
                    .andExpect(status().isOk())
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();

            GitRepoDto savedEntity = objectMapper.readValue(responseBody, GitRepoDto.class);

            assertNotNull(savedEntity);
            assertNotNull(savedEntity.getId());
            assertEquals(dto.getToken(), savedEntity.getToken());
            assertEquals(dto.getUrl(), savedEntity.getUrl());
            assertEquals(dto.getType(), savedEntity.getType());
            assertTrue(gitRepository.findById(savedEntity.getId()).isPresent());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void gitPost_InvalidUrl_ShouldReturn400() throws Exception {
        GitRepoDto dto = GitRepoDto.builder()
                .url("invalid-url")
                .token("testToken")
                .type(GitRepoDto.TypeEnum.CODE)
                .build();

        // Mock token validation to return false for invalid URL
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(false);

        MvcResult result = mockMvc.perform(post("/git")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest())
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).contains("code");
        assertThat(responseBody).contains("50018"); // ERROR_INVALID_GIT_TOKEN code

        assertTrue(gitRepository.findAll().isEmpty());
    }

    @Test
    void gitPost_DuplicateUrl_ShouldReturn400() throws Exception {
        // Mock token validation
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        
        // Create first repository
        GitRepoDto firstDto = GitRepoDto.builder()
                .url("http://gitlab-common.ru-central1.internal/axenapi/test-repo")
                .token("testToken1")
                .type(GitRepoDto.TypeEnum.CODE)
                .build();

        mockMvc.perform(post("/git")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(firstDto)))
                .andExpect(status().isOk());

        // Try to create second repository with the same URL
        GitRepoDto secondDto = GitRepoDto.builder()
                .url("http://gitlab-common.ru-central1.internal/axenapi/test-repo")
                .token("testToken2")
                .type(GitRepoDto.TypeEnum.CODE)
                .build();

        MvcResult result = mockMvc.perform(post("/git")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(secondDto)))
                .andExpect(status().isBadRequest())
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).contains("Repository with this URL already exists");

        // Verify only one repository was created
        assertEquals(1, gitRepository.findAll().size());
    }

    @Test
    void gitPost_DuplicateUrlWithDotGit_ShouldReturn400() throws Exception {
        // Mock token validation
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        
        // Create first repository with .git suffix
        GitRepoDto firstDto = GitRepoDto.builder()
                .url("http://gitlab-common.ru-central1.internal/axenapi/test-repo.git")
                .token("testToken1")
                .type(GitRepoDto.TypeEnum.CODE)
                .build();

        mockMvc.perform(post("/git")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(firstDto)))
                .andExpect(status().isOk());

        // Try to create second repository with the same URL without .git suffix
        // Should fail because .git is removed during normalization
        GitRepoDto secondDto = GitRepoDto.builder()
                .url("http://gitlab-common.ru-central1.internal/axenapi/test-repo")
                .token("testToken2")
                .type(GitRepoDto.TypeEnum.CODE)
                .build();

        MvcResult result = mockMvc.perform(post("/git")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(secondDto)))
                .andExpect(status().isBadRequest())
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        assertThat(responseBody).contains("Repository with this URL already exists");

        // Verify only one repository was created
        assertEquals(1, gitRepository.findAll().size());
    }

    @Test
    void gitIdGet_RepositoryByIdSuccess() {
        try {
            GitRepo entity = createGitRepo();

            MvcResult result = mockMvc.perform(get("/git/{id}", entity.getId())
                            .contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk())
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            GitRepoDto returnedRepo = objectMapper.readValue(responseBody, GitRepoDto.class);

            assertNotNull(returnedRepo);
            assertEquals(entity.getId(), returnedRepo.getId());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void gitIdPut_RepositoryByIdSuccess() {
        try {
            GitRepo entity = createGitRepo();
            String id = entity.getId();
            GitRepoDto dto = createGitRepoDto(id);

            MvcResult result = mockMvc.perform(put("/git/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(dto)))
                    .andExpect(status().isOk())
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            GitRepoDto updatedEntity = objectMapper.readValue(responseBody, GitRepoDto.class);

            assertNotNull(updatedEntity);
            assertEquals(entity.getId(), updatedEntity.getId());
            assertEquals(dto.getToken(), updatedEntity.getToken());
            assertEquals(dto.getUrl(), updatedEntity.getUrl());

            GitRepo savedEntity = gitRepository.findById(entity.getId()).orElse(null);
            assertNotNull(savedEntity);
            assertEquals(dto.getToken(), savedEntity.getToken());
            assertEquals(dto.getUrl(), savedEntity.getUrl());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void gitIdDelete_RepositoryByIdSuccess() {
        try {
            GitRepo entity = createGitRepo();

            String id = entity.getId();
            assertTrue(gitRepository.findById(id).isPresent());

            mockMvc.perform(delete("/git/{id}", id)
                            .contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk());

            assertFalse(gitRepository.findById(entity.getId()).isPresent());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void gitGet_RepositorySuccess() throws Exception {
        // given
        // создаем 3 активных репозитория, столько и ожидаем в конце
        createGitRepo();
        createGitRepo();
        createGitRepo();
        createGitRepo(false);

        // when
        MvcResult result = mockMvc.perform(get("/git")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        List<GitRepoDto> entities = objectMapper.readValue(responseBody, new TypeReference<>() {});

        // then
        assertNotNull(entities);
        assertEquals(4, entities.size());
    }

    @Test
    void shouldSuccessfullyEnableGitRepository() throws Exception {
        // given
        final var git = createGitRepo(false);
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);

        // when
        mockMvc.perform(patch("/git/{id}/enabled/{enabled}", git.getId(), true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // then
        // проверим предыдущее состояние
        assertFalse(git.getEnabled());

        var optRep = gitRepository.findById(git.getId());
        assertTrue(optRep.isPresent());
        assertTrue(optRep.get().getEnabled());
    }

    @Test
    void shouldFailEnableGitRepositoryBecauseNotFound() throws Exception {
        // given
        final var badId = UUID.randomUUID().toString();
        final var git = createGitRepo(false);
        final var expectedMessage = messageHelper.getMessage(
                RESP_UNEXPECTED_ERROR.getMessageKey(),
                messageHelper.getMessage("axenapi.error.git.not-found", badId)
        );

        // when
        var result = mockMvc.perform(patch("/git/{id}/enabled/{enabled}", badId, true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andReturn();

        // then
        BaseResponse response = new ObjectMapper()
                .readerFor(BaseResponse.class)
                .readValue(result.getResponse().getContentAsString());

        assertEquals(WARN_GIT_REPOSITORY_NOT_FOUND.getCode(), response.getCode());
        assertEquals(expectedMessage, response.getMessage());

        // проверим предыдущее состояние
        assertFalse(git.getEnabled());

        var optRep = gitRepository.findById(git.getId());
        assertTrue(optRep.isPresent());
        assertFalse(optRep.get().getEnabled());
    }

    @Test
    void shouldEnableRepository_CloneWhenNotMatchingAndPersistLocalPath() throws Exception {
        // given
        when(documentationStatusService.getDocumentationStatus()).thenReturn("OK");
        GitRepo repo = createGitRepo(false);
        String path = "/tmp/docrepo";
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(false);
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
        doNothing().when(localGitRepositoryService).deleteLocalRepository();
        when(gitCommandService.cloneProject()).thenReturn(path);

        // when
        MvcResult result = mockMvc.perform(patch("/git/{id}/enabled/{enabled}", repo.getId(), true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();

        // then
        String responseBody = result.getResponse().getContentAsString();
        GitRepoDto returned = objectMapper.readValue(responseBody, GitRepoDto.class);
        assertTrue(returned.getEnabled());
        assertEquals(path, returned.getLocalPath());

        GitRepo saved = gitRepository.findById(repo.getId()).orElseThrow();
        assertTrue(saved.getEnabled());
        assertEquals(path, saved.getLocalPath());

        verify(gitCommandService, times(1)).cloneProject();
        verify(gitCommandService, never()).updateRepository();
    }

    @Test
    void shouldEnableRepository_UpdateWhenMatching() throws Exception {
        // given
        when(documentationStatusService.getDocumentationStatus()).thenReturn("OK");
        GitRepo repo = createGitRepo(false);
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(true);

        // when
        mockMvc.perform(patch("/git/{id}/enabled/{enabled}", repo.getId(), true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // then
        verify(gitCommandService, times(1)).updateRepository();
        verify(gitCommandService, never()).cloneProject();
        assertTrue(gitRepository.findById(repo.getId()).orElseThrow().getEnabled());
    }

    @Test
    void shouldReturn409OnRebaseConflict() throws Exception {
        // given
        when(documentationStatusService.getDocumentationStatus()).thenReturn("OK");
        GitRepo repo = createGitRepo(false);
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(true);
        doThrow(new GitRebaseException("Rebase conflicts detected")).when(gitCommandService).updateRepository();

        // when
        MvcResult result = mockMvc.perform(patch("/git/{id}/enabled/{enabled}", repo.getId(), true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isConflict())
                .andReturn();

        // then
        BaseResponse resp = objectMapper.readValue(result.getResponse().getContentAsString(), BaseResponse.class);
        assertEquals(RESP_ERROR_UPDATE_REPOSITORY.getCode(), resp.getCode());
        assertEquals("Rebase conflicts detected", resp.getMessage());
    }

    @Test
    void shouldReturn500OnSwitchingError() throws Exception {
        // given
        when(documentationStatusService.getDocumentationStatus()).thenReturn("OK");
        GitRepo repo = createGitRepo(false);
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(true);
        doThrow(new RuntimeException("boom")).when(gitCommandService).updateRepository();
        when(messageHelper.getMessage(RESP_ERROR_UPDATE_REPOSITORY.getMessageKey(), "boom"))
                .thenReturn("Update failed: boom");

        // when
        MvcResult result = mockMvc.perform(patch("/git/{id}/enabled/{enabled}", repo.getId(), true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andReturn();

        // then
        BaseResponse resp = objectMapper.readValue(result.getResponse().getContentAsString(), BaseResponse.class);
        assertEquals(RESP_ERROR_UPDATE_REPOSITORY.getCode(), resp.getCode());
        assertEquals("Update failed: boom", resp.getMessage());
    }

    @Test
    void shouldAutoDeactivatePreviousActiveRepositoryOnEnable() throws Exception {
        // given
        when(documentationStatusService.getDocumentationStatus()).thenReturn("OK");
        GitRepo active = createRepo("url1", "token1", GitRepoType.CODE, true);
        GitRepo target = createRepo("url2", "token2", GitRepoType.CODE, false);
        when(localGitRepositoryService.validateToken(anyString(), anyString())).thenReturn(true);
        when(localGitRepositoryService.isActiveRepositoryClonedAndMatches()).thenReturn(true);

        // when
        mockMvc.perform(patch("/git/{id}/enabled/{enabled}", target.getId(), true)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // then
        assertFalse(gitRepository.findById(active.getId()).orElseThrow().getEnabled());
        assertTrue(gitRepository.findById(target.getId()).orElseThrow().getEnabled());
    }

    //////////////////////////////////////////--- gitCheckoutNameGet ---/////////////////////////////////////////

    @Test
    void checkoutNameGet_success() throws Exception {
        doNothing().when(gitCommandServiceProvider).checkoutBranch("feature");
        when(messageHelper.getMessage("axenapi.info.branch.switched", "feature"))
                .thenReturn("Switched to branch feature");

        mockMvc.perform(get("/git/checkout/feature")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Switched to branch feature"));
    }

    @Test
    void checkoutNameGet_notFound() throws Exception {
        BranchNotFoundException exception = new BranchNotFoundException("unknown");
        doThrow(new BranchNotFoundException("unknown"))
                .when(gitCommandServiceProvider).checkoutBranch("unknown");
        when(messageHelper.getMessage(BRANCH_ERROR_NOT_FOUND.getMessageKey(), exception.getMessage()))
                .thenReturn("Branch not found");

        mockMvc.perform(get("/git/checkout/unknown")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Branch not found"));
    }

    @Test
    void checkoutNameGet_internalError() throws Exception {
        doThrow(new GitBranchesException("boom", ERROR_BRANCH_INTERNAL))
                .when(gitCommandServiceProvider).checkoutBranch("feature");
        when(messageHelper.getMessage(eq("axenapi.resp.error.branches.internal")))
                .thenReturn("Internal error");

        mockMvc.perform(get("/git/checkout/feature")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal error"));
    }

    @Test
    void checkoutNameGet_branchNotFound() throws Exception {
        BranchNotFoundException exception = new BranchNotFoundException("feature");
        doThrow(new BranchNotFoundException("feature"))
                .when(gitCommandServiceProvider).checkoutBranch("feature");

        when(messageHelper.getMessage(BRANCH_ERROR_NOT_FOUND.getMessageKey(), exception.getMessage()))
                .thenReturn("Branch not found");

        mockMvc.perform(get("/git/checkout/feature")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Branch not found"));
    }

    //////////////////////////////////////////--- gitCheckoutNameCreateGet ---/////////////////////////////////////////

    @Test
    void checkoutNameCreateGet_success() throws Exception {
        doNothing().when(gitCommandService).createAndCheckoutBranch("newBranch");
        when(messageHelper.getMessage("axenapi.info.branch.created_and_switched", "newBranch"))
                .thenReturn("Created and switched to branch newBranch");

        mockMvc.perform(get("/git/checkout/newBranch/create")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Created and switched to branch newBranch"));
    }

    @Test
    void checkoutNameCreateGet_alreadyExists() throws Exception {
        BranchAlreadyExistsException exception = new BranchAlreadyExistsException("main");
        doThrow(new BranchAlreadyExistsException("main"))
                .when(gitCommandService).createAndCheckoutBranch("main");
        when(messageHelper.getMessage(BRANCH_ERROR_ALREADY_EXISTS.getMessageKey(), exception.getMessage()))
                .thenReturn("Branch already exists");

        mockMvc.perform(get("/git/checkout/main/create")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(BRANCH_ERROR_ALREADY_EXISTS.getCode()))
                .andExpect(jsonPath("$.message").value("Branch already exists"));
    }

    @Test
    void checkoutNameCreateGet_internalError() throws Exception {
        doThrow(new GitBranchesException("fail", ERROR_BRANCH_INTERNAL))
                .when(gitCommandService).createAndCheckoutBranch("bugfix");
        when(messageHelper.getMessage(eq("axenapi.resp.error.branches.internal")))
                .thenReturn("Internal error");

        mockMvc.perform(get("/git/checkout/bugfix/create")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(ERROR_BRANCH_INTERNAL.getCode()))
                .andExpect(jsonPath("$.message").value("Internal error"));
    }

    @Test
    void checkoutNameCreateGet_branchAlreadyExists() throws Exception {
        BranchAlreadyExistsException exception = new BranchAlreadyExistsException("main");
        doThrow(new BranchAlreadyExistsException("main"))
                .when(gitCommandService).createAndCheckoutBranch("main");

        when(messageHelper.getMessage(BRANCH_ERROR_ALREADY_EXISTS.getMessageKey(), exception.getMessage()))
                .thenReturn("Branch already exists");

        mockMvc.perform(get("/git/checkout/main/create")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Branch already exists"));
    }

    //////////////////////////////////////////--- cloneDocumentationPost ---/////////////////////////////////////////

    @Test
    void testCloneDocumentation_RepositoryNotFound() throws Exception {
        CloneRepositoryNotFoundException exception = new CloneRepositoryNotFoundException("");
        doThrow(exception).when(gitCommandService).cloneProject();

        when(messageHelper.getMessage(exception.getMessage()))
                .thenReturn("Error cloning repository for documentation: Repository not found");

        mockMvc.perform(post("/cloneDocumentation")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(RESP_ERROR_CLONE_DOC_REP.getCode()))
                .andExpect(jsonPath("$.message")
                        .value("Error cloning repository for documentation: Repository not found"));
    }

    @Test
    void testCloneDocumentation_BranchNotFound() throws Exception {
        CloneBranchNotFoundException exception = new CloneBranchNotFoundException("");
        doThrow(exception).when(gitCommandService).cloneProject();

        when(messageHelper.getMessage(exception.getMessage()))
                .thenReturn("Branch main not found");

        mockMvc.perform(post("/cloneDocumentation")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(BRANCHES_ERROR_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message")
                        .value("Branch main not found"));
    }


    @Test
    void testCloneDocumentation_InternalError() throws Exception {
        doThrow(new GitCloneException("Git error"))
                .when(gitCommandService).cloneProject();

        when(messageHelper.getMessage(ERROR_CLONE_DOC_INTERNAL.getMessageKey()))
                .thenReturn("Internal error");

        mockMvc.perform(post("/cloneDocumentation")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(ERROR_CLONE_DOC_INTERNAL.getCode()))
                .andExpect(jsonPath("$.message").value("Internal error"));
    }

    @Test
    void testCloneDocumentation_Success() throws Exception {
        when(gitCommandService.cloneProject()).thenReturn("/repo/path");
        when(messageHelper.getMessage("axenapi.info.clone.doc.success", "/repo/path"))
                .thenReturn("Clone successful");

        mockMvc.perform(post("/cloneDocumentation")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().string("/repo/path"));
    }

    private GitRepo makeDocRepo(String id, String url) {
        return GitRepo.builder()
                .id(id)
                .url(url)
                .type(GitRepoType.DOCUMENTATION)
                .enabled(true)
                .build();
    }

    @Test
    void documentationGitInfoGet_repoNotFound_returns404() throws Exception {
        when(gitCommandService.getRepositoryInfo(anyString()))
                .thenThrow(new NotFoundException(AppCodeMessageKey.REPOSITORY_NOT_FOUND));

        when(messageHelper.getMessage(eq(AppCodeMessageKey.REPOSITORY_NOT_FOUND.getMessageKey()),
                Mockito.<Object[]>any()))
                .thenReturn("Active repository not found");

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.REPOSITORY_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value("Active repository not found"));
    }

    @Test
    void documentationGitInfoGet_noLocalRepository_success() throws Exception {
        String repoId = UUID.randomUUID().toString();
        GitRepo repo = makeDocRepo(repoId, "http://gitlab.example.com/group/axenapi.git");

        when(gitCommandService.getRepositoryInfo(anyString()))
                .thenReturn(
                        GitRepositoryInfo.builder()
                                .repositoryName("axenapi")
                                .repositoryId(UUID.fromString(repoId))
                                .hasLocalRepository(false)
                                .hasUncommittedChanges(false)
                                .hasUnsavedFileChanges(false)
                                .unsavedFiles(List.of())
                                .branches(List.of())
                                .build()
                );

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/README.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryName").value("axenapi"))
                .andExpect(jsonPath("$.repositoryId").value(repoId))
                .andExpect(jsonPath("$.hasLocalRepository").value(false))
                .andExpect(jsonPath("$.hasUncommittedChanges").value(false))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").value(false))
                .andExpect(jsonPath("$.unsavedFiles", hasSize(0)))
                .andExpect(jsonPath("$.branches", hasSize(0)));
    }

    @Test
    void documentationGitInfoGet_localRepository_withChangesAndFileMatch_success() throws Exception {
        String repoId = UUID.randomUUID().toString();
        GitRepo repo = makeDocRepo(repoId, "https://example.com/group/axenapi");

        // Мокируем GitRepositoryInfo с изменениями
        GitRepositoryInfo info = GitRepositoryInfo.builder()
                .repositoryName("axenapi")
                .repositoryId(UUID.fromString(repoId))
                .hasLocalRepository(true)
                .hasUncommittedChanges(true)
                .hasUnsavedFileChanges(true)
                .unsavedFiles(List.of("docs/README.md"))
                .branches(List.of(
                        new BranchInfo("feature/foo", true, BranchInfo.RemoteStatusEnum.PUBLISHED,
                                BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-09T10:45:21Z"),
                        new BranchInfo("feature/bar", false, BranchInfo.RemoteStatusEnum.LOCAL,
                                BranchInfo.BaseStatusEnum.OUTDATED, null)
                ))
                .build();

        when(gitCommandService.getRepositoryInfo(anyString())).thenReturn(info);

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/README.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryName").value("axenapi"))
                .andExpect(jsonPath("$.repositoryId").value(repoId))
                .andExpect(jsonPath("$.hasLocalRepository").value(true))
                .andExpect(jsonPath("$.hasUncommittedChanges").value(true))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").value(true))
                .andExpect(jsonPath("$.unsavedFiles", hasItem("docs/README.md")))
                .andExpect(jsonPath("$.branches", hasSize(2)))
                .andExpect(jsonPath("$.branches[?(@.name=='feature/foo')].remoteStatus").value(hasItem("PUBLISHED")))
                .andExpect(jsonPath("$.branches[?(@.name=='feature/bar')].remoteStatus").value(hasItem("LOCAL")));
    }

    @Test
    void documentationGitInfoGet_internalError_returns500() throws Exception {
        when(gitCommandService.getRepositoryInfo(anyString()))
                .thenThrow(new RuntimeException("boom"));

        when(messageHelper.getMessage(eq(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getMessageKey()),
                Mockito.<Object[]>any()))
                .thenReturn("Internal error");

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/README.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getCode()))
                .andExpect(jsonPath("$.message").value("Internal error"));
    }

    // ========== Дополнительные интеграционные тесты для полного покрытия HTTP API ==========

    @Test
    void documentationGitInfoGet_filePathNull_success() throws Exception {
        // ITC-1.3: Успешный ответ без параметра filePath
        String repoId = UUID.randomUUID().toString();
        GitRepositoryInfo info = GitRepositoryInfo.builder()
                .repositoryName("axenapi")
                .repositoryId(UUID.fromString(repoId))
                .hasLocalRepository(false)
                .hasUncommittedChanges(false)
                .hasUnsavedFileChanges(null) // null когда filePath не указан
                .unsavedFiles(List.of())
                .branches(List.of())
                .isSync(false)
                .build();

        when(gitCommandService.getRepositoryInfo(isNull())).thenReturn(info);

        mockMvc.perform(get("/documentation/git/info")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryName").value("axenapi"))
                .andExpect(jsonPath("$.repositoryId").value(repoId))
                .andExpect(jsonPath("$.hasLocalRepository").value(false))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").isEmpty()); // null в JSON отсутствует или null
    }

    @Test
    void documentationGitInfoGet_localRepository_noChanges_success() throws Exception {
        // ITC-1.2: Успешный ответ с локальным репозиторием без изменений
        String repoId = UUID.randomUUID().toString();
        GitRepositoryInfo info = GitRepositoryInfo.builder()
                .repositoryName("axenapi")
                .repositoryId(UUID.fromString(repoId))
                .hasLocalRepository(true)
                .localRepositoryPath("/path/to/repo")
                .hasUncommittedChanges(false)
                .hasUnsavedFileChanges(false)
                .unsavedFiles(List.of())
                .branches(List.of(
                        new BranchInfo("main", true, BranchInfo.RemoteStatusEnum.PUBLISHED,
                                BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-09T10:45:21Z")
                ))
                .isSync(true)
                .build();

        when(gitCommandService.getRepositoryInfo(anyString())).thenReturn(info);

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/file.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLocalRepository").value(true))
                .andExpect(jsonPath("$.localRepositoryPath").value("/path/to/repo"))
                .andExpect(jsonPath("$.hasUncommittedChanges").value(false))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").value(false))
                .andExpect(jsonPath("$.branches", hasSize(1)))
                .andExpect(jsonPath("$.isSync").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void documentationGitInfoGet_filePathBlank_success(String filePath) throws Exception {
        // ITC-3.1, ITC-3.2: Валидация пустого/пробельного параметра filePath
        String repoId = UUID.randomUUID().toString();
        GitRepositoryInfo info = GitRepositoryInfo.builder()
                .repositoryName("axenapi")
                .repositoryId(UUID.fromString(repoId))
                .hasLocalRepository(false)
                .hasUncommittedChanges(false)
                .hasUnsavedFileChanges(null) // null когда filePath blank
                .unsavedFiles(List.of())
                .branches(List.of())
                .isSync(false)
                .build();

        when(gitCommandService.getRepositoryInfo(anyString())).thenReturn(info);

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", filePath)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryName").value("axenapi"))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").isEmpty()); // null для blank filePath
    }

    @Test
    void documentationGitInfoGet_filePathNotMatchingChanges_success() throws Exception {
        // ITC-1.2: filePath не совпадает с измененными файлами
        String repoId = UUID.randomUUID().toString();
        GitRepositoryInfo info = GitRepositoryInfo.builder()
                .repositoryName("axenapi")
                .repositoryId(UUID.fromString(repoId))
                .hasLocalRepository(true)
                .hasUncommittedChanges(true)
                .hasUnsavedFileChanges(false) // filePath не в списке изменений
                .unsavedFiles(List.of("other-file.txt"))
                .branches(List.of())
                .isSync(true)
                .build();

        when(gitCommandService.getRepositoryInfo(anyString())).thenReturn(info);

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/file.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasUncommittedChanges").value(true))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").value(false))
                .andExpect(jsonPath("$.unsavedFiles", hasItem("other-file.txt")))
                .andExpect(jsonPath("$.unsavedFiles", not(hasItem("docs/file.md"))));
    }

    @ParameterizedTest
    @MethodSource("exceptionTypesProvider")
    void documentationGitInfoGet_exceptions_returns500(Exception exception) throws Exception {
        // ITC-2.2: Различные типы исключений возвращают 500
        when(gitCommandService.getRepositoryInfo(anyString())).thenThrow(exception);
        when(messageHelper.getMessage(eq(RESP_UNEXPECTED_ERROR.getMessageKey()), Mockito.<Object[]>any()))
                .thenReturn("Internal error");

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/file.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(RESP_UNEXPECTED_ERROR.getCode()))
                .andExpect(jsonPath("$.message").value("Internal error"));
    }

    static Stream<Arguments> exceptionTypesProvider() {
        return Stream.of(
                Arguments.of(new RuntimeException("Test error")),
                Arguments.of(new pro.axenix_innovation.axenapi.web.exception.git.GitException(
                        "Git error", RESP_UNEXPECTED_ERROR, org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR))
        );
    }

    @Test
    void documentationGitInfoGet_jsonStructure_allFieldsPresent() throws Exception {
        // ITC-4.1: Проверка всех полей GitRepositoryInfo в JSON-ответе
        String repoId = UUID.randomUUID().toString();
        GitRepositoryInfo info = GitRepositoryInfo.builder()
                .repositoryName("test-repo")
                .repositoryId(UUID.fromString(repoId))
                .hasLocalRepository(true)
                .localRepositoryPath("/path/to/repo")
                .hasUncommittedChanges(true)
                .hasUnsavedFileChanges(true)
                .unsavedFiles(List.of("file1.txt", "file2.txt"))
                .branches(List.of(
                        new BranchInfo("main", true, BranchInfo.RemoteStatusEnum.PUBLISHED,
                                BranchInfo.BaseStatusEnum.ACTUAL, "2025-09-09T10:45:21Z"),
                        new BranchInfo("feature", false, BranchInfo.RemoteStatusEnum.LOCAL,
                                BranchInfo.BaseStatusEnum.OUTDATED, null)
                ))
                .isSync(true)
                .build();

        when(gitCommandService.getRepositoryInfo(anyString())).thenReturn(info);

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "file1.txt")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                // Проверка всех обязательных полей
                .andExpect(jsonPath("$.repositoryName").exists())
                .andExpect(jsonPath("$.repositoryName").isString())
                .andExpect(jsonPath("$.repositoryId").exists())
                .andExpect(jsonPath("$.repositoryId").isString())
                .andExpect(jsonPath("$.hasLocalRepository").exists())
                .andExpect(jsonPath("$.hasLocalRepository").isBoolean())
                .andExpect(jsonPath("$.localRepositoryPath").exists())
                .andExpect(jsonPath("$.localRepositoryPath").isString())
                .andExpect(jsonPath("$.hasUncommittedChanges").exists())
                .andExpect(jsonPath("$.hasUncommittedChanges").isBoolean())
                .andExpect(jsonPath("$.hasUnsavedFileChanges").exists())
                .andExpect(jsonPath("$.hasUnsavedFileChanges").isBoolean())
                .andExpect(jsonPath("$.unsavedFiles").exists())
                .andExpect(jsonPath("$.unsavedFiles").isArray())
                .andExpect(jsonPath("$.branches").exists())
                .andExpect(jsonPath("$.branches").isArray())
                .andExpect(jsonPath("$.isSync").exists())
                .andExpect(jsonPath("$.isSync").isBoolean())
                // Проверка значений
                .andExpect(jsonPath("$.repositoryName").value("test-repo"))
                .andExpect(jsonPath("$.repositoryId").value(repoId))
                .andExpect(jsonPath("$.hasLocalRepository").value(true))
                .andExpect(jsonPath("$.localRepositoryPath").value("/path/to/repo"))
                .andExpect(jsonPath("$.hasUncommittedChanges").value(true))
                .andExpect(jsonPath("$.hasUnsavedFileChanges").value(true))
                .andExpect(jsonPath("$.unsavedFiles", hasSize(2)))
                .andExpect(jsonPath("$.branches", hasSize(2)))
                .andExpect(jsonPath("$.isSync").value(true));
    }

    @Test
    void documentationGitInfoGet_errorResponse_jsonStructure() throws Exception {
        // ITC-4.2: Проверка структуры BaseResponse при ошибках
        when(gitCommandService.getRepositoryInfo(anyString()))
                .thenThrow(new NotFoundException(REPOSITORY_NOT_FOUND));
        when(messageHelper.getMessage(eq(REPOSITORY_NOT_FOUND.getMessageKey()), Mockito.<Object[]>any()))
                .thenReturn("Repository not found");

        mockMvc.perform(get("/documentation/git/info")
                        .param("filePath", "docs/file.md")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                // Проверка структуры BaseResponse
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.code").isNumber())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.code").value(REPOSITORY_NOT_FOUND.getCode()))
                .andExpect(jsonPath("$.message").value("Repository not found"));
    }

    private String buildRequestJson(String repository, ImportEventGraphFromRepoPostRequest.AuthTypeEnum authType,
                                    String token, String username, String password) throws Exception {
        ImportEventGraphFromRepoPostRequest req = new ImportEventGraphFromRepoPostRequest();
        req.setRepository(repository);
        req.setAuthType(authType);
        req.setToken(token);
        req.setUsername(username);
        req.setPassword(password);
        return objectMapper.writeValueAsString(req);
    }


    @Test
    void importSuccess_withBodyToken_returns200() throws Exception {
        // Arrange
        String repo = "https://git.example.com/group/project.git";
        String bodyToken = "ghp_bodyToken";

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("GraphFromBodyToken");
        when(eventGraphFromRepoService.importEventGraphFromRepo(eq(repo), eq(ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN),
                eq(bodyToken), isNull(), isNull())).thenReturn(graph);

        String json = buildRequestJson(repo, ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN, bodyToken, null, null);

        // Act + Assert
        mockMvc.perform(post("/importEventGraphFromRepo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("GraphFromBodyToken")));
    }

    @Test
    void import_withBasicAuth_returns200() throws Exception {
        // Arrange
        String repo = "https://git.example.com/group/project.git";
        String username = "user";
        String password = "pass";

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("GraphBasic");
        when(eventGraphFromRepoService.importEventGraphFromRepo(eq(repo), eq(ImportEventGraphFromRepoPostRequest.AuthTypeEnum.BASIC),
                isNull(), eq(username), eq(password))).thenReturn(graph);

        String json = buildRequestJson(repo, ImportEventGraphFromRepoPostRequest.AuthTypeEnum.BASIC, null, username, password);

        mockMvc.perform(post("/importEventGraphFromRepo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("GraphBasic")));
    }

    @Test
    void import_authFailed_returns400() throws Exception {
        // Arrange
        String repo = "https://git.example.com/group/project.git";
        String headerToken = "ghp_headerToken";
        when(eventGraphFromRepoService.importEventGraphFromRepo(anyString(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("bad credentials"));

        String json = buildRequestJson(repo, ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN, null, null, null);

        // Act + Assert
        mockMvc.perform(post("/importEventGraphFromRepo")
                        .header("Authorization", "Bearer " + headerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status", is("ERROR")))
                .andExpect(jsonPath("$.code", is(400)))
                .andExpect(jsonPath("$.message", containsString("Authorization failed: bad credentials")));
    }

    @Test
    void import_invalidRepoFormat_folderMissing_returns400() throws Exception {
        // Arrange
        String repo = "https://git.example.com/group/project.git";
        when(eventGraphFromRepoService.importEventGraphFromRepo(anyString(), any(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("invalid_repo_format: _eventgraph folder not found"));

        String json = buildRequestJson(repo, ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN, "token", null, null);

        mockMvc.perform(post("/importEventGraphFromRepo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is("ERROR")))
                .andExpect(jsonPath("$.code", is(400)))
                .andExpect(jsonPath("$.message", is("invalid_repo_format: _eventgraph folder not found")));
    }

    @Test
    void import_invalidRepoFormat_fileMissing_returns400() throws Exception {
        // Arrange
        String repo = "https://git.example.com/group/project.git";
        when(eventGraphFromRepoService.importEventGraphFromRepo(anyString(), any(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("invalid_repo_format: _eventgraph/eventgraph.json not found"));

        String json = buildRequestJson(repo, ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN, "token", null, null);

        mockMvc.perform(post("/importEventGraphFromRepo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status", is("ERROR")))
                .andExpect(jsonPath("$.code", is(400)))
                .andExpect(jsonPath("$.message", is("invalid_repo_format: _eventgraph/eventgraph.json not found")));
    }

    @Test
    void import_internalError_returns500() throws Exception {
        // Arrange
        String repo = "https://git.example.com/group/project.git";
        when(eventGraphFromRepoService.importEventGraphFromRepo(anyString(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("unexpected failure"));

        String json = buildRequestJson(repo, ImportEventGraphFromRepoPostRequest.AuthTypeEnum.TOKEN, "token", null, null);

        mockMvc.perform(post("/importEventGraphFromRepo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status", is("ERROR")))
                .andExpect(jsonPath("$.code", is(500)))
                .andExpect(jsonPath("$.message", containsString("Internal import error: unexpected failure")));
    }
}
