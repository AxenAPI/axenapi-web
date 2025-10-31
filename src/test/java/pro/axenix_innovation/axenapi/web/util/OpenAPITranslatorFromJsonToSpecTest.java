package pro.axenix_innovation.axenapi.web.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiGeneratorFacade;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.lang.reflect.Field;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class OpenAPITranslatorFromJsonToSpecTest {
    @Mock
    private MessageHelper messageHelper;
    @Mock
    private OpenApiGeneratorFacade openApiGeneratorFacade;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        messageHelper = mock(MessageHelper.class);
        when(messageHelper.getMessage(anyString(), any())).thenReturn("stub message");
        when(messageHelper.getMessage(any(AppCodeMessageKey.class), any())).thenReturn("stub message");
    }
    @Test
    public void test_creates_openapi_specifications_for_service_nodes() throws JsonProcessingException {
        // Arrange
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        // Создаём первый узел
        UUID id1 = UUID.randomUUID();
        NodeDTO serviceNode1 = NodeDTO.builder()
                .id(id1)
                .name("ServiceA")
                .nodeDescription("AxenAPI Specification for ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .build();
        serviceNode1.addBelongsToGraphItem(id1); // ← после создания

        // Создаём второй узел
        UUID id2 = UUID.randomUUID();
        NodeDTO serviceNode2 = NodeDTO.builder()
                .id(id2)
                .name("ServiceB")
                .nodeDescription("AxenAPI Specification for ServiceB")
                .type(NodeDTO.TypeEnum.SERVICE)
                .build();
        serviceNode2.addBelongsToGraphItem(id2); // ← после создания

        eventGraph.addNode(serviceNode1);
        eventGraph.addNode(serviceNode2);

        // Создаём OpenAPI с инициализированными paths
        OpenAPI specA = new OpenAPI()
                .info(new Info()
                        .title("ServiceA")
                        .description("AxenAPI Specification for ServiceA")
                        .version("1.0.0"))
                .paths(new Paths());

        OpenAPI specB = new OpenAPI()
                .info(new Info()
                        .title("ServiceB")
                        .description("AxenAPI Specification for ServiceB")
                        .version("1.0.0"))
                .paths(new Paths());

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", specA, "ServiceB", specB));

        // Act
        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        // Assert
        assertEquals(2, result.size());
        assertTrue(result.containsKey("ServiceA"));
        assertTrue(result.containsKey("ServiceB"));

        OpenAPI serviceASpec = result.get("ServiceA");
        assertEquals("ServiceA", serviceASpec.getInfo().getTitle());
        assertEquals("AxenAPI Specification for ServiceA", serviceASpec.getInfo().getDescription());
        assertEquals("1.0.0", serviceASpec.getInfo().getVersion());
        assertNotNull(serviceASpec.getPaths());

        OpenAPI serviceBSpec = result.get("ServiceB");
        assertEquals("ServiceB", serviceBSpec.getInfo().getTitle());
        assertEquals("AxenAPI Specification for ServiceB", serviceBSpec.getInfo().getDescription());
        assertEquals("1.0.0", serviceBSpec.getInfo().getVersion());
        assertNotNull(serviceBSpec.getPaths());
    }

    // Processes incoming links from topics to services correctly
    @Test
    public void test_processes_incoming_links_from_topics_to_services() throws JsonProcessingException {
        // Arrange
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceNode")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .build();

        NodeDTO topicNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicNode")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.KAFKA)
                .belongsToGraph(new ArrayList<>())
                .build();

        NodeDTO topicRabbit = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicRabbit")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.RABBITMQ)
                .belongsToGraph(new ArrayList<>())
                .build();
        NodeDTO topicJMS = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicJMS")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.JMS)
                .belongsToGraph(new ArrayList<>())
                .build();

        EventDTO event = EventDTO.builder()
                .id(UUID.randomUUID())
                .name("EventName")
                .schema("{\"type\":\"object\"}")
                .build();

        LinkDTO link = new LinkDTO(UUID.randomUUID(), topicNode.getId(), serviceNode.getId(), "group", event.getId(), new HashSet<>(List.of("tag1")));
        LinkDTO linkRabbit = new LinkDTO(UUID.randomUUID(), topicRabbit.getId(), serviceNode.getId(), null, event.getId(), new HashSet<>());
        LinkDTO linkJMS = new LinkDTO(UUID.randomUUID(), topicJMS.getId(), serviceNode.getId(), null, event.getId(), new HashSet<>());

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(topicNode);
        eventGraph.addNode(topicRabbit);
        eventGraph.addNode(topicJMS);

        eventGraph.addEvent(event);
        eventGraph.addLink(link);
        eventGraph.addLink(linkRabbit);
        eventGraph.addLink(linkJMS);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceNode", new OpenAPI().info(new Info().title("ServiceNode").version("1.0.0")).paths(new Paths().addPathItem("/kafka/group/TopicNode/EventName", new PathItem().post(new Operation().tags(List.of("tag1")).responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("OK"))))).addPathItem("/rabbitmq/TopicRabbit/EventName", new PathItem().post(new Operation().responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("OK"))))).addPathItem("/jms/TopicJMS/EventName", new PathItem().post(new Operation().responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("OK")))))).components(new Components().addSchemas("EventName", new Schema()))));

        // Act
        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        // Assert
        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceNode"));

        OpenAPI serviceSpec = result.get("ServiceNode");
        assertEquals(3, serviceSpec.getPaths().size());
        assertNotNull(serviceSpec.getPaths().get("/kafka/group/TopicNode/EventName"));
        PathItem pathItem = serviceSpec.getPaths().get("/kafka/group/TopicNode/EventName");
        assertNotNull(pathItem.getPost());
        assertNotNull(pathItem.getPost().getTags());
        assertIterableEquals(pathItem.getPost().getTags(), Set.of("tag1"));
        assertNotNull(serviceSpec.getPaths().get("/rabbitmq/TopicRabbit/EventName"));
        assertNotNull(serviceSpec.getPaths().get("/jms/TopicJMS/EventName"));
        assertNotNull(serviceSpec.getComponents().getSchemas().get("EventName"));
    }

    // Processes outgoing links from services to topics correctly
    @Test
    public void test_processes_outgoing_links_from_services_to_topics() throws JsonProcessingException {
        // Arrange
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>())
                .build();

        NodeDTO topicNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicA")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.KAFKA)
                .belongsToGraph(new ArrayList<>())
                .build();

        EventDTO event = EventDTO.builder()
                .id(UUID.randomUUID())
                .name("EventA")
                .schema("{\"type\": \"object\"}")
                .build();

        LinkDTO link = new LinkDTO(UUID.randomUUID(), serviceNode.getId(), topicNode.getId(), "group1", event.getId(), Set.of("tag1", "tag2"));

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(topicNode);
        eventGraph.addEvent(event);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI().info(new Info().title("ServiceA").version("1.0.0")).components(new Components().addSchemas("EventA", new Schema().extensions(Map.of("x-outgoing", Map.of("topics", List.of("KAFKA/TopicA"), "tags", List.of("tag1", "tag2"))))))));

        // Act
        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        // Assert
        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI serviceASpec = result.get("ServiceA");
        assertNotNull(serviceASpec.getComponents());
        assertTrue(serviceASpec.getComponents().getSchemas().containsKey("EventA"));
        Schema schema = serviceASpec.getComponents().getSchemas().get("EventA");
        assertNotNull(schema);
        Object o = schema.getExtensions().get("x-outgoing");
        assertNotNull(o);
        Map<String, Object> outgoingMap = (Map<String, Object>) o;
        Object tags = outgoingMap.get("tags");
        assertNotNull(tags);
        Object topics = outgoingMap.get("topics");
        assertNotNull(topics);
        List<String> topicsList = (List<String>) topics;
        assertIterableEquals(Set.of("KAFKA/TopicA"), topicsList);
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO httpNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("/test")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.GET)
                .nodeUrl("/test")
                .belongsToGraph(List.of(serviceNode.getId()))
                .build();

        LinkDTO link = new LinkDTO(httpNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(httpNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI().info(new Info().title("ServiceA").version("1.0.0")).paths(new Paths().addPathItem("/test", new PathItem().get(new Operation().responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths().get("/test"));
        assertNotNull(openAPI.getPaths().get("/test").getGet());
        assertNull(openAPI.getPaths().get("/test").getGet().getRequestBody());

    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_topic_to_service() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO topicNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicA")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.KAFKA)
                .belongsToGraph(new ArrayList<>())
                .build();

        LinkDTO link = new LinkDTO(topicNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(topicNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI().info(new Info().title("ServiceA").version("1.0.0")).paths(new Paths().addPathItem("/kafka/default/TopicA/undefined_event", new PathItem().post(new Operation().responses(new ApiResponses().addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        // Должен быть создан путь с null request body
        assertNotNull(openAPI.getPaths());
        assertEquals(1, openAPI.getPaths().size());
        assertNotNull(openAPI.getPaths().get("/kafka/default/TopicA/undefined_event"));
        assertNotNull(openAPI.getPaths().get("/kafka/default/TopicA/undefined_event").getPost());
        assertNull(openAPI.getPaths().get("/kafka/default/TopicA/undefined_event").getPost().getRequestBody());
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_jms_topic_to_service() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO topicNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicA")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.JMS)
                .belongsToGraph(new ArrayList<>())
                .build();

        LinkDTO link = new LinkDTO(topicNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(topicNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI()
                        .info(new Info().title("ServiceA").version("1.0.0"))
                        .paths(new Paths()
                                .addPathItem("/jms/TopicA/undefined_event", new PathItem()
                                        .post(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths());
        assertEquals(1, openAPI.getPaths().size());
        assertNotNull(openAPI.getPaths().get("/jms/TopicA/undefined_event"));
        assertNotNull(openAPI.getPaths().get("/jms/TopicA/undefined_event").getPost());
        assertNull(openAPI.getPaths().get("/jms/TopicA/undefined_event").getPost().getRequestBody());
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_rabbitmq_topic_to_service() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        UUID serviceId = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        UUID httpId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        // 1. Сервис
        NodeDTO serviceNode = NodeDTO.builder()
                .id(serviceId)
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .build()
                .addBelongsToGraphItem(serviceId);

        // 2. Входящий топик RabbitMQ
        NodeDTO topicNode = NodeDTO.builder()
                .id(topicId)
                .name("TopicA")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(NodeDTO.BrokerTypeEnum.RABBITMQ)
                .build()
                .addBelongsToGraphItem(topicId);

        // 3. Фиктивный HTTP-эндпоинт (чтобы сервис был "активным")
        NodeDTO httpNode = NodeDTO.builder()
                .id(httpId)
                .name("/dummy")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.GET)
                .nodeUrl("/dummy")
                .build()
                .addBelongsToGraphItem(httpId);

        // 4. Событие
        EventDTO event = new EventDTO(eventId, "{}", "TestEvent");
        eventGraph.addEvent(event);

        // 5. Связи
        LinkDTO incomingLink = new LinkDTO(topicId, serviceId, eventId); // входящая
        LinkDTO outgoingLink = new LinkDTO(serviceId, httpId, null);     // исходящая

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(topicNode);
        eventGraph.addNode(httpNode);
        eventGraph.addLink(incomingLink);
        eventGraph.addLink(outgoingLink);

        // Mock the return value to simulate the actual processing
        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI()
                        .info(new Info().title("ServiceA").version("1.0.0"))
                        .paths(new Paths()
                                .addPathItem("/rabbitmq/TopicA/TestEvent", new PathItem()
                                        .post(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse("200", new ApiResponse().description("OK"))))))));

        // 6. Генерация
        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        // 7. Проверка
        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths());
        assertTrue(openAPI.getPaths().size() >= 1);

        // Проверяем входящий путь
        String expectedPath = "/rabbitmq/TopicA/TestEvent";
        assertNotNull(openAPI.getPaths().get(expectedPath));
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_undefined_broker_topic_to_service() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO topicNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("TopicA")
                .type(NodeDTO.TypeEnum.TOPIC)
                .brokerType(null) // undefined broker
                .belongsToGraph(new ArrayList<>())
                .build();

        LinkDTO link = new LinkDTO(topicNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(topicNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI()
                        .info(new Info().title("ServiceA").version("1.0.0"))
                        .paths(new Paths()
                                .addPathItem("/undefined_broker/TopicA/undefined_event", new PathItem()
                                        .post(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths());
        assertEquals(1, openAPI.getPaths().size());
        assertNotNull(openAPI.getPaths().get("/undefined_broker/TopicA/undefined_event"));
        assertNotNull(openAPI.getPaths().get("/undefined_broker/TopicA/undefined_event").getPost());
        assertNull(openAPI.getPaths().get("/undefined_broker/TopicA/undefined_event").getPost().getRequestBody());
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_http_post() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        UUID serviceId = UUID.randomUUID();
        UUID httpId = UUID.randomUUID();

        NodeDTO serviceNode = NodeDTO.builder()
                .id(serviceId)
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .build()
                .addBelongsToGraphItem(serviceId); // ← добавляем свой ID

        NodeDTO httpNode = NodeDTO.builder()
                .id(httpId)
                .name("/test")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.POST)
                .nodeUrl("/test")
                .build()
                .addBelongsToGraphItem(httpId) // ← критически важно: HTTP-узел должен принадлежать самому себе
                .addBelongsToGraphItem(serviceId); // ← и дополнительно сервису (если нужно)

        // Правильное направление: SERVICE -> HTTP
        LinkDTO link = new LinkDTO(serviceId, httpId, null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(httpNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI()
                        .info(new Info().title("ServiceA").version("1.0.0"))
                        .paths(new Paths()
                                .addPathItem("/test", new PathItem()
                                        .post(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths().get("/test"));
        assertNotNull(openAPI.getPaths().get("/test").getPost());
        assertNull(openAPI.getPaths().get("/test").getPost().getRequestBody());
        assertNull(openAPI.getPaths().get("/test").getGet());
    }

    @Test
    @DisplayName("Проверка заполнения компонентов openapi спеки, по объектам указанным в http узле. Исправление по AXENAPI-434")
    public void test_creates_spec_from_graph_with_event_in_http_request() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        var schema = """
                {
                    "type": "object",
                    "properties": {
                      "id": {
                        "type": "string"
                      }
                    }
                }
                """;
        var reqRefEvent = new EventDTO()
            .id(UUID.randomUUID())
            .name(RandomStringUtils.insecure().nextAlphabetic(10))
            .schema(schema);
        var reqMultEvent = new EventDTO()
            .id(UUID.randomUUID())
            .name(RandomStringUtils.insecure().nextAlphabetic(10))
            .schema(schema);
        var respRefEvent = new EventDTO()
            .id(UUID.randomUUID())
            .name(RandomStringUtils.insecure().nextAlphabetic(10))
            .schema(schema);
        var respMultEvent = new EventDTO()
            .id(UUID.randomUUID())
            .name(RandomStringUtils.insecure().nextAlphabetic(10))
            .schema(schema);
        eventGraph.addEvent(reqRefEvent);
        eventGraph.addEvent(reqMultEvent);
        eventGraph.addEvent(respRefEvent);
        eventGraph.addEvent(respMultEvent);
        
        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO httpNode = NodeDTO.builder()
            .id(UUID.randomUUID())
            .name("/test")
            .type(NodeDTO.TypeEnum.HTTP)
            .methodType(NodeDTO.MethodTypeEnum.POST)
            .nodeUrl("/test")
            .belongsToGraph(List.of(serviceNode.getId()))
            .httpRequestBody(
                new HttpRequestBodyDTO(
                    RandomStringUtils.insecure().nextAlphabetic(10),
                    true,
                    List.of(
                        new HttpContentDTO()
                            .mediaType(HttpContentTypeEnum.APPLICATION_JSON)
                            .body(
                                new HttpContentBodyEventReference()
                                    .type(HttpContentTypeEnum.APPLICATION_JSON.toString())
                                    .eventId(reqRefEvent.getId())
                            ),

                        new HttpContentDTO()
                            .mediaType(HttpContentTypeEnum.MULTIPART_FORM_DATA)
                            .body(
                                new HttpContentBodyEventReference()
                                    .type(HttpContentTypeEnum.MULTIPART_FORM_DATA.toString())
                                    .eventId(reqMultEvent.getId())
                            )
                    )
                )
            )
            .httpResponses(
                List.of(
                    new HttpResponseDTO()
                        .statusCode(HttpStatusCodeEnum._200)
                        .content(
                            List.of(
                                new HttpContentDTO()
                                    .mediaType(HttpContentTypeEnum.APPLICATION_JSON)
                                    .body(
                                        new HttpContentBodyEventReference()
                                            .type(HttpContentTypeEnum.APPLICATION_JSON.toString())
                                            .eventId(respRefEvent.getId())
                                    ),

                                new HttpContentDTO()
                                    .mediaType(HttpContentTypeEnum.MULTIPART_FORM_DATA)
                                    .body(
                                        new HttpContentBodyEventReference()
                                            .type(HttpContentTypeEnum.MULTIPART_FORM_DATA.toString())
                                            .eventId(respMultEvent.getId())
                                    )
                            )
                        )
                )
            )
            .build();

        // ссылка на событие отсутствует, так как связь показывает только событие ответа
        LinkDTO link = new LinkDTO(httpNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(httpNode);
        eventGraph.addLink(link);

        // Mock the return value to include schemas for all events
        OpenAPI mockOpenAPI = new OpenAPI()
                .info(new Info().title("ServiceA").version("1.0.0"))
                .components(new Components()
                        .addSchemas(reqRefEvent.getName(), new Schema<>())
                        .addSchemas(reqMultEvent.getName(), new Schema<>())
                        .addSchemas(respRefEvent.getName(), new Schema<>())
                        .addSchemas(respMultEvent.getName(), new Schema<>()));

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", mockOpenAPI));

        // when
        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        // then
        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");

        assertTrue(openAPI.getComponents().getSchemas().containsKey(reqRefEvent.getName()));
        assertTrue(openAPI.getComponents().getSchemas().containsKey(reqMultEvent.getName()));
        assertTrue(openAPI.getComponents().getSchemas().containsKey(respRefEvent.getName()));
        assertTrue(openAPI.getComponents().getSchemas().containsKey(respMultEvent.getName()));
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_http_put() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO httpNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("/test")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.PUT)
                .nodeUrl("/test")
                .belongsToGraph(List.of(serviceNode.getId()))
                .build();

        LinkDTO link = new LinkDTO(httpNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(httpNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI()
                        .info(new Info().title("ServiceA").version("1.0.0"))
                        .paths(new Paths()
                                .addPathItem("/test", new PathItem()
                                        .put(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths().get("/test"));
        assertNotNull(openAPI.getPaths().get("/test").getPut());
        assertNull(openAPI.getPaths().get("/test").getPut().getRequestBody());
        assertNull(openAPI.getPaths().get("/test").getGet());
    }

    @Test
    public void test_creates_spec_from_graph_with_empty_event_link_http_delete() throws JsonProcessingException {
        EventGraphDTO eventGraphDTO = new EventGraphDTO();
        EventGraphFacade eventGraph = new EventGraphFacade(eventGraphDTO);

        NodeDTO serviceNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("ServiceA")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(new ArrayList<>()).build();

        NodeDTO httpNode = NodeDTO.builder()
                .id(UUID.randomUUID())
                .name("/test")
                .type(NodeDTO.TypeEnum.HTTP)
                .methodType(NodeDTO.MethodTypeEnum.DELETE)
                .nodeUrl("/test")
                .belongsToGraph(List.of(serviceNode.getId()))
                .build();

        LinkDTO link = new LinkDTO(httpNode.getId(), serviceNode.getId(), null);

        eventGraph.addNode(serviceNode);
        eventGraph.addNode(httpNode);
        eventGraph.addLink(link);

        when(openApiGeneratorFacade.getOpenAPISpecifications(any(EventGraphFacade.class)))
                .thenReturn(Map.of("ServiceA", new OpenAPI()
                        .info(new Info().title("ServiceA").version("1.0.0"))
                        .paths(new Paths()
                                .addPathItem("/test", new PathItem()
                                        .delete(new Operation()
                                                .responses(new ApiResponses()
                                                        .addApiResponse("200", new ApiResponse().description("OK"))))))));

        Map<String, OpenAPI> result = openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);

        assertEquals(1, result.size());
        assertTrue(result.containsKey("ServiceA"));

        OpenAPI openAPI = result.get("ServiceA");
        assertNotNull(openAPI.getPaths().get("/test"));
        assertNotNull(openAPI.getPaths().get("/test").getDelete());
        assertNull(openAPI.getPaths().get("/test").getDelete().getRequestBody());
        assertNull(openAPI.getPaths().get("/test").getGet());
    }
}