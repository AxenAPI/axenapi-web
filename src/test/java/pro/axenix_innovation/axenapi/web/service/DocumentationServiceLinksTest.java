package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class DocumentationServiceLinksTest {

    @TempDir
    Path tempDir;

    private LocalGitRepositoryService localGitRepositoryService;
    private GitRepositoryService gitRepositoryService;
    private IndexJsonService indexJsonService;

    private DocumentationService service;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        localGitRepositoryService = mock(LocalGitRepositoryService.class);
        gitRepositoryService = mock(GitRepositoryService.class);
        indexJsonService = mock(IndexJsonService.class);

        service = new DocumentationService(localGitRepositoryService, gitRepositoryService, indexJsonService);
        ReflectionTestUtils.setField(service, "baseDir", tempDir);

        when(localGitRepositoryService.isRepositoryExists()).thenReturn(true);
        GitRepo repo = new GitRepo();
        repo.setEnabled(true);
        when(gitRepositoryService.getDocumentationGitRepository()).thenReturn(repo);
    }

    @Test
    void validateLinks_countsInvalidUuidsAndIndexErrors() throws Exception {
        Path dir1 = tempDir.resolve("dir1");
        Files.createDirectories(dir1);
        Files.createFile(dir1.resolve("_index.json"));

        ObjectNode idx1 = mapper.createObjectNode();
        idx1.put("id", "11111111-1111-1111-1111-111111111111");
        ArrayNode rel1 = mapper.createArrayNode();
        rel1.add("not-uuid");
        idx1.set("related_objects", rel1);

        Path dir2 = tempDir.resolve("dir2");
        Files.createDirectories(dir2);
        Files.createFile(dir2.resolve("_index.json"));

        when(indexJsonService.read(dir1)).thenReturn(idx1);
        when(indexJsonService.read(dir2)).thenThrow(new IOException("boom"));

        ValidateLinksResponse resp = service.validateLinks();

        assertNotNull(resp);
        assertEquals(1, resp.getTotalLinks());
        assertEquals(2, resp.getBrokenLinks());
        assertNotNull(resp.getIssues());
        assertEquals(2, resp.getIssues().size());
        assertTrue(resp.getIssues().stream().anyMatch(i -> "INVALID_UUID".equals(i.getType())));
        assertTrue(resp.getIssues().stream().anyMatch(i -> "INDEX_READ_ERROR".equals(i.getType())));
    }

    @Test
    void linkPageToGraph_addsPageToEventRelatedPages_andUpdatesIndex() throws Exception {
        // Arrange page directory
        Path pageDir = tempDir.resolve("docs/service-page");
        Files.createDirectories(pageDir);
        Files.createFile(pageDir.resolve("_index.json"));

        UUID pageId = UUID.randomUUID();
        ObjectNode pageIndex = mapper.createObjectNode();
        pageIndex.put("id", pageId.toString());
        pageIndex.set("related_objects", mapper.createArrayNode());
        when(indexJsonService.read(pageDir)).thenReturn(pageIndex);
        doNothing().when(indexJsonService).write(eq(pageDir), any(ObjectNode.class));

        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO().id(eventId).name("evt").schema("{\"type\":\"object\"}");
        EventGraphDTO graph = new EventGraphDTO();
        graph.setEvents(List.of(event));

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(eventId.toString());
        req.setObjectType("event");
        req.setPagePath(tempDir.relativize(pageDir).toString().replace('\\', '/'));
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        assertNotNull(updated);
        assertNotNull(updated.getEvents());
        assertEquals(1, updated.getEvents().size());
        Set<UUID> related = updated.getEvents().get(0).getRelatedPages();
        assertNotNull(related);
        assertTrue(related.contains(pageId));

        verify(indexJsonService, times(1)).write(eq(pageDir), any(ObjectNode.class));
    }

    @Test
    void linkPageToGraph_addsPageToNodeRelatedPages_whenObjectTypeService() throws Exception {
        Path pageDir = tempDir.resolve("docs/service-page2");
        Files.createDirectories(pageDir);
        Files.createFile(pageDir.resolve("_index.json"));

        UUID pageId = UUID.randomUUID();
        ObjectNode pageIndex = mapper.createObjectNode();
        pageIndex.put("id", pageId.toString());
        pageIndex.set("related_objects", mapper.createArrayNode());
        when(indexJsonService.read(pageDir)).thenReturn(pageIndex);

        UUID nodeId = UUID.randomUUID();
        NodeDTO node = new NodeDTO().id(nodeId).name("Service1").type(NodeDTO.TypeEnum.SERVICE).belongsToGraph(List.of(nodeId));
        EventGraphDTO graph = new EventGraphDTO();
        graph.setNodes(List.of(node));

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(nodeId.toString());
        req.setObjectType("service");
        req.setPagePath(tempDir.relativize(pageDir).toString().replace('\\', '/'));
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        NodeDTO updatedNode = updated.getNodes().get(0);
        assertNotNull(updatedNode.getRelatedPages());
        assertTrue(updatedNode.getRelatedPages().contains(pageId));
    }

    @Test
    void linkPageToGraph_invalidPageIdFormat_throwsBadRequest() {
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(UUID.randomUUID().toString());
        req.setObjectType("event");
        req.setPageId("not-uuid");
        req.setEventGraph(new EventGraphDTO());

        assertThrows(BadRequestException.class, () -> service.linkPageToGraph(req));
    }

    @Test
    void linkPageToGraph_missingObjectId_throwsBadRequest() {
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId("");
        req.setObjectType("event");
        req.setPagePath("docs/page");
        req.setEventGraph(new EventGraphDTO());

        assertThrows(BadRequestException.class, () -> service.linkPageToGraph(req));
    }

    @Test
    void linkPageToGraph_missingPage_throwsNotFound() {
        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(UUID.randomUUID().toString());
        req.setObjectType("event");
        req.setPagePath("docs/missing");
        req.setEventGraph(new EventGraphDTO());

        assertThrows(PageNotFoundException.class, () -> service.linkPageToGraph(req));
    }

    @Test
    void linkPageToGraph_acceptsFileRelativePath_usesParentDirectory() throws Exception {
        Path pageDir = tempDir.resolve("docs/Orders");
        Files.createDirectories(pageDir);
        Files.createFile(pageDir.resolve("_index.json"));
        Path mdFile = pageDir.resolve("Orders.md");
        Files.createFile(mdFile);

        UUID pageId = UUID.randomUUID();
        ObjectNode pageIndex = mapper.createObjectNode();
        pageIndex.put("id", pageId.toString());
        pageIndex.set("related_objects", mapper.createArrayNode());
        when(indexJsonService.read(pageDir)).thenReturn(pageIndex);
        doNothing().when(indexJsonService).write(eq(pageDir), any(ObjectNode.class));

        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO().id(eventId).name("evt").schema("{\"type\":\"object\"}");
        EventGraphDTO graph = new EventGraphDTO();
        graph.setEvents(List.of(event));

        AddPageLinkRequest req = new AddPageLinkRequest();
        req.setObjectId(eventId.toString());
        req.setObjectType("event");
        String relFilePath = tempDir.relativize(mdFile).toString().replace('\\', '/');
        req.setPagePath(relFilePath);
        req.setEventGraph(graph);

        EventGraphDTO updated = service.linkPageToGraph(req);

        assertNotNull(updated);
        assertNotNull(updated.getEvents());
        assertEquals(1, updated.getEvents().size());
        assertNotNull(updated.getEvents().get(0).getRelatedPages());
        assertTrue(updated.getEvents().get(0).getRelatedPages().contains(pageId));
        verify(indexJsonService, times(1)).write(eq(pageDir), any(ObjectNode.class));
    }
}
