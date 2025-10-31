package pro.axenix_innovation.axenapi.web.util;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;
import pro.axenix_innovation.axenapi.web.model.LinkDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiGeneratorFacade;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;

@SpringBootTest(classes = pro.axenix_innovation.axenapi.web.Main.class)
public class OpenApiUuidExtensionsTest {

    private MessageHelper messageHelper;
    @Autowired
    private OpenApiGeneratorFacade openApiGeneratorFacade;

    @BeforeEach
    void setUp() {
        messageHelper = mock(MessageHelper.class);
        when(messageHelper.getMessage(anyString(), any())).thenReturn("stub message");
        when(messageHelper.getMessage(any(AppCodeMessageKey.class), any())).thenReturn("stub message");
    }

    @AfterEach
    void cleanup() {
        System.clearProperty("axenapi.docs.baseDir");
    }

    @Test
    void export_adds_x_axenapi_uuid_to_paths_and_schemas() throws Exception {
        UUID serviceId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        UUID httpId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        NodeDTO service = NodeDTO.builder()
                .id(serviceId)
                .name("Svc")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(List.of(serviceId))
                .build();

        NodeDTO topic = NodeDTO.builder()
                .id(topicId)
                .name("topicA")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.UNDEFINED)
                .belongsToGraph(List.of(serviceId))
                .build();

        NodeDTO http = NodeDTO.builder()
                .id(httpId)
                .name("GET /api")
                .type(NodeDTO.TypeEnum.HTTP)
                .nodeUrl("/api")
                .methodType(NodeDTO.MethodTypeEnum.GET)
                .belongsToGraph(List.of(serviceId))
                .build();

        EventDTO event = EventDTO.builder()
                .id(eventId)
                .name("Evt")
                .schema("{\"type\":\"object\"}")
                .build();

        LinkDTO l1 = LinkDTO.builder()
                .id(UUID.randomUUID())
                .fromId(topicId)
                .toId(serviceId)
                .eventId(eventId)
                .build();

        LinkDTO l2 = LinkDTO.builder()
                .id(UUID.randomUUID())
                .fromId(httpId)
                .toId(serviceId)
                .build();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setNodes(List.of(service, topic, http));
        graph.setEvents(List.of(event));
        graph.setLinks(List.of(l1, l2));

        EventGraphFacade facade = new EventGraphFacade(graph);
        io.swagger.v3.oas.models.OpenAPI openAPI = openApiGeneratorFacade.getOpenAPISpecByServiceId(facade, serviceId);
        assertNotNull(openAPI);

        Schema<?> evtSchema = openAPI.getComponents().getSchemas().get("Evt");
        assertNotNull(evtSchema);
        assertNotNull(evtSchema.getExtensions());
        assertEquals(eventId.toString(), evtSchema.getExtensions().get("x-axenapi-uuid"));

        PathItem httpPath = openAPI.getPaths().get("/api");
        assertNotNull(httpPath);
        assertNotNull(httpPath.getExtensions());
        assertEquals(httpId.toString(), httpPath.getExtensions().get("x-axenapi-uuid"));

