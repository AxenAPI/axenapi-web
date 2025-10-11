package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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
import pro.axenix_innovation.axenapi.web.exception.*;
import pro.axenix_innovation.axenapi.web.exception.git.*;
import pro.axenix_innovation.axenapi.web.model.BaseResponse;
import pro.axenix_innovation.axenapi.web.model.BranchInfo;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;
import pro.axenix_innovation.axenapi.web.model.SaveMarkdownPost201Response;
import pro.axenix_innovation.axenapi.web.repository.GitRepository;
import pro.axenix_innovation.axenapi.web.service.MarkdownService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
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

import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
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
    private LocalGitRepositoryService gitBranchService;

    @MockitoBean
    private GitCommandService gitCommandService;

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
                .url("testUrl")
                .token("testToken")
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

    //////////////////////////////////////////--- gitCheckoutNameGet ---/////////////////////////////////////////

    @Test
    void checkoutNameGet_success() throws Exception {
        doNothing().when(gitCommandService).checkoutBranch("feature");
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
                .when(gitCommandService).checkoutBranch("unknown");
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
                .when(gitCommandService).checkoutBranch("feature");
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
                .when(gitCommandService).checkoutBranch("feature");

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
}
