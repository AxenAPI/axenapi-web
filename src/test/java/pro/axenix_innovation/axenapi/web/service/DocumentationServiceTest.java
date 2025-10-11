package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageConflictException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class DocumentationServiceTest {

    @TempDir
    Path tempDir;

    private LocalGitRepositoryService localGitRepositoryService;
    private GitRepositoryService gitRepositoryService;
    private DocumentationService service;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setup() throws Exception {
        localGitRepositoryService = mock(LocalGitRepositoryService.class);
        gitRepositoryService = mock(GitRepositoryService.class);
        service = new DocumentationService(localGitRepositoryService, gitRepositoryService, new IndexJsonService());

        // set baseDir to tempDir via reflection
        Field baseDirField = DocumentationService.class.getDeclaredField("baseDir");
        baseDirField.setAccessible(true);
        baseDirField.set(service, tempDir);

        // default: repo configured, enabled, and cloned
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(
                GitRepo.builder()
                        .id(UUID.randomUUID().toString())
                        .url("https://example.com/group/repo.git")
                        .enabled(true)
                        .type(GitRepoType.DOCUMENTATION)
                        .build()
        );
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);

        // ensure base dir exists
        Files.createDirectories(tempDir);
    }

    @Test
    void createPage_success_markdown() throws Exception {
        String target = "documentation/article/section1";
        String pageName = "My Page";

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory(target);
        req.setPageName(pageName);
        req.setKind(DocumentPageKind.MARKDOWN);

        CreateDocumentPageResponse resp = service.createPage(req);
        assertNotNull(resp);
        assertNotNull(resp.getRelativePath());
        assertTrue(resp.getRelativePath().endsWith("/" + pageName + "/" + pageName + ".md"));

        Path createdFile = tempDir.resolve(resp.getRelativePath());
        assertTrue(Files.exists(createdFile));

        // check content header
        String content = Files.readString(createdFile);
        assertTrue(content.startsWith("# " + pageName));

        // check page _index.json
        Path pageDir = createdFile.getParent();
        Path pageIndex = pageDir.resolve("_index.json");
        assertTrue(Files.exists(pageIndex));
        JsonNode pageIdx = mapper.readTree(pageIndex.toFile());
        assertTrue(pageIdx.has("id"));
        assertDoesNotThrow(() -> UUID.fromString(pageIdx.get("id").asText()));
        assertEquals(pageName, pageIdx.get("title").asText());
        assertTrue(pageIdx.get("child_pages").isArray());
        assertEquals(0, pageIdx.get("child_pages").size());

        // check parent _index.json has link to the new page
        Path parentIndex = tempDir.resolve(target).resolve("_index.json");
        assertTrue(Files.exists(parentIndex));
        JsonNode parentIdx = mapper.readTree(parentIndex.toFile());
        assertTrue(parentIdx.get("child_pages").isArray());
        boolean found = false;
        for (JsonNode ch : parentIdx.get("child_pages")) {
            if (ch.has("title") && pageName.equals(ch.get("title").asText())) {
                found = true;
                assertTrue(ch.has("id"));
                assertTrue(ch.has("has_children"));
                assertFalse(ch.get("has_children").asBoolean());
                break;
            }
        }
        assertTrue(found, "Parent index should contain child page entry");
    }

    @Test
    void createPage_success_puml_and_yaml_extensions() throws Exception {
        String baseTarget = "documentation/diagrams";
        Files.createDirectories(tempDir.resolve(baseTarget));

        // PlantUML
        CreateDocumentPageRequest req1 = new CreateDocumentPageRequest();
        req1.setTargetDirectory(baseTarget);
        req1.setPageName("Diagram1");
        req1.setKind(DocumentPageKind.PLANTUML);
        CreateDocumentPageResponse r1 = service.createPage(req1);
        assertTrue(r1.getRelativePath().endsWith("/Diagram1/Diagram1.puml"));

        // OpenAPI
        CreateDocumentPageRequest req2 = new CreateDocumentPageRequest();
        req2.setTargetDirectory(baseTarget);
        req2.setPageName("Spec1");
        req2.setKind(DocumentPageKind.OPENAPI);
        CreateDocumentPageResponse r2 = service.createPage(req2);
        assertTrue(r2.getRelativePath().endsWith("/Spec1/Spec1.yaml"));
    }

    @Test
    void createPage_conflict_when_dir_exists() throws Exception {
        String target = "documentation/section";
        Path targetDir = tempDir.resolve(target).resolve("qqq");
        Files.createDirectories(targetDir);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory(target);
        req.setPageName("qqq");
        req.setKind(DocumentPageKind.MARKDOWN);

        assertThrows(PageConflictException.class, () -> service.createPage(req));
    }

    @Test
    void createPage_invalid_path_rejected() {
        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("../bad");
        req.setPageName("qqq");
        req.setKind(DocumentPageKind.MARKDOWN);

        assertThrows(InvalidRequestException.class, () -> service.createPage(req));
    }

    @Test
    void createPage_repo_not_found() throws Exception {
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(null);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/a");
        req.setPageName("b");
        req.setKind(DocumentPageKind.MARKDOWN);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createPage(req));
        assertEquals("axenapi.resp.error.repository.not_found", ex.getAppCodeMessageKey().getMessageKey());
    }

    @Test
    void createPage_repo_not_enabled() throws Exception {
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(
                GitRepo.builder()
                        .id(UUID.randomUUID().toString())
                        .url("https://example.com/group/repo.git")
                        .enabled(false)
                        .type(GitRepoType.DOCUMENTATION)
                        .build()
        );

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/a");
        req.setPageName("b");
        req.setKind(DocumentPageKind.MARKDOWN);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createPage(req));
        assertEquals("axenapi.resp.error.repository.not_enabled", ex.getAppCodeMessageKey().getMessageKey());
    }

    @Test
    void createPage_repo_not_cloned() throws Exception {
        when(localGitRepositoryService.isRepositoryExists()).thenReturn(false);

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/a");
        req.setPageName("b");
        req.setKind(DocumentPageKind.MARKDOWN);

        BadRequestException ex = assertThrows(BadRequestException.class, () -> service.createPage(req));
        assertEquals("axenapi.resp.error.repository.not_cloned", ex.getAppCodeMessageKey().getMessageKey());
    }

    @Test
    void createPage_converts_parent_file_into_section() throws Exception {
        // Setup: grandparent directory with a file Parent.md instead of a section directory
        Path grandParent = tempDir.resolve("documentation/article");
        Files.createDirectories(grandParent);
        Path parentFile = grandParent.resolve("Parent.md");
        Files.writeString(parentFile, "# Parent\n\ncontent\n");

        CreateDocumentPageRequest req = new CreateDocumentPageRequest();
        req.setTargetDirectory("documentation/article/Parent");
        req.setPageName("NewChild");
        req.setKind(DocumentPageKind.MARKDOWN);

        CreateDocumentPageResponse resp = service.createPage(req);
        assertTrue(resp.getRelativePath().endsWith("/NewChild/NewChild.md"));

        // Parent directory must be created and original file moved inside it
        Path parentDir = grandParent.resolve("Parent");
        assertTrue(Files.isDirectory(parentDir));
        assertTrue(Files.exists(parentDir.resolve("Parent.md"))); // moved file
        assertTrue(Files.exists(parentDir.resolve("_index.json"))); // new index

        // Grandparent index should include Parent as a child section
        Path grandParentIndex = grandParent.resolve("_index.json");
        assertTrue(Files.exists(grandParentIndex));
        JsonNode idx = mapper.readTree(grandParentIndex.toFile());
        boolean foundParent = false;
        for (JsonNode ch : idx.get("child_pages")) {
            if ("Parent".equals(ch.get("title").asText())) {
                foundParent = true;
                break;
            }
        }
        assertTrue(foundParent, "Grandparent index should include 'Parent' child section");
    }

    @Test
    void renamePage_success(@TempDir Path tempDir) throws IOException {
        ObjectMapper objectMapper = new ObjectMapper();
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);

        String oldName = "oldPage";
        String newName = "newPage";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path oldMdFile = oldPageDir.resolve(oldName + ".md");
        Path indexPath = oldPageDir.resolve("_index.json");

        Files.createDirectories(oldPageDir);
        Files.createFile(oldMdFile);
        Files.writeString(indexPath, String.format("{\"id\":\"%s\",\"title\":\"%s\"}", pageId, oldName), StandardOpenOption.CREATE);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        RenameDocumentPageResponse response = service.renamePage(request);

        assertThat(response.getRelativePath()).isEqualTo(newName);

        assertThat(Files.exists(oldPageDir)).isFalse();

        Path newPageDir = tempDir.resolve(newName);
        Path newMdFile = newPageDir.resolve(newName + ".md");

        assertThat(Files.exists(newPageDir)).isTrue();
        assertThat(Files.exists(newMdFile)).isTrue();

        String updatedJson = Files.readString(newPageDir.resolve("_index.json"));
        assertThat(updatedJson).contains("\"title\":\"" + newName + "\"");
        assertThat(updatedJson).contains("\"id\":\"" + pageId + "\"");
    }

    @Test
    void renamePage_throwsPageNotFound_whenPageDirDoesNotExist(@TempDir Path tempDir) {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.randomUUID());
        pageRef.setRelativePath("nonExistent");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, "newName");

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageNotFoundException.class);
    }

    @Test
    void renamePage_throwsConflict_whenTargetDirExists(@TempDir Path tempDir) throws IOException {
        ObjectMapper objectMapper = new ObjectMapper();
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", objectMapper);

        String oldName = "page1";
        String newName = "page2";

        Files.createDirectories(tempDir.resolve(oldName));
        Files.createDirectories(tempDir.resolve(newName));

        Path indexPath = tempDir.resolve(oldName).resolve("_index.json");
        Files.createFile(indexPath);
        String pageId = UUID.randomUUID().toString();
        Files.writeString(indexPath, "{\"id\":\"" + pageId + "\"}");

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageConflictException.class);
    }

    @Test
    void renamePage_throwsPageNotFound_whenIndexJsonMissing(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "newPage";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Files.createDirectories(oldPageDir);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageNotFoundException.class);
    }

    @Test
    void renamePage_throwsPageNotFound_whenIdMismatch(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "newPage";
        String actualId = UUID.randomUUID().toString();
        String requestedId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path indexPath = oldPageDir.resolve("_index.json");
        Files.createDirectories(oldPageDir);
        Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", actualId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(requestedId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.PageNotFoundException.class);
    }

    @Test
    void renamePage_throwsInvalidRequest_whenNewNameContainsPathTraversal(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "../hacked";

        Path oldPageDir = tempDir.resolve(oldName);
        Path indexPath = oldPageDir.resolve("_index.json");
        Files.createDirectories(oldPageDir);
        String pageId = UUID.randomUUID().toString();
        Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", pageId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.InvalidRequestException.class);
    }

    @Test
    void renamePage_worksWhenMdFileDoesNotExist(@TempDir Path tempDir) throws IOException {
        ReflectionTestUtils.setField(service, "baseDir", tempDir);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());

        String oldName = "page";
        String newName = "renamed";
        String pageId = UUID.randomUUID().toString();

        Path oldPageDir = tempDir.resolve(oldName);
        Path indexPath = oldPageDir.resolve("_index.json");
        Files.createDirectories(oldPageDir);
        Files.writeString(indexPath, String.format("{\"id\":\"%s\",\"title\":\"%s\"}", pageId, oldName));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(oldName);

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, newName);
        RenameDocumentPageResponse response = service.renamePage(request);

        assertThat(response.getRelativePath()).isEqualTo(newName);
        assertThat(Files.exists(tempDir.resolve(newName))).isTrue();
        assertThat(Files.exists(tempDir.resolve(newName + ".md"))).isFalse();
    }

    @Test
    void renamePage_throwsInvalidRequest_whenRenamingBaseDirItself(@TempDir Path tempDir) {

        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        Path indexPath = tempDir.resolve("_index.json");
        String pageId = UUID.randomUUID().toString();
        try {
            Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", pageId));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath("");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest(pageRef, "newRoot");

        assertThatThrownBy(() -> service.renamePage(request))
                .isInstanceOf(pro.axenix_innovation.axenapi.web.exception.InvalidRequestException.class);
    }

    @Test
    void movePage_success(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String sourceName = "sourcePage";
        String targetParent = "targetDir";
        String pageId = UUID.randomUUID().toString();

        Files.writeString(tempDir.resolve("_index.json"),
                String.format("{\"child_pages\":[{\"id\":\"%s\",\"title\":\"%s\"}]}", pageId, sourceName));

        Path sourceDir = tempDir.resolve(sourceName);
        Path sourceMd = tempDir.resolve(sourceName + ".md");
        Files.createDirectories(sourceDir);
        Files.createFile(sourceMd);
        Files.writeString(sourceDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\"%s\"}", pageId, sourceName));

        Path targetParentDir = tempDir.resolve(targetParent);
        Files.createDirectories(targetParentDir);
        Files.writeString(targetParentDir.resolve("_index.json"), "{\"child_pages\":[]}");

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory(targetParent);

        MoveDocumentPageResponse response = service.movePage(request);

        assertThat(response.getRelativePath()).isEqualTo(targetParent + "/" + sourceName);

        assertThat(Files.exists(tempDir.resolve(targetParent).resolve(sourceName))).isTrue();
        assertThat(Files.exists(sourceDir)).isFalse();

        assertThat(Files.exists(tempDir.resolve(targetParent).resolve(sourceName + ".md"))).isTrue();
        assertThat(Files.exists(sourceMd)).isFalse();

        String oldParentJson = Files.readString(tempDir.resolve("_index.json"));
        assertThat(oldParentJson).doesNotContain(pageId);

        String newParentJson = Files.readString(targetParentDir.resolve("_index.json"));
        assertThat(newParentJson).contains(pageId);
    }

    @Test
    void movePage_throwsPageNotFound_whenSourcePageDoesNotExist(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.randomUUID());
        pageRef.setRelativePath("nonExistent");

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("target");

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(PageNotFoundException.class);
    }

    @Test
    void movePage_throwsPageNotFound_whenTargetParentDoesNotExist(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String sourceName = "source";
        String pageId = UUID.randomUUID().toString();

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("nonExistentParent");

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(PageNotFoundException.class);
    }

    @Test
    void movePage_throwsConflict_whenTargetPageAlreadyExists(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String sourceName = "page";
        String targetParent = "target";
        String pageId = UUID.randomUUID().toString();

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        Path targetParentDir = tempDir.resolve(targetParent);
        Files.createDirectories(targetParentDir);
        Files.writeString(targetParentDir.resolve("_index.json"), "{\"child_pages\":[]}");

        Path conflictDir = targetParentDir.resolve(sourceName);
        Files.createDirectories(conflictDir);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory(targetParent);

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(PageConflictException.class);
    }

    @Test
    void movePage_throwsInvalidRequest_whenDestinationContainsPathTraversal(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String sourceName = "page";
        String pageId = UUID.randomUUID().toString();

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("../hacked");

        assertThatThrownBy(() -> service.movePage(request))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void movePage_worksWhenMdFileDoesNotExist(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String sourceName = "page";
        String targetParent = "target";
        String pageId = UUID.randomUUID().toString();

        Files.writeString(tempDir.resolve("_index.json"),
                String.format("{\"child_pages\":[{\"id\":\"%s\",\"title\":\"%s\"}]}", pageId, sourceName));

        Path sourceDir = tempDir.resolve(sourceName);
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\"%s\"}", pageId, sourceName));

        Path targetParentDir = tempDir.resolve(targetParent);
        Files.createDirectories(targetParentDir);
        Files.writeString(targetParentDir.resolve("_index.json"), "{\"child_pages\":[]}");

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString(pageId));
        pageRef.setRelativePath(sourceName);

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory(targetParent);

        MoveDocumentPageResponse response = service.movePage(request);

        assertThat(response.getRelativePath()).isEqualTo(targetParent + "/" + sourceName);
        assertThat(Files.exists(tempDir.resolve(targetParent).resolve(sourceName + ".md"))).isFalse();

        String oldParentJson = Files.readString(tempDir.resolve("_index.json"));
        assertThat(oldParentJson).doesNotContain(pageId);

        String newParentJson = Files.readString(targetParentDir.resolve("_index.json"));
        assertThat(newParentJson).contains(pageId);
    }

    @Test
    void deletePage_success(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String pageName = "pageToDelete";
        String pageId = UUID.randomUUID().toString();

        Path pageDir = tempDir.resolve(pageName);
        Path mdFile = tempDir.resolve(pageName + ".md");
        Path indexPath = pageDir.resolve("_index.json");

        Files.createDirectories(pageDir);
        Files.createFile(mdFile);
        Files.writeString(indexPath, String.format("{\"id\":\"%s\"}", pageId));

        Files.writeString(tempDir.resolve("_index.json"), String.format(
                "{\"child_pages\":[{\"id\":\"%s\",\"title\":\"%s\"}]}", pageId, pageName));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath(pageName);

        DeleteDocumentPageResponse response = service.deletePage(request);

        assertThat(Files.exists(pageDir)).isFalse();
        assertThat(Files.exists(mdFile)).isFalse();

        String parentJson = Files.readString(tempDir.resolve("_index.json"));
        assertThat(parentJson).doesNotContain(pageId);

        assertThat(response.getParentHasChildren()).isFalse();
    }

    @Test
    void deletePage_throwsPageNotFound_whenPageDoesNotExist(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("nonExistent");

        assertThatThrownBy(() -> service.deletePage(request))
                .isInstanceOf(PageNotFoundException.class);
    }

    @Test
    void deletePage_worksWhenMdFileDoesNotExist(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String pageName = "page";
        String pageId = UUID.randomUUID().toString();

        Path pageDir = tempDir.resolve(pageName);
        Files.createDirectories(pageDir);
        Files.writeString(pageDir.resolve("_index.json"), String.format("{\"id\":\"%s\"}", pageId));

        Files.writeString(tempDir.resolve("_index.json"), String.format(
                "{\"child_pages\":[{\"id\":\"%s\"}]}", pageId));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath(pageName);

        DeleteDocumentPageResponse response = service.deletePage(request);

        assertThat(Files.exists(pageDir)).isFalse();
        assertThat(response.getParentHasChildren()).isFalse();
    }

    @Test
    void deletePage_parentHasChildren_remainsTrue(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        String page1 = "page1", page2 = "page2";
        String id1 = UUID.randomUUID().toString(), id2 = UUID.randomUUID().toString();

        Files.createDirectories(tempDir.resolve(page1));
        Files.writeString(tempDir.resolve(page1).resolve("_index.json"), String.format("{\"id\":\"%s\"}", id1));
        Files.createFile(tempDir.resolve(page1 + ".md"));

        Files.createDirectories(tempDir.resolve(page2));
        Files.writeString(tempDir.resolve(page2).resolve("_index.json"), String.format("{\"id\":\"%s\"}", id2));
        Files.createFile(tempDir.resolve(page2 + ".md"));

        Files.writeString(tempDir.resolve("_index.json"), String.format(
                "{\"child_pages\":[{\"id\":\"%s\"},{\"id\":\"%s\"}]}", id1, id2));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath(page1);
        DeleteDocumentPageResponse response = service.deletePage(request);

        assertThat(response.getParentHasChildren()).isTrue();

        assertThat(Files.exists(tempDir.resolve(page2))).isTrue();
        String parentJson = Files.readString(tempDir.resolve("_index.json"));
        assertThat(parentJson).contains(id2);
        assertThat(parentJson).doesNotContain(id1);
    }

    @Test
    void deletePage_throwsInvalidRequest_whenPathContainsTraversal(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("../hacked");

        assertThatThrownBy(() -> service.deletePage(request))
                .isInstanceOf(InvalidRequestException.class);
    }

    private DocumentationService createServiceWithTempDir(Path tempDir) throws IOException {
        DocumentationService service = new DocumentationService(
                mock(LocalGitRepositoryService.class),
                mock(GitRepositoryService.class),
                new IndexJsonService()
        );
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        LocalGitRepositoryService localGitMock = mock(LocalGitRepositoryService.class);
        when(localGitMock.isRepositoryExists()).thenReturn(true);
        ReflectionTestUtils.setField(service, "localGitRepositoryService", localGitMock);

        GitRepositoryService gitRepoMock = mock(GitRepositoryService.class);
        when(gitRepoMock.getDocumentationGitRepository()).thenReturn(
                new GitRepo() {{
                    setEnabled(true);
                }}
        );
        ReflectionTestUtils.setField(service, "gitRepositoryService", gitRepoMock);

        return service;
    }

    @Test
    void buildLevel_ignoresDirectoriesNotListedInChildPages(@TempDir Path tempDir) throws IOException {
        DocumentationService service = createServiceWithTempDir(tempDir);

        // Create root _index.json with only 2 child pages
        String childId1 = UUID.randomUUID().toString();
        String childId2 = UUID.randomUUID().toString();
        String rootIndexJson = String.format(
                "{\"id\":\"%s\",\"title\":\"Root\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[" +
                        "{\"id\":\"%s\",\"title\":\"API\",\"order\":1,\"has_children\":false}," +
                        "{\"id\":\"%s\",\"title\":\"Guides\",\"order\":2,\"has_children\":false}" +
                        "]}",
                UUID.randomUUID().toString(), childId1, childId2
        );
        Files.writeString(tempDir.resolve("_index.json"), rootIndexJson);

        // Create API directory with _index.json (listed in child_pages)
        Path apiDir = tempDir.resolve("API");
        Files.createDirectories(apiDir);
        Files.writeString(apiDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\"API\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", childId1));
        Files.writeString(apiDir.resolve("API.md"), "# API\n\nContent");

        // Create Guides directory with _index.json (listed in child_pages)
        Path guidesDir = tempDir.resolve("Guides");
        Files.createDirectories(guidesDir);
        Files.writeString(guidesDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\"Guides\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", childId2));
        Files.writeString(guidesDir.resolve("Guides.md"), "# Guides\n\nContent");

        // Create .git directory WITH _index.json but NOT listed in root's child_pages (should be ignored)
        Path gitDir = tempDir.resolve(".git");
        Files.createDirectories(gitDir);
        String gitId = UUID.randomUUID().toString();
        Files.writeString(gitDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\".git\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", gitId));
        Files.writeString(gitDir.resolve("config"), "[core]\n\trepositoryformatversion = 0");

        // Create .idea directory WITH _index.json but NOT listed in root's child_pages (should be ignored)
        Path ideaDir = tempDir.resolve(".idea");
        Files.createDirectories(ideaDir);
        String ideaId = UUID.randomUUID().toString();
        Files.writeString(ideaDir.resolve("_index.json"),
                String.format("{\"id\":\"%s\",\"title\":\".idea\",\"tags\":[],\"linked_objects\":[],\"child_pages\":[]}", ideaId));
        Files.writeString(ideaDir.resolve("workspace.xml"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project version=\"4\"></project>");

        // Call getTreeByPath for root (level 0)
        DocumentationTreeResponse treeResponse = service.getTreeByPath(null);

        // Verify response structure
        assertNotNull(treeResponse);
        assertNotNull(treeResponse.getLevels());
        assertEquals(1, treeResponse.getLevels().size(), "Should return 1 level for root");

        DocumentationTreeLevel level = treeResponse.getLevels().get(0);
        assertNotNull(level);
        assertNotNull(level.getPages());
        assertEquals(2, level.getPages().size(), "Only 2 pages should be returned (.git and .idea should be ignored)");

        // Verify the returned pages are API and Guides
        boolean foundAPI = false;
        boolean foundGuides = false;
        boolean foundGit = false;
        boolean foundIdea = false;

        for (DocumentationPageInfo page : level.getPages()) {
            if (page.getTitle().equals("API") && page.getId().toString().equals(childId1)) {
                foundAPI = true;
            } else if (page.getTitle().equals("Guides") && page.getId().toString().equals(childId2)) {
                foundGuides = true;
            } else if (page.getTitle().equals(".git")) {
                foundGit = true;
            } else if (page.getTitle().equals(".idea")) {
                foundIdea = true;
            }
        }

        assertTrue(foundAPI, "API should be included");
        assertTrue(foundGuides, "Guides should be included");
        assertFalse(foundGit, ".git should be ignored (not in child_pages)");
        assertFalse(foundIdea, ".idea should be ignored (not in child_pages)");

        // Verify order
        assertEquals("API", level.getPages().get(0).getTitle());
        assertEquals("Guides", level.getPages().get(1).getTitle());
    }
}
