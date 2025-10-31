package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.model.CreateDocumentPageRequest;
import pro.axenix_innovation.axenapi.web.model.CreateDocumentPageResponse;
import pro.axenix_innovation.axenapi.web.model.DeleteDocumentPageRequest;
import pro.axenix_innovation.axenapi.web.model.DeleteDocumentPageResponse;
import pro.axenix_innovation.axenapi.web.model.DocumentPageKind;
import pro.axenix_innovation.axenapi.web.repository.DocPageGraphLinkRepository;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class LocalDocumentationProviderTest_AddDeletePages {

    @TempDir
    Path tempDir;

    private LocalDocumentationProvider localDocumentationProvider;
    private LocalGitRepositoryService localGitRepositoryService;
    private GitRepositoryService gitRepositoryService;
    private IndexJsonService indexJsonService;

    @BeforeEach
    void setup() throws Exception {
        localGitRepositoryService = mock(LocalGitRepositoryService.class);
        gitRepositoryService = mock(GitRepositoryService.class);

        GitRepo repo = new GitRepo();
        repo.setId(UUID.randomUUID().toString());
        repo.setEnabled(true);
        repo.setLocalPath(tempDir.toString());
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
        when(localGitRepositoryService.getRepositoryLocalPath()).thenReturn(tempDir.toString());

        indexJsonService = new IndexJsonService();
        indexJsonService.setBaseDir(tempDir);

        localDocumentationProvider = new LocalDocumentationProvider(
                localGitRepositoryService,
                gitRepositoryService,
                indexJsonService,
                mock(ApplicationEventPublisher.class),
                mock(DocPageGraphLinkRepository.class)
        );

        ObjectNode rootIndex = indexJsonService.newIndex(UUID.randomUUID().toString(), "root");
        indexJsonService.write(tempDir, rootIndex);
    }

    @Test
    void createPage_inNestedDir_acceptsLeadingSlashAndSetsOrder() throws Exception {
        Files.createDirectories(tempDir.resolve(".git"));

        String apiId = UUID.randomUUID().toString();
        String docsId = UUID.randomUUID().toString();
        String rootIndexJson = String.format(
                "{\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"docs\",\"dir_name\":\"docs\",\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"api\",\"dir_name\":\"api\",\"child_pages\":[]}" +
                        "]}" +
                        "]}",
                docsId, apiId
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        Path docsDir = tempDir.resolve("docs");
        Path apiDir = docsDir.resolve("api");
        Files.createDirectories(apiDir);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("/docs/api");
        req.setPageName("Новая страница");
        req.setKind(DocumentPageKind.MARKDOWN);

        CreateDocumentPageResponse resp = localDocumentationProvider.createPage(req);

        assertThat(resp.getRelativePath()).endsWith("docs/api/Новая страница/Новая страница.md");

        Path pageDir = apiDir.resolve("Новая страница");
        assertThat(Files.exists(pageDir.resolve("Новая страница.md"))).isTrue();

        ObjectNode apiIndex = indexJsonService.read(apiDir);
        assertThat(apiIndex.has("child_pages")).isTrue();
        assertThat(apiIndex.get("child_pages").size()).isEqualTo(1);

        ObjectNode child = (ObjectNode) apiIndex.get("child_pages").get(0);
        assertThat(child.has("order")).isTrue();
        assertThat(child.get("order").asInt()).isEqualTo(1);
    }
    @Test
    void createMultiplePages_inSameParent_incrementsOrder() throws Exception {
        // parent: guides
        Files.createDirectories(tempDir.resolve("guides"));
        indexJsonService.write(tempDir.resolve("guides"), indexJsonService.newIndex(UUID.randomUUID().toString(), "guides"));

        // First
        CreateDocumentPageRequest r1 = new CreateDocumentPageRequest();
        r1.setTargetDirectory("guides");
        r1.setPageName("Page1");
        r1.setKind(DocumentPageKind.MARKDOWN);
        localDocumentationProvider.createPage(r1);

        // Second
        CreateDocumentPageRequest r2 = new CreateDocumentPageRequest();
        r2.setTargetDirectory("guides");
        r2.setPageName("Page2");
        r2.setKind(DocumentPageKind.MARKDOWN);
        localDocumentationProvider.createPage(r2);

        ObjectNode parentIndex = indexJsonService.read(tempDir.resolve("guides"));
        assertThat(parentIndex.get("child_pages").size()).isEqualTo(2);
        int o1 = parentIndex.get("child_pages").get(0).get("order").asInt();
        int o2 = parentIndex.get("child_pages").get(1).get("order").asInt();
        assertThat(o1).isEqualTo(1);
        assertThat(o2).isEqualTo(2);
    }

    @Test
    void deletePage_inNestedDir_acceptsLeadingSlash() throws Exception {
        Files.createDirectories(tempDir.resolve(".git"));

        String apiId = UUID.randomUUID().toString();
        String docsId = UUID.randomUUID().toString();
        String rootIndex = String.format(
                "{\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"docs\",\"dir_name\":\"docs\",\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"api\",\"dir_name\":\"api\",\"child_pages\":[]}" +
                        "]}" +
                        "]}",
                docsId, apiId
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndex);

        Path docsDir = tempDir.resolve("docs");
        Path apiDir = docsDir.resolve("api");
        Files.createDirectories(apiDir);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("docs/api");
        req.setPageName("PageDel");
        req.setKind(DocumentPageKind.MARKDOWN);
        localDocumentationProvider.createPage(req);

        assertThat(Files.exists(apiDir.resolve("PageDel").resolve("PageDel.md"))).isTrue();

        DeleteDocumentPageRequest d = new DeleteDocumentPageRequest();
        d.setRelativePath("/docs/api/PageDel");
        DeleteDocumentPageResponse delResp = localDocumentationProvider.deletePage(d);

        assertThat(delResp.getParentHasChildren()).isFalse();
        assertThat(Files.exists(apiDir.resolve("PageDel").resolve("PageDel.md"))).isFalse();

        ObjectNode apiIndexAfter = indexJsonService.read(apiDir);
        assertThat(apiIndexAfter.get("child_pages").size()).isEqualTo(0);
    }

    @Test
    void deletePage_inRoot_updatesRootIndex() throws Exception {
        // Create under root dir "rootsec"
        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory(""); // This will be validated as invalid; create parent dir explicitly
        // Workaround: create section directory explicitly and set as target
        Files.createDirectories(tempDir.resolve("rootsec"));
        indexJsonService.write(tempDir.resolve("rootsec"), indexJsonService.newIndex(UUID.randomUUID().toString(), "rootsec"));

        req.setTargetDirectory("rootsec");
        req.setPageName("RootPage");
        req.setKind(DocumentPageKind.MARKDOWN);
        localDocumentationProvider.createPage(req);

        Path secDir = tempDir.resolve("rootsec");
        ObjectNode secIndex = indexJsonService.read(secDir);
        assertThat(secIndex.get("child_pages").size()).isEqualTo(1);

        DeleteDocumentPageRequest d = new DeleteDocumentPageRequest();
        d.setRelativePath("rootsec/RootPage");
        DeleteDocumentPageResponse resp = localDocumentationProvider.deletePage(d);
        assertThat(resp.getParentHasChildren()).isFalse();

        ObjectNode secIndexAfter = indexJsonService.read(secDir);
        assertThat(secIndexAfter.get("child_pages").size()).isEqualTo(0);
        assertThat(Files.exists(secDir.resolve("RootPage.md"))).isFalse();
    }
}
