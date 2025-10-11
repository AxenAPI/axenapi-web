package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.model.CreateDocumentPageRequest;
import pro.axenix_innovation.axenapi.web.model.DocumentPageKind;
import pro.axenix_innovation.axenapi.web.service.DocumentationService;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;

import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class AxenAPIDocumentationCreatePageMockMvcTest {

    private static Path TEST_REPO_ROOT;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private GitRepositoryService gitRepositoryService;

    @MockitoBean
    private LocalGitRepositoryService localGitRepositoryService;

    @Autowired
    private DocumentationService documentationService;

    private String buildCreatePageJson(String target, String name, DocumentPageKind kind) throws Exception {
        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory(target);
        req.setPageName(name);
        req.setKind(kind);
        return objectMapper.writeValueAsString(req);
    }

    @Test
    void createPage_shouldReturn400_whenRepositoryNotFound() throws Exception {
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(null);

        String json = buildCreatePageJson("documentation/article/section1", "Test Page", DocumentPageKind.MARKDOWN);

        mockMvc.perform(post("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.REPOSITORY_NOT_FOUND.getCode()));
    }

    @Test
    void createPage_shouldReturn201_andCreateFiles() throws Exception {
        // set a safe test repository root under build/
        TEST_REPO_ROOT = Paths.get("build/test-docs-repo").toAbsolutePath().normalize();
        Files.createDirectories(TEST_REPO_ROOT);
        // inject test baseDir into service
        var field = DocumentationService.class.getDeclaredField("baseDir");
        field.setAccessible(true);
        field.set(documentationService, TEST_REPO_ROOT);

        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(
                GitRepo.builder()
                        .id(UUID.randomUUID().toString())
                        .url("https://example.com/group/repo.git")
                        .enabled(true)
                        .type(GitRepoType.DOCUMENTATION)
                        .build()
        );
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);

        String target = "documentation/article/section1";
        String pageName = "TestPage";
        String json = buildCreatePageJson(target, pageName, DocumentPageKind.MARKDOWN);

        MvcResult result = mockMvc.perform(post("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.title").value(pageName))
                .andExpect(jsonPath("$.pagePath").exists())
                .andReturn();

        String relativePath = objectMapper.readTree(result.getResponse().getContentAsString())
                .get("pagePath").asText();

        Path pageFile = TEST_REPO_ROOT.resolve(relativePath);
        Path pageDir = pageFile.getParent();
        Path indexJson = pageDir.resolve("_index.json");

        // assert files are created
        org.assertj.core.api.Assertions.assertThat(Files.exists(pageFile)).as("page file exists").isTrue();
        org.assertj.core.api.Assertions.assertThat(Files.exists(indexJson)).as("index.json exists").isTrue();
    }

    @Test
    void createPage_shouldReturn400_whenRepositoryNotCloned() throws Exception {
        // repository configured and enabled
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(
                GitRepo.builder()
                        .id(UUID.randomUUID().toString())
                        .url("https://example.com/group/repo.git")
                        .enabled(true)
                        .type(GitRepoType.DOCUMENTATION)
                        .build()
        );
        // but not cloned locally
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

        String json = buildCreatePageJson("documentation/article/section1", "Test Page", DocumentPageKind.MARKDOWN);

        mockMvc.perform(post("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.REPOSITORY_NOT_CLONED.getCode()));
    }

    @AfterAll
    static void cleanupRepository() throws Exception {
        if (TEST_REPO_ROOT != null && Files.exists(TEST_REPO_ROOT)) {
            try (var walk = Files.walk(TEST_REPO_ROOT)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (Exception ignored) {}
                });
            }
        }
    }
}