        String topicPathKey = "/undefined_broker/" + topic.getName() + "/" + event.getName();
        PathItem topicPath = openAPI.getPaths().get(topicPathKey);
        assertNotNull(topicPath, () -> "Expected topic path: " + topicPathKey);
        assertNotNull(topicPath.getExtensions());
        assertEquals(topicId.toString(), topicPath.getExtensions().get("x-axenapi-uuid"));
    }

    @Test
    void import_uses_x_axenapi_uuid_to_set_ids_for_events_and_nodes() {
        UUID serviceId = UUID.randomUUID();
        UUID expectedEventId = UUID.randomUUID();
        UUID expectedHttpId = UUID.randomUUID();
        UUID expectedTopicId = UUID.randomUUID();

        OpenAPI api = new OpenAPI();
        api.setInfo(new io.swagger.v3.oas.models.info.Info().title("Svc"));
        Components components = new Components();
        Map<String, Schema> schemas = new HashMap<>();
        Schema<?> foo = new Schema<>() {};
        Map<String, Object> ext = new HashMap<>();
        ext.put("x-axenapi-uuid", expectedEventId.toString());
        foo.setExtensions(ext);
        foo.setDescription("Foo event");
        schemas.put("Foo", foo);
        components.setSchemas(schemas);
        api.setComponents(components);

        Paths paths = new Paths();
        PathItem httpPath = new PathItem();
        httpPath.setGet(new io.swagger.v3.oas.models.Operation());
        httpPath.addExtension("x-axenapi-uuid", expectedHttpId.toString());
        paths.addPathItem("/http", httpPath);

        PathItem topicPath = new PathItem();
        topicPath.setPost(new io.swagger.v3.oas.models.Operation());
        topicPath.addExtension("x-axenapi-uuid", expectedTopicId.toString());
        paths.addPathItem("/undefined_broker/topicA/undefined_event", topicPath);
        api.setPaths(paths);

        EventGraphFacade facade = new DefaultEventGraphBuilder().build(api, serviceId);
        EventGraphDTO graph = facade.eventGraph();
        assertNotNull(graph);

        Optional<EventDTO> evt = graph.getEvents() == null ? Optional.empty() : graph.getEvents().stream().filter(e -> e.getName().equals("Foo")).findFirst();
        assertTrue(evt.isPresent());
        assertEquals(expectedEventId, evt.get().getId());

        Optional<NodeDTO> httpNode = graph.getNodes().stream().filter(n -> n.getType() == NodeDTO.TypeEnum.HTTP && "/http".equals(n.getNodeUrl())).findFirst();
        assertTrue(httpNode.isPresent());
        assertEquals(expectedHttpId, httpNode.get().getId());

        Optional<NodeDTO> topicNode = graph.getNodes().stream().filter(n -> n.getType() == NodeDTO.TypeEnum.TOPIC && "topicA".equals(n.getName())).findFirst();
        assertTrue(topicNode.isPresent());
        assertEquals(expectedTopicId, topicNode.get().getId());
    }

    @Test
    void import_enriches_related_pages_from_docs(@TempDir Path tempDir) throws Exception {
        System.setProperty("axenapi.docs.baseDir", tempDir.toString());
        Path pageDir = tempDir.resolve("docs/topicA");
        Files.createDirectories(pageDir);
        UUID pageId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID httpId = UUID.randomUUID();

        String indexJson = "{\n" +
                "  \"id\": \"" + pageId + "\",\n" +
                "  \"related_objects\": [\"" + eventId + "\", \"" + httpId + "\"]\n" +
                "}";
        Files.writeString(pageDir.resolve("_index.json"), indexJson);

        OpenAPI api = new OpenAPI();
        api.setInfo(new io.swagger.v3.oas.models.info.Info().title("Svc"));
        Components components = new Components();
        Map<String, Schema> schemas = new HashMap<>();
        Schema<?> evtSchema = new Schema<>() {};
        Map<String, Object> ext = new HashMap<>();
        ext.put("x-axenapi-uuid", eventId.toString());
        evtSchema.setExtensions(ext);
        schemas.put("Evt", evtSchema);
        components.setSchemas(schemas);
        api.setComponents(components);

        Paths paths = new Paths();
        PathItem httpPath = new PathItem();
        httpPath.setGet(new io.swagger.v3.oas.models.Operation());
        httpPath.addExtension("x-axenapi-uuid", httpId.toString());
        paths.addPathItem("/http", httpPath);
        api.setPaths(paths);

        EventGraphFacade facade = new DefaultEventGraphBuilder().build(api, UUID.randomUUID());
        EventGraphDTO graph = facade.eventGraph();

        Optional<EventDTO> evt = graph.getEvents().stream().filter(e -> e.getId().equals(eventId)).findFirst();
        assertTrue(evt.isPresent());
        assertNotNull(evt.get().getRelatedPages());
        assertTrue(evt.get().getRelatedPages().contains(pageId));

        Optional<NodeDTO> httpNode = graph.getNodes().stream().filter(n -> n.getType() == NodeDTO.TypeEnum.HTTP).findFirst();
        assertTrue(httpNode.isPresent());
        assertNotNull(httpNode.get().getRelatedPages());
        assertTrue(httpNode.get().getRelatedPages().contains(pageId));
    }
}
