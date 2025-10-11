package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.assertj.core.api.AssertionsForClassTypes;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.Specification;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageConflictException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.repository.SpecificationRepository;
import pro.axenix_innovation.axenapi.web.service.AllServicePdf;
import pro.axenix_innovation.axenapi.web.service.DocumentationService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.docs.AllServicePdfGenerationService;
import pro.axenix_innovation.axenapi.web.service.docs.MarkdownSpecService;
import pro.axenix_innovation.axenapi.web.validate.EventGraphDTOValidator;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.sql.Clob;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static com.jayway.jsonpath.internal.path.PathCompiler.fail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
public class AxenAPIControllerDocumentationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TestRestTemplate restTemplate;

    @MockitoBean
    private AllServicePdfGenerationService allServicePdfGenerationService;

    @Autowired
    private MessageHelper messageHelper;

    @Autowired
    private SpecificationRepository specificationRepository;

    @MockitoBean
    private DocumentationService documentationService;

    private static final Path MD_FILE = Path.of("build/generated/MD/test-doc.md");
    private static final Path PDF_FILE = Path.of("build/generated/MD/pdf/test-doc.pdf");
    private static final Path DOCX_FILE = Path.of("build/generated/MD/docx/test-doc.docx");

    @Test
    public void testGetServiceSpecificationWithUndefinedBroker() throws Exception {
        // Create EventGraphDTO with UNDEFINED broker type
        EventGraphDTO eventGraph = createEventGraphWithUndefinedBroker();
        
        // Find the service node ID
        UUID serviceNodeId = findServiceNodeId(eventGraph, "Undefined Broker Service");
        assertNotNull(serviceNodeId, "Could not find service node in the event graph");

        // Create the request object
        GetServiceSpecificationPostRequest request = new GetServiceSpecificationPostRequest();
        request.setEventGraph(eventGraph);
        request.setServiceNodeId(serviceNodeId);

        // Convert request to JSON
        String requestJson = objectMapper.writeValueAsString(request);

        // Execute the request
        MvcResult result = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();

        // Parse the response
        String responseContent = result.getResponse().getContentAsString();
        JsonNode responseJson = objectMapper.readTree(responseContent);
        
        // Extract the specification string
        String specification = responseJson.get("specification").asText();
        assertNotNull(specification, "Specification should not be null");
        assertFalse(specification.isEmpty(), "Specification should not be empty");
        
        // Parse the specification as JSON to verify it contains the expected path
        JsonNode specJson = objectMapper.readTree(specification);
        
        // Verify the specification contains the undefined_broker path
        JsonNode paths = specJson.get("paths");
        assertNotNull(paths, "Paths should be present in specification");
        
        JsonNode undefinedBrokerPath = paths.get("/undefined_broker/topic1/Event1");
        assertNotNull(undefinedBrokerPath, "Should contain path /undefined_broker/topic1/Event1");
        
        // Verify it has a POST method
        JsonNode postMethod = undefinedBrokerPath.get("post");
        assertNotNull(postMethod, "Path should have POST method");
        
        System.out.println("Generated specification contains the expected undefined_broker path");
    }

    @Test
    public void testGetServiceSpecificationWithNullBrokerType() throws Exception {
        // Test with the specific request provided - topic with brokerType: null
        String requestJson = """
                {
                  "serviceNodeId": "1c3dcbd1-54f4-49c1-be72-f95d1653bac7",
                  "eventGraph": {
                    "name": "40d5fd4f-9e5a-448a-b449-479ea4093006",
                    "nodes": [
                      {
                        "id": "5b81ecd8-dcee-409e-a41b-8c9d3ca164fe",
                        "belongsToGraph": [],
                        "name": "Topic_0",
                        "type": "TOPIC",
                        "brokerType": null
                      },
                      {
                        "id": "1c3dcbd1-54f4-49c1-be72-f95d1653bac7",
                        "belongsToGraph": [],
                        "name": "Service_0",
                        "type": "SERVICE",
                        "brokerType": null
                      }
                    ],
                    "events": [
                      {
                        "id": "4bc9a400-fa94-415e-ab10-76266c2ccf79",
                        "name": "e",
                        "schema": "{\\"type\\": \\"object\\"}",
                        "eventDescription": "",
                        "tags": []
                      }
                    ],
                    "links": [
                      {
                        "id": "3865a957-6ac8-47c1-aa27-e8d2161a7cc9",
                        "fromId": "5b81ecd8-dcee-409e-a41b-8c9d3ca164fe",
                        "toId": "1c3dcbd1-54f4-49c1-be72-f95d1653bac7",
                        "group": "",
                        "eventId": "4bc9a400-fa94-415e-ab10-76266c2ccf79"
                      }
                    ],
                    "errors": [],
                    "tags": []
                  }
                }
                """;

        System.out.println("Testing getServiceSpecification with null brokerType");
        System.out.println("Request: " + requestJson);

        // Execute the request
        MvcResult result = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();

        // Parse the response
        String responseContent = result.getResponse().getContentAsString();
        System.out.println("Response: " + responseContent);
        
        JsonNode responseJson = objectMapper.readTree(responseContent);
        
        // Extract the specification string
        String specification = responseJson.get("specification").asText();
        assertNotNull(specification, "Specification should not be null");
        assertFalse(specification.isEmpty(), "Specification should not be empty");
        
        System.out.println("Generated specification: " + specification);
        
        // Parse the specification as JSON to verify its structure
        JsonNode specJson = objectMapper.readTree(specification);
        
        // Verify basic OpenAPI structure
        assertNotNull(specJson.get("openapi"), "Should have openapi version");
        assertNotNull(specJson.get("info"), "Should have info section");
        assertEquals("Service_0", specJson.get("info").get("title").asText(), "Service name should match");
        
        // Verify paths section exists
        JsonNode paths = specJson.get("paths");
        assertNotNull(paths, "Paths should be present in specification");
        
        // Since brokerType is null, it should be treated as undefined and generate /undefined_broker path
        JsonNode undefinedBrokerPath = paths.get("/undefined_broker/Topic_0/e");
        assertNotNull(undefinedBrokerPath, "Should contain path /undefined_broker/Topic_0/e for null brokerType");
        
        // Verify it has a POST method
        JsonNode postMethod = undefinedBrokerPath.get("post");
        assertNotNull(postMethod, "Path should have POST method");
        
        // Verify components section with schemas
        JsonNode components = specJson.get("components");
        assertNotNull(components, "Should have components section");
        
        JsonNode schemas = components.get("schemas");
        assertNotNull(schemas, "Should have schemas section");
        
        // Should have schema for event "e"
        JsonNode eventSchema = schemas.get("e");
        assertNotNull(eventSchema, "Should have schema for event 'e'");
        
        // Verify the schema has x-incoming extension
        JsonNode xIncoming = eventSchema.get("x-incoming");
        assertNotNull(xIncoming, "Event schema should have x-incoming extension");
        
        JsonNode topics = xIncoming.get("topics");
        assertNotNull(topics, "x-incoming should have topics array");
        assertTrue(topics.isArray(), "topics should be an array");
        assertEquals("Topic_0", topics.get(0).asText(), "Should reference Topic_0");
        
        System.out.println("Test completed successfully - null brokerType treated as undefined and generated /undefined_broker path");
    }

    private void test(String caseName, String serviceName) throws IOException, Exception {
        // Load event graph from test resources
        Resource eventGraphFile = new ClassPathResource("results/" + caseName + ".json");
        EventGraphDTO eventGraph = objectMapper.readValue(eventGraphFile.getInputStream(), EventGraphDTO.class);

        // Find a service node ID from the event graph
        UUID serviceNodeId = findServiceNodeId(eventGraph, serviceName);
        assertNotNull(serviceNodeId, "Could not find a service node in the event graph");

        // Create the request object
        GetServiceSpecificationPostRequest request = new GetServiceSpecificationPostRequest();
        request.setEventGraph(eventGraph);
        request.setServiceNodeId(serviceNodeId);

        // Convert request to JSON
        String requestJson = objectMapper.writeValueAsString(request);

        // Execute the request
        MvcResult result = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();
    }

    private UUID findServiceNodeId(EventGraphDTO eventGraph, String serviceName) {
        return eventGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.SERVICE && node.getName().equals(serviceName))
                .findFirst()
                .map(NodeDTO::getId)
                .orElse(null);
    }

    private EventGraphDTO createEventGraphWithUndefinedBroker() {
        EventGraphDTO eventGraph = new EventGraphDTO();
        eventGraph.setName("Test Graph with Undefined Broker");
        
        // Create service node
        UUID serviceNodeId = UUID.randomUUID();
        NodeDTO serviceNode = new NodeDTO();
        serviceNode.setId(serviceNodeId);
        serviceNode.setName("Undefined Broker Service");
        serviceNode.setType(NodeDTO.TypeEnum.SERVICE);
        serviceNode.setBelongsToGraph(List.of(serviceNodeId));
        
        // Create topic node with UNDEFINED broker type
        UUID topicNodeId = UUID.randomUUID();
        NodeDTO topicNode = new NodeDTO();
        topicNode.setId(topicNodeId);
        topicNode.setName("topic1");
        topicNode.setType(NodeDTO.TypeEnum.TOPIC);
        topicNode.setBrokerType(NodeDTO.BrokerTypeEnum.UNDEFINED);
        topicNode.setBelongsToGraph(List.of(serviceNodeId));
        
        // Create event
        UUID eventId = UUID.randomUUID();
        EventDTO event = new EventDTO();
        event.setId(eventId);
        event.setName("Event1");
        event.setSchema("{\"type\": \"object\", \"properties\": {\"message\": {\"type\": \"string\"}}}");
        
        // Create link from topic to service (incoming message)
        UUID linkId = UUID.randomUUID();
        LinkDTO link = new LinkDTO();
        link.setId(linkId);
        link.setFromId(topicNodeId);
        link.setToId(serviceNodeId);
        link.setEventId(eventId);
        
        // Set up the graph
        List<NodeDTO> nodes = new ArrayList<>();
        nodes.add(serviceNode);
        nodes.add(topicNode);
        eventGraph.setNodes(nodes);
        
        List<EventDTO> events = new ArrayList<>();
        events.add(event);
        eventGraph.setEvents(events);
        
        List<LinkDTO> links = new ArrayList<>();
        links.add(link);
        eventGraph.setLinks(links);
        
        return eventGraph;
    }

    //////////////////////////////////////////--- GenerateAllServicePdf ---/////////////////////////////////////////


    @Test
    void testGeneratePdfForMultipleServices() throws Exception {
        UUID service1Id = UUID.randomUUID();
        UUID service2Id = UUID.randomUUID();
        UUID topic1Id = UUID.randomUUID();
        UUID topic2Id = UUID.randomUUID();
        UUID event1Id = UUID.randomUUID();
        UUID event2Id = UUID.randomUUID();

        NodeDTO service1 = new NodeDTO()
                .id(service1Id).name("ServiceNode1").type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(List.of(service1Id));

        NodeDTO service2 = new NodeDTO()
                .id(service2Id).name("ServiceNode2").type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(List.of(service2Id));

        NodeDTO topic1 = new NodeDTO()
                .id(topic1Id).name("TopicNode1").type(NodeDTO.TypeEnum.TOPIC)
                .belongsToGraph(List.of(service1Id));

        NodeDTO topic2 = new NodeDTO()
                .id(topic2Id).name("TopicNode2").type(NodeDTO.TypeEnum.TOPIC)
                .belongsToGraph(List.of(service2Id));

        EventDTO event1 = new EventDTO().id(event1Id).name("Event1").schema("{ \"type\": \"string\" }");
        EventDTO event2 = new EventDTO().id(event2Id).name("Event2").schema("{ \"type\": \"string\" }");

        LinkDTO link1 = new LinkDTO().fromId(service1Id).toId(topic1Id).eventId(event1Id);
        LinkDTO link2 = new LinkDTO().fromId(service2Id).toId(topic2Id).eventId(event2Id);

        EventGraphDTO graph = new EventGraphDTO()
                .name("TestGraph")
                .nodes(List.of(service1, service2, topic1, topic2))
                .events(List.of(event1, event2))
                .links(List.of(link1, link2));

        String graphJson = objectMapper.writeValueAsString(graph);

        byte[] fakePdf = "FAKE_PDF_CONTENT".repeat(1000).getBytes(StandardCharsets.UTF_8);
        AllServicePdf dummy = new AllServicePdf(Map.of("ServiceNode1.md", "# ServiceNode1", "ServiceNode2.md", "# ServiceNode2"), fakePdf);
        when(allServicePdfGenerationService.generateAllServicesPDF(any())).thenReturn(dummy);

        var result = mockMvc.perform(post("/generateAllServicePdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(graphJson))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andReturn();

        byte[] pdfBytes = result.getResponse().getContentAsByteArray();
        assertThat(pdfBytes).isNotEmpty();
        assertThat(pdfBytes.length).isGreaterThan(5000);

        File outFile = new File("build/generated/AllServicePDF/test-output.pdf");
        outFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(pdfBytes);
        }
        log.info("Saved test pdf to: {}", outFile.getAbsolutePath());
    }

    @Test
    void testGeneratePdfForMultipleServicesFileWithMock() throws Exception {
        File jsonFile = new File("src/test/resources/results/service_no_common_consume_topics_common_events_common_outgoing_topics_with_tags.json");
        EventGraphDTO graph = objectMapper.readValue(jsonFile, EventGraphDTO.class);

        byte[] fakePdf = "FAKE_PDF_CONTENT".repeat(1000).getBytes(StandardCharsets.UTF_8);
        Map<String, String> fakeMdFiles = Map.of(
                "ServiceNode1.md", "# ServiceNode1 Markdown Content",
                "ServiceNode2.md", "# ServiceNode2 Markdown Content"
        );
        AllServicePdf fakeAllServicePdf = new AllServicePdf(fakeMdFiles, fakePdf);

        when(allServicePdfGenerationService.generateAllServicesPDF(any(EventGraphDTO.class)))
                .thenReturn(fakeAllServicePdf);

        String graphJson = objectMapper.writeValueAsString(graph);

        var result = mockMvc.perform(post("/generateAllServicePdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(graphJson))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andReturn();

        byte[] pdfBytes = result.getResponse().getContentAsByteArray();

        assertThat(pdfBytes).isNotEmpty();
        assertThat(new String(pdfBytes, StandardCharsets.UTF_8)).startsWith("FAKE_PDF_CONTENT");

        File outFile = new File("build/generated/AllServicePDF/test-output-mock.pdf");
        outFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(pdfBytes);
        }
        log.info("Сохранён моковый PDF в {}", outFile.getAbsolutePath());
    }

    @Test
    void shouldGeneratePdfSuccessfullyWithMultipleHttpNodes() throws Exception {
        UUID serviceId = UUID.randomUUID();
        UUID http1Id = UUID.randomUUID();
        UUID http2Id = UUID.randomUUID();
        UUID topicId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        NodeDTO service = new NodeDTO()
                .id(serviceId)
                .name("MyService")
                .type(NodeDTO.TypeEnum.SERVICE)
                .belongsToGraph(List.of(serviceId));

        NodeDTO http1 = new NodeDTO()
                .id(http1Id)
                .name("Http1")
                .type(NodeDTO.TypeEnum.HTTP)
                .belongsToGraph(List.of(serviceId));

        NodeDTO http2 = new NodeDTO()
                .id(http2Id)
                .name("Http2")
                .type(NodeDTO.TypeEnum.HTTP)
                .belongsToGraph(List.of(serviceId));

        NodeDTO topic = new NodeDTO()
                .id(topicId)
                .name("MyTopic")
                .type(NodeDTO.TypeEnum.TOPIC)
                .belongsToGraph(List.of(serviceId));

        EventDTO event = new EventDTO()
                .id(eventId)
                .name("MyEvent")
                .schema("{ \"type\": \"string\" }");

        LinkDTO linkToHttp1 = new LinkDTO()
                .fromId(serviceId)
                .toId(http1Id)
                .tags(Set.of("calls"));

        LinkDTO linkToHttp2 = new LinkDTO()
                .fromId(serviceId)
                .toId(http2Id)
                .tags(Set.of("invokes"));

        LinkDTO linkToTopic = new LinkDTO()
                .fromId(serviceId)
                .toId(topicId)
                .eventId(eventId);

        EventGraphDTO graph = new EventGraphDTO()
                .name("GraphWithMultipleHttp")
                .nodes(List.of(service, http1, http2, topic))
                .events(List.of(event))
                .links(List.of(linkToHttp1, linkToHttp2, linkToTopic));

        byte[] fakePdf = "PDF".getBytes();

        AllServicePdf fakeDocs = new AllServicePdf(
                Map.of(
                        "MyService_main.md", "# MyService\n\n[Спецификация](MyService_spec.md)",
                        "MyService_spec.md", "# Спецификация сервиса MyService\n```yaml\nopenapi: 3.0.0\ninfo:\n  title: MyService API\n```"
                ),
                fakePdf
        );

        when(allServicePdfGenerationService.generateAllServicesPDF(any(EventGraphDTO.class)))
                .thenReturn(fakeDocs);

        mockMvc.perform(post("/generateAllServicePdf")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(graph)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.containsString("attachment; filename=")))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(content().bytes(fakePdf));
    }

    //////////////////////////////////////////--- GenerateJsonSchema ---/////////////////////////////////////////

  @Test
    public void testGenerateMarkdownFromFileUuid() throws Exception {
        var resource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        UUID serviceUUID = UUID.fromString("12345678-90ab-cdef-1234-567890abcdef");
        graph = MarkdownSpecService.filterByServiceUUIDs(graph, Set.of(serviceUUID));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        ResponseEntity<GenerateMarkdownPost200Response> responseEntity = restTemplate.exchange(
                "/generateMarkdown",
                HttpMethod.POST,
                requestEntity,
                GenerateMarkdownPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GenerateMarkdownPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);
        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".md"))).isTrue();

        String fullMarkdownUrl = links.values().stream()
                .filter(link -> link.endsWith(".md"))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No markdown link found"));

        String fileId = null;
        int idx = fullMarkdownUrl.lastIndexOf("/download/markdown/");
        if (idx != -1) {
            String after = fullMarkdownUrl.substring(idx + "/download/markdown/".length());
            fileId = after.replace(".md", "");
        }

        if (fileId == null) {
            throw new RuntimeException("Cannot extract fileId from markdown URL: " + fullMarkdownUrl);
        }

        String downloadUrl = "/download/markdown/" + fileId + ".md";

        ResponseEntity<String> markdownResponse = restTemplate.getForEntity(downloadUrl, String.class);
        AssertionsForClassTypes.assertThat(markdownResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

        String markdownContent = markdownResponse.getBody();
        AssertionsForClassTypes.assertThat(markdownContent).isNotNull();

        Path targetPath = Paths.get("build/generated/MD/test-doc.md");
        Files.createDirectories(targetPath.getParent());
        Files.writeString(targetPath, markdownContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    @Test
    public void testGenerateMarkdownFromFile() throws Exception {
        var resource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        ResponseEntity<GenerateMarkdownPost200Response> responseEntity = restTemplate.exchange(
                "/generateMarkdown",
                HttpMethod.POST,
                requestEntity,
                GenerateMarkdownPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GenerateMarkdownPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);

        log.info("Полученные downloadLinks:");
        for (Map.Entry<String, String> entry : links.entrySet()) {
            log.info("Файл: {}, Ссылка: {}", entry.getKey(), entry.getValue());
        }

        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".md"))).isTrue();

        Path targetDir = Paths.get("build/generated/MD");
        Files.createDirectories(targetDir);

        for (Map.Entry<String, String> entry : links.entrySet()) {
            String fileName = entry.getKey();
            String fullUrl = entry.getValue();

            int idx = fullUrl.lastIndexOf("/download/markdown/");
            if (idx == -1) {
                throw new RuntimeException("Cannot extract fileId from markdown URL: " + fullUrl);
            }

            String after = fullUrl.substring(idx + "/download/markdown/".length());
            String fileId = after.replace(".md", "");

            String downloadUrl = "/download/markdown/" + fileId + ".md";

            log.info("Попытка загрузить файл по ссылке: {} (fileId={})", downloadUrl, fileId);

            ResponseEntity<String> markdownResponse = restTemplate.getForEntity(downloadUrl, String.class);

            log.info("HTTP-статус для {}: {}", downloadUrl, markdownResponse.getStatusCode());

            if (!markdownResponse.getStatusCode().is2xxSuccessful()) {
                log.error("Не удалось получить файл. Ответ сервера: {}", markdownResponse.getStatusCode());
                fail("Не удалось скачать файл: " + downloadUrl);
            }

            String markdownContent = markdownResponse.getBody();
            AssertionsForClassTypes.assertThat(markdownContent).isNotNull();

//            Path targetPath = targetDir.resolve(fileName);
//            Files.writeString(targetPath, markdownContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        }
    }

    @Test
    public void testGenerateDocxFromFileui() throws Exception {
        var resource = new ClassPathResource("uigraph.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        String serviceId1 = "38f03412-45ee-49bd-aa99-72650f887f18";
        String serviceId2 = "bd9a9202-aae4-4667-aa48-39d847937366";

        String url = "/generateDocx?serviceIds=" + serviceId1 + "&serviceIds=" + serviceId2;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        ResponseEntity<GenerateDocxPost200Response> responseEntity = restTemplate.exchange(
                url,
                HttpMethod.POST,
                requestEntity,
                GenerateDocxPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GenerateDocxPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);
        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".docx"))).isTrue();

        String fullDocxUrl = links.values().stream()
                .filter(link -> link.endsWith(".docx"))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No DOCX link found"));

        String fileId = null;
        int idx = fullDocxUrl.lastIndexOf("/download/docx/");
        if (idx != -1) {
            String after = fullDocxUrl.substring(idx + "/download/docx/".length());
            fileId = after.replace(".docx", "");
        }

        if (fileId == null) {
            throw new RuntimeException("Cannot extract fileId from DOCX URL: " + fullDocxUrl);
        }

        String downloadUrl = "/download/docx/" + fileId + ".docx";

        ResponseEntity<byte[]> docxResponse = restTemplate.exchange(
                downloadUrl,
                HttpMethod.GET,
                null,
                byte[].class
        );

        AssertionsForClassTypes.assertThat(docxResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        byte[] docxContent = docxResponse.getBody();
        AssertionsForClassTypes.assertThat(docxContent).isNotNull();
        AssertionsForClassTypes.assertThat(docxContent.length).isGreaterThan(0);

        Path targetPath = Paths.get("build/generated/DOCX/test-doc.docx");
        Files.createDirectories(targetPath.getParent());
        Files.write(targetPath, docxContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

        System.out.println("DOCX file saved at: " + targetPath.toAbsolutePath());
    }

    @Test
    public void testGenerateDocxFromFile() throws Exception {
        var resource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        ResponseEntity<GenerateDocxPost200Response> responseEntity = restTemplate.exchange(
                "/generateDocx",
                HttpMethod.POST,
                requestEntity,
                GenerateDocxPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GenerateDocxPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);
        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".docx"))).isTrue();

        String fullDocxUrl = links.values().stream()
                .filter(link -> link.endsWith(".docx"))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No DOCX link found"));

        String fileId = null;
        int idx = fullDocxUrl.lastIndexOf("/download/docx/");
        if (idx != -1) {
            String after = fullDocxUrl.substring(idx + "/download/docx/".length());
            fileId = after.replace(".docx", "");
        }

        if (fileId == null) {
            throw new RuntimeException("Cannot extract fileId from DOCX URL: " + fullDocxUrl);
        }

        String downloadUrl = "/download/docx/" + fileId + ".docx";

        ResponseEntity<byte[]> docxResponse = restTemplate.exchange(
                downloadUrl,
                HttpMethod.GET,
                null,
                byte[].class
        );

        AssertionsForClassTypes.assertThat(docxResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        byte[] docxContent = docxResponse.getBody();
        AssertionsForClassTypes.assertThat(docxContent).isNotNull();
        AssertionsForClassTypes.assertThat(docxContent.length).isGreaterThan(0);

        Path targetPath = Paths.get("build/generated/DOCX/test-doc.docx");
        Files.createDirectories(targetPath.getParent());
        Files.write(targetPath, docxContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    @Test
    public void testGenerateDocxFromFileUuid() throws Exception {
        var resource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        UUID serviceUUID = UUID.fromString("12345678-90ab-cdef-1234-567890abcdef");
        graph = MarkdownSpecService.filterByServiceUUIDs(graph, Set.of(serviceUUID));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        ResponseEntity<GenerateDocxPost200Response> responseEntity = restTemplate.exchange(
                "/generateDocx",
                HttpMethod.POST,
                requestEntity,
                GenerateDocxPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GenerateDocxPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);
        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".docx"))).isTrue();

        String fullDocxUrl = links.values().stream()
                .filter(link -> link.endsWith(".docx"))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No DOCX link found"));

        String fileId = null;
        int idx = fullDocxUrl.lastIndexOf("/download/docx/");
        if (idx != -1) {
            String after = fullDocxUrl.substring(idx + "/download/docx/".length());
            fileId = after.replace(".docx", "");
        }

        if (fileId == null) {
            throw new RuntimeException("Cannot extract fileId from DOCX URL: " + fullDocxUrl);
        }

        String downloadUrl = "/download/docx/" + fileId + ".docx";

        ResponseEntity<byte[]> docxResponse = restTemplate.exchange(
                downloadUrl,
                HttpMethod.GET,
                null,
                byte[].class
        );

        AssertionsForClassTypes.assertThat(docxResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        byte[] docxContent = docxResponse.getBody();
        AssertionsForClassTypes.assertThat(docxContent).isNotNull();
        AssertionsForClassTypes.assertThat(docxContent.length).isGreaterThan(0);

        Path targetPath = Paths.get("build/generated/DOCX/test-doc.docx");
        Files.createDirectories(targetPath.getParent());
        Files.write(targetPath, docxContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    @Test
    public void testGeneratePdfFromFile() throws Exception {
        var resource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        ResponseEntity<GeneratePdfPost200Response> responseEntity = restTemplate.exchange(
                "/generatePdf",
                HttpMethod.POST,
                requestEntity,
                GeneratePdfPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GeneratePdfPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);
        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".pdf"))).isTrue();

        String fullPdfUrl = links.values().stream()
                .filter(link -> link.endsWith(".pdf"))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No PDF link found"));

        String fileId = null;
        int idx = fullPdfUrl.lastIndexOf("/download/pdf/");
        if (idx != -1) {
            String after = fullPdfUrl.substring(idx + "/download/pdf/".length());
            fileId = after.replace(".pdf", "");
        }

        if (fileId == null) {
            throw new RuntimeException("Cannot extract fileId from PDF URL: " + fullPdfUrl);
        }

        String downloadUrl = "/download/pdf/" + fileId + ".pdf";

        ResponseEntity<byte[]> pdfResponse = restTemplate.exchange(
                downloadUrl,
                HttpMethod.GET,
                null,
                byte[].class
        );

        AssertionsForClassTypes.assertThat(pdfResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        byte[] pdfContent = pdfResponse.getBody();
        AssertionsForClassTypes.assertThat(pdfContent).isNotNull();
        AssertionsForClassTypes.assertThat(pdfContent.length).isGreaterThan(0);

        Path targetPath = Paths.get("build/generated/PDF/test-pdf.pdf");
        Files.createDirectories(targetPath.getParent());
        Files.write(targetPath, pdfContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    @Test
    public void testGeneratePdfFromFileUuid() throws Exception {
        var resource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics.json");
        String json = Files.readString(resource.getFile().toPath());
        EventGraphDTO graph = objectMapper.readValue(json, EventGraphDTO.class);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<EventGraphDTO> requestEntity = new HttpEntity<>(graph, headers);

        String serviceId = "12345678-90ab-cdef-1234-567890abcdef";
        String url = "/generatePdf?serviceIds=" + serviceId;

        ResponseEntity<GeneratePdfPost200Response> responseEntity = restTemplate.exchange(
                url,
                HttpMethod.POST,
                requestEntity,
                GeneratePdfPost200Response.class
        );

        AssertionsForClassTypes.assertThat(responseEntity.getStatusCode()).isEqualTo(HttpStatus.OK);

        GeneratePdfPost200Response response = responseEntity.getBody();
        AssertionsForClassTypes.assertThat(response).isNotNull();
        AssertionsForClassTypes.assertThat(response.getStatus()).isEqualTo("OK");

        Map<String, String> links = response.getDownloadLinks();
        AssertionsForClassTypes.assertThat(links).isNotNull();
        AssertionsForClassTypes.assertThat(links.size()).isGreaterThan(0);
        AssertionsForClassTypes.assertThat(links.values().stream().anyMatch(link -> link.endsWith(".pdf"))).isTrue();

        String fullPdfUrl = links.values().stream()
                .filter(link -> link.endsWith(".pdf"))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("No PDF link found"));

        String fileId = null;
        int idx = fullPdfUrl.lastIndexOf("/download/pdf/");
        if (idx != -1) {
            String after = fullPdfUrl.substring(idx + "/download/pdf/".length());
            fileId = after.replace(".pdf", "");
        }

        if (fileId == null) {
            throw new RuntimeException("Cannot extract fileId from PDF URL: " + fullPdfUrl);
        }

        String downloadUrl = "/download/pdf/" + fileId + ".pdf";

        ResponseEntity<byte[]> pdfResponse = restTemplate.exchange(
                downloadUrl,
                HttpMethod.GET,
                null,
                byte[].class
        );

        AssertionsForClassTypes.assertThat(pdfResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        byte[] pdfContent = pdfResponse.getBody();
        AssertionsForClassTypes.assertThat(pdfContent).isNotNull();
        AssertionsForClassTypes.assertThat(pdfContent.length).isGreaterThan(0);

        Path targetPath = Paths.get("build/generated/PDF/test-pdf.pdf");
        Files.createDirectories(targetPath.getParent());
        Files.write(targetPath, pdfContent, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

//    @Test
//    public void testMarkdownToPdfAndDocx() throws Exception {
//        Files.createDirectories(PDF_FILE.getParent());
//        Files.createDirectories(DOCX_FILE.getParent());
//
//        String markdown = Files.readString(MD_FILE, StandardCharsets.UTF_8);
//        List<String> markdownList = List.of(markdown);
//
//        String xhtml = ConvertMDService.mergeMarkdownToValidXhtml(markdownList);
//
//        ConvertMDService.validateXhtml(xhtml);
//
//        try (OutputStream pdfOut = new FileOutputStream(PDF_FILE.toFile())) {
//            ConvertMDService.htmlToPdf(xhtml, pdfOut);
//        }
//
//        try (OutputStream docxOut = new FileOutputStream(DOCX_FILE.toFile())) {
//            ConvertMDService.htmlToDocx(xhtml, docxOut);
//        }
//
//        assertTrue(Files.exists(PDF_FILE), "PDF файл не создан");
//        assertTrue(Files.exists(DOCX_FILE), "DOCX файл не создан");
//    }

    //////////////////////////////////////////--- GenerateSpec ---/////////////////////////////////////////


    private void testEventGraph(String caseName, String expectedErrorMessage) throws Exception {
        Resource fileResource = new ClassPathResource(caseName + ".json");
        assertNotNull(fileResource);

        String fileContent = new String(Files.readAllBytes(fileResource.getFile().toPath()), StandardCharsets.UTF_8);
        EventGraphDTO eventGraph = objectMapper.readValue(fileContent, EventGraphDTO.class);

        log.info("EventGraphDTO before validation: {}", eventGraph);

        AppCodeMessage validationResult = EventGraphDTOValidator.validateEventGraph(eventGraph);

        if (validationResult == null) {
            log.info("Validation passed successfully.");
        } else {
            log.error("Validation error: {}", validationResult);

            log.info("Expected error message: {}", expectedErrorMessage);
            log.info("Actual error message: {}", messageHelper.getMessage(validationResult.getEnumItem().getMessageKey(),
                    validationResult.getArgs()));

            assertEquals(expectedErrorMessage, messageHelper.getMessage(validationResult.getEnumItem().getMessageKey(),
                            validationResult.getArgs()),
                    "Ошибка валидации не совпадает с ожидаемой. Ожидалось: " + expectedErrorMessage + " но получено: " + validationResult);
        }
    }


    @Test
    public void testGenerateSpecPostWithServiceNoCommonConsumeTopics() throws Exception {
        Resource fileResource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        assertNotNull(fileResource, "Файл service_no_common_consume_topics_common_events_common_events_common_outgoing_topics_2.json не найден!");

        String fileContent = new String(Files.readAllBytes(fileResource.getFile().toPath()), StandardCharsets.UTF_8);

        MvcResult result = mockMvc.perform(post("/generateSpec")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fileContent))
                .andExpect(status().isOk()) // 200 OK
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").isNotEmpty())
                .andExpect(jsonPath("$.downloadLinks.*").exists())
                .andExpect(jsonPath("$.downloadLinks.*", Matchers.hasSize(Matchers.greaterThanOrEqualTo(1))))
                .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        log.info("Full JSON response:\n{}", jsonResponse);
    }

    @Test
    public void testGenerateSpecPostWithServiceNoCommonConsumeTopics_YAML() throws Exception {
        Resource fileResource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        assertNotNull(fileResource, "Файл service_no_common_consume_topics_common_events_common_outgoing_topics_2.json не найден!");

        String fileContent = new String(Files.readAllBytes(fileResource.getFile().toPath()), StandardCharsets.UTF_8);

        MvcResult result = mockMvc.perform(post("/generateSpec?format=yaml")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fileContent))
                .andExpect(status().isOk()) // 200 OK
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").isNotEmpty())
                .andExpect(jsonPath("$.downloadLinks.*").exists())
                .andExpect(jsonPath("$.downloadLinks.*", Matchers.hasSize(Matchers.greaterThanOrEqualTo(1))))
                .andExpect(jsonPath("$.downloadLinks.*", Matchers.everyItem(Matchers.endsWith(".yaml")))) // Проверяем окончание на .yaml
                .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        log.info("Full JSON response (YAML format):\n{}", jsonResponse);
    }

    @Test
    public void testGenerateSpecPostWithServiceNoCommonConsumeTopics_YAML1() throws Exception {
        Resource fileResource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        assertNotNull(fileResource, "Файл service_no_common_consume_topics_common_events_common_outgoing_topics_2.json не найден!");

        String fileContent = new String(Files.readAllBytes(fileResource.getFile().toPath()), StandardCharsets.UTF_8);

        MvcResult result = mockMvc.perform(post("/generateSpec?format=yaml")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fileContent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").exists())
                .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        log.info("Full JSON response (YAML format):\n{}", jsonResponse);

        JsonNode rootNode = new ObjectMapper().readTree(jsonResponse);
        JsonNode downloadLinksNode = rootNode.path("downloadLinks");

        assertTrue(downloadLinksNode.isObject() && downloadLinksNode.size() > 0, "downloadLinks должен содержать хотя бы одну ссылку");

        Iterator<JsonNode> values = downloadLinksNode.elements();
        assertTrue(values.hasNext(), "downloadLinks должен содержать хотя бы одну ссылку");
        String yamlDownloadUrl = values.next().asText();
        log.info("Download URL: {}", yamlDownloadUrl);

        mockMvc.perform(get(yamlDownloadUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/x-yaml"))
                .andExpect(header().string("Content-Disposition", Matchers.containsString(".yaml")))
                .andExpect(content().string(Matchers.not(Matchers.isEmptyOrNullString())));
    }

    @Test
    public void testGenerateSpecPostWithServiceNoCommonConsumeTopics_JSON() throws Exception {
        Resource fileResource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        assertNotNull(fileResource, "Файл service_no_common_consume_topics_common_events_common_outgoing_topics_2.json не найден!");

        String fileContent = new String(Files.readAllBytes(fileResource.getFile().toPath()), StandardCharsets.UTF_8);

        MvcResult result = mockMvc.perform(post("/generateSpec?format=json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fileContent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").exists())
                .andReturn();

        String jsonResponse = result.getResponse().getContentAsString();
        log.info("Full JSON response (JSON format):\n{}", jsonResponse);

        JsonNode rootNode = new ObjectMapper().readTree(jsonResponse);
        JsonNode downloadLinksNode = rootNode.path("downloadLinks");

        assertTrue(downloadLinksNode.isObject() && downloadLinksNode.size() > 0, "downloadLinks должен содержать хотя бы одну ссылку");

        Iterator<JsonNode> values = downloadLinksNode.elements();
        assertTrue(values.hasNext(), "downloadLinks должен содержать хотя бы одну ссылку");
        String jsonDownloadUrl = values.next().asText();
        log.info("Download URL: {}", jsonDownloadUrl);

        mockMvc.perform(get(jsonDownloadUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Content-Disposition", Matchers.containsString(".json")))
                .andExpect(content().string(Matchers.not(Matchers.isEmptyOrNullString())));
    }

    @Test
    void shouldAddServiceAndGenerateSpecContainingHttpInfoFromGeneratedFile() throws Exception {
        String jsonSpec = Files.readString(
                Paths.get("src/test/resources/specs/json/consume_one_event_service_with_http.json"),
                StandardCharsets.UTF_8
        );

        ObjectMapper mapper = new ObjectMapper();
        EventGraphDTO emptyGraph = new EventGraphDTO();
        String emptyGraphJson = mapper.writeValueAsString(emptyGraph);

        MockMultipartFile specFile = new MockMultipartFile(
                "files",
                "spec.json",
                MediaType.APPLICATION_JSON_VALUE,
                jsonSpec.getBytes(StandardCharsets.UTF_8)
        );
        MockMultipartFile graphPart = new MockMultipartFile(
                "eventGraph",
                "",
                MediaType.APPLICATION_JSON_VALUE,
                emptyGraphJson.getBytes(StandardCharsets.UTF_8)
        );

        MvcResult addResult = mockMvc.perform(multipart("/addServiceToGraph")
                        .file(specFile)
                        .file(graphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andReturn();

        String updatedGraphJson = addResult.getResponse().getContentAsString();

        MvcResult genResult = mockMvc.perform(post("/generateSpec?format=json")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatedGraphJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").exists())
                .andReturn();

        String responseJson = genResult.getResponse().getContentAsString();
        JsonNode jsonNode = mapper.readTree(responseJson);

        JsonNode downloadLinksNode = jsonNode.get("downloadLinks");
        assertTrue(downloadLinksNode.isObject() && downloadLinksNode.size() > 0, "downloadLinks должен содержать хотя бы одну ссылку");

        Iterator<JsonNode> values = downloadLinksNode.elements();
        assertTrue(values.hasNext(), "downloadLinks должен содержать хотя бы одну ссылку");
        String link = values.next().asText();

        MvcResult fileResult = mockMvc.perform(get(link))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Content-Disposition", Matchers.containsString(".json")))
                .andExpect(content().string(Matchers.not(Matchers.isEmptyOrNullString())))
                .andReturn();

        String fileContent = fileResult.getResponse().getContentAsString();

        Path outputPath = Paths.get("src/test/resources/httpinf/generatedSpec.json");
        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, fileContent, StandardCharsets.UTF_8);
    }

    @Test
    public void testGenerateAndDownloadSpecification() throws Exception {
        Resource fileResource = new ClassPathResource("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2.json");
        assertNotNull(fileResource, "Файл не найден!");

        String fileContent = new String(Files.readAllBytes(fileResource.getFile().toPath()), StandardCharsets.UTF_8);

        MvcResult generateResult = mockMvc.perform(post("/generateSpec")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(fileContent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").isNotEmpty())
                .andExpect(jsonPath("$.downloadLinks.*", Matchers.hasSize(Matchers.greaterThanOrEqualTo(1))))
                .andReturn();

        String jsonResponse = generateResult.getResponse().getContentAsString();
        log.info("POST /generateSpec response: {}", jsonResponse);

        JsonNode rootNode = new ObjectMapper().readTree(jsonResponse);
        String downloadUrl = rootNode.path("downloadLinks").elements().next().asText();
        log.info("Download URL: {}", downloadUrl);

        String fileId = downloadUrl.substring(downloadUrl.lastIndexOf("/") + 1, downloadUrl.lastIndexOf(".json"));
        log.info("Extracted fileId: {}", fileId);

        Specification specification = specificationRepository.findById(fileId)
                .orElseThrow(() -> new RuntimeException("Specification not found in DB"));

        Clob specClob = specification.getSpecFile();
        String expectedJson = specClob.getSubString(1, (int) specClob.length());
        log.info("Expected JSON from DB (ID: {}): {}", fileId, expectedJson);

        mockMvc.perform(get(downloadUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"" + fileId + ".json\""))
                .andExpect(content().string(expectedJson));
    }

    private void runFullSpecTest(String resourcePath) throws Exception {
        String filename = Paths.get(resourcePath).getFileName().toString();

        MockMultipartFile filePart = loadSpecFile(resourcePath, filename);

        String emptyGraphJson = "{}";
        MockMultipartFile eventGraphPart = new MockMultipartFile(
                "eventGraph",
                "eventGraph.json",
                MediaType.APPLICATION_JSON_VALUE,
                emptyGraphJson.getBytes(StandardCharsets.UTF_8)
        );

        MvcResult addServiceResult = mockMvc.perform(multipart("/addServiceToGraph")
                        .file(filePart)
                        .file(eventGraphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andReturn();

        String updatedGraphJson = addServiceResult.getResponse().getContentAsString();

        MvcResult generateResult = mockMvc.perform(post("/generateSpec")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatedGraphJson)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OK"))
                .andExpect(jsonPath("$.downloadLinks").isNotEmpty())
                .andReturn();

        String jsonResponse = generateResult.getResponse().getContentAsString();

        JsonNode rootNode = new ObjectMapper().readTree(jsonResponse);
        String downloadUrl = rootNode.path("downloadLinks").elements().next().asText();

        int lastSlash = downloadUrl.lastIndexOf("/");
        int lastDot = downloadUrl.lastIndexOf(".");
        if (lastDot == -1 || lastDot < lastSlash) {
            lastDot = downloadUrl.length();
        }
        String fileId = downloadUrl.substring(lastSlash + 1, lastDot);

        Specification specification = specificationRepository.findById(fileId)
                .orElseThrow(() -> new RuntimeException("Specification not found in DB"));

        Clob specClob = specification.getSpecFile();
        String expectedJson = specClob.getSubString(1, (int) specClob.length());

        Path outputPath = Paths.get("src/test/resources/validate", fileId + ".json");
        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, expectedJson, StandardCharsets.UTF_8);

        try (InputStream originalInputStream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
            assertNotNull(originalInputStream, "Оригинальный файл не найден: " + resourcePath);
            String originalJson = new String(originalInputStream.readAllBytes(), StandardCharsets.UTF_8);

            ObjectMapper mapper = new ObjectMapper();
            JsonNode originalNode = mapper.readTree(originalJson);
            JsonNode generatedNode = mapper.readTree(expectedJson);

            if (!originalNode.equals(generatedNode)) {
                List<String> diffs = new ArrayList<>();
                compareJsonNodes("", originalNode, generatedNode, diffs);

                if (diffs.isEmpty()) {
                    System.out.println("Различий нет (структурно идентичные JSON).");
                    return;
                }

                StringBuilder diffOutput = new StringBuilder("Содержимое сгенерированного файла не совпадает с исходным JSON:\n");
                for (String diff : diffs) {
                    diffOutput.append(diff).append("\n");
                }

                diffs.forEach(System.out::println);
                Assertions.fail(diffOutput.toString());
            }

        } finally {
            if (Files.exists(outputPath)) {
                Files.delete(outputPath);
            }
        }
    }

    private MockMultipartFile loadSpecFile(String resourcePath, String filename) throws IOException {
        InputStream fileInputStream = getClass().getClassLoader().getResourceAsStream(resourcePath);
        assertNotNull(fileInputStream, "Файл не найден: " + resourcePath);

        return new MockMultipartFile(
                "files",
                filename,
                MediaType.APPLICATION_JSON_VALUE,
                fileInputStream
        );
    }


//    TODO: Fix Test
//    @Test
//    public void testConsumeOneEventServiceHttp() throws Exception {
//        runFullSpecTest("specs/json/consume_one_event_service_with_http.json");
//    }

    @Test
    public void testConsumeOneEventService() throws Exception {
        runFullSpecTest("specs/json/consume_one_event_service.json");
    }

    @Test
    public void testConsume_three_events_from_different_brokers_service() throws Exception {
        runFullSpecTest("specs/json/consume_three_events_from_different_brokers_service.json");
    }

    @Test
    public void testConsumeOneEventServiceXDocumentationFileLinks() throws Exception {
        runFullSpecTest("x-documentation-file-links/consume_one_event_service.json");
    }



    private void compareJsonNodes(String path, JsonNode expected, JsonNode actual, List<String> diffs) {
        if (expected == null && actual != null) {
            diffs.add(path + ": expected null, found " + actual);
            return;
        }
        if (expected != null && actual == null) {
            diffs.add(path + ": expected " + expected + ", found null");
            return;
        }
        if (!expected.getNodeType().equals(actual.getNodeType())) {
            diffs.add(path + ": node type mismatch. Expected " + expected.getNodeType() + ", found " + actual.getNodeType());
            return;
        }

        switch (expected.getNodeType()) {
            case OBJECT:
                Iterator<String> fieldNames = expected.fieldNames();
                while (fieldNames.hasNext()) {
                    String fieldName = fieldNames.next();
                    String currentPath = path + "/" + fieldName;

                    if ("x-axenapi-uuid".equals(fieldName)) {
                        continue;
                    }

                    JsonNode expectedChild = expected.get(fieldName);
                    JsonNode actualChild = actual.get(fieldName);

                    if (actualChild == null && !"x-axenapi-uuid".equals(fieldName)) {
                        diffs.add(currentPath + ": missing in actual");
                        continue;
                    }

                    compareJsonNodes(currentPath, expectedChild, actualChild, diffs);
                }

                Iterator<String> actualFields = actual.fieldNames();
                while (actualFields.hasNext()) {
                    String fieldName = actualFields.next();
                    if ("x-axenapi-uuid".equals(fieldName)) continue;
                    if (!expected.has(fieldName)) {
                        diffs.add(path + ": unexpected field in actual: " + fieldName);
                    }
                }
                break;

            case ARRAY:
                if (expected.size() != actual.size()) {
                    diffs.add(path + ": array size mismatch. Expected " + expected.size() + ", found " + actual.size());
                } else {
                    for (int i = 0; i < expected.size(); i++) {
                        compareJsonNodes(path + "[" + i + "]", expected.get(i), actual.get(i), diffs);
                    }
                }
                break;

            default:
                if (path.endsWith("/x-axenapi-uuid")) {
                    return;
                }
                if (!expected.equals(actual)) {
                    diffs.add(path + ": expected " + expected + ", found " + actual);
                }
        }
    }





    @Test
    public void testGenerateSpecPostWithValidGraph1() throws Exception {
        testEventGraph("results/consume_one_event_service",  null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph2() throws Exception {
        testEventGraph("results/consume_one_event_service1",  null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph3() throws Exception {
        testEventGraph("results/consume_one_event_service_with_http",  null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph4() throws Exception {
        testEventGraph("results/consume_three_events_from_different_brokers_service",  null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph5() throws Exception {
        testEventGraph("results/consume_three_events_from_different_brokers_service_no_group",  null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph6() throws Exception {
        testEventGraph("results/consume_three_events_from_different_brokers_service_no_x_incoming",  null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph7() throws Exception {
        testEventGraph("results/consume_two_events_in_one_topic", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph8() throws Exception {
        testEventGraph("results/consume_two_events_in_one_topic_no_group", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph9() throws Exception {
        testEventGraph("results/empty_at_all", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph10() throws Exception {
        testEventGraph("results/empty_service", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph11() throws Exception {
        testEventGraph("results/no_consumes_one_outgoing_no_broker_type_service", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph12() throws Exception {
        testEventGraph("results/no_consumes_outgoing_with_broker_type_service_same_name", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph13() throws Exception {
        testEventGraph("results/service_no_common_consume_topics_common_events_common_outgoing_topics", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph14() throws Exception {
        testEventGraph("results/service_no_common_consume_topics_common_events_common_outgoing_topics_1", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph15() throws Exception {
        testEventGraph("results/service_no_common_consume_topics_common_events_common_outgoing_topics_2", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph16() throws Exception {
        testEventGraph("results/service_no_common_consume_topics_common_events_common_outgoing_topics_with_tags", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph17() throws Exception {
        testEventGraph("addresult/consume_one_event_service&consume_one_event_service", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph18() throws Exception {
        testEventGraph("addresult/consume_one_event_service&consume_three_events_from_different_brokers_service&empty_service&no_consumes_one_outgoing_no_broker_type_service", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph19() throws Exception {
        testEventGraph("addresult/consume_one_event_service&service_no_common_consume_topics_common_events_common_outgoing_topics_2", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph20() throws Exception {
        testEventGraph("addresult/consume_three_events_from_different_brokers_service&service_no_common_consume_topics_common_events_common_outgoing_topics_1", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph21() throws Exception {
        testEventGraph("addresult/empty_at_all&consume_two_events_in_one_topic_no_group", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph22() throws Exception {
        testEventGraph("addresult/empty_service&empty_service", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph23() throws Exception {
        testEventGraph("addresult/no_consumes_outgoing_with_broker_type_service_same_name&no_consumes_outgoing_with_broker_type_service_same_name", null);
    }

    @Test
    public void testGenerateSpecPostWithValidGraph24() throws Exception {
        testEventGraph("validate/graph/graph_null_node", messageHelper.getMessage(RESP_ERROR_VALID_GRAPH_NULL_NODES.getMessageKey()));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph25() throws Exception {
        testEventGraph("validate/graph/graph_null_name", messageHelper.getMessage(RESP_ERROR_VALID_GRAPH_NAME_NULL.getMessageKey()));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph26() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_null_node_name", messageHelper.getMessage(RESP_ERROR_VALID_NODE_NAME_NULL.getMessageKey(), "a1b2c3d4-e5f6-7890-1234-567890abcdef"));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph27() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_null_node_id", messageHelper.getMessage(RESP_ERROR_VALID_NODE_IN_NULL.getMessageKey()));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph28() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_dublicate_node_id", messageHelper.getMessage(RESP_ERROR_VALID_NODE_ID_DUPLICATE.getMessageKey(), "00f3b3ca-b815-408c-afdc-b7ebd9ae2202"));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph29() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_event_no_id", messageHelper.getMessage(RESP_ERROR_VALID_EVENT_ID_NULL.getMessageKey()));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph30() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_dublicate_event_id", messageHelper.getMessage(RESP_ERROR_VALID_EVENT_ID_DUPLICATE.getMessageKey(), "c3d4e5f6-7890-1234-5678-90abcdef0123"));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph31() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_event_no_name", messageHelper.getMessage(RESP_ERROR_VALID_EVENT_NAME_NULL.getMessageKey(), "c3d4e5f6-7890-1234-5678-90abcdef0123"));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph32() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_event_no_shema", messageHelper.getMessage(RESP_ERROR_VALID_EVENT_SCHEMA_NULL.getMessageKey(), "430c8a18-dc63-4e09-bb91-47d5cabcc562"));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph33() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_missing_link_from", messageHelper.getMessage(RESP_ERROR_VALID_LINK_ID_FROM_NULL.getMessageKey()));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph34() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_missing_link_to", messageHelper.getMessage(RESP_ERROR_VALID_LINK_ID_TO_NULL.getMessageKey()));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph35() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_invalid_link_from", messageHelper.getMessage(RESP_ERROR_VALID_NODE_ID_FROM_NULL.getMessageKey(), "0d3b2d62-ea2e-443f-9133-ab223454ff31"));
    }

    @Test
    public void testGenerateSpecPostWithValidGraph36() throws Exception {
        testEventGraph("validate/graph/consume_one_event_service_with_invalid_link_to", messageHelper.getMessage(RESP_ERROR_VALID_NODE_ID_TO_NULL.getMessageKey(), "a1b2c3d4-e5f6-7890-1234-567890abcde4"));
    }

    @Test
    void testGenerateDocx_withParsedEventGraphDTO() throws Exception {
        String graphJson = """
    {
      "name": "eeaf818b-4def-4c4d-8579-5b6889601491",
      "nodes": [
        {
          "id": "06beeae9-be4c-45fe-800c-0ec1030efd4b",
          "name": "Service",
          "type": "SERVICE",
          "belongsToGraph": [],
          "brokerType": null
        },
        {
          "id": "0b9bec06-688f-4e0a-9165-beea064bb88b",
          "name": "Service",
          "type": "SERVICE",
          "belongsToGraph": [],
          "brokerType": null
        },
        {
          "id": "9c9edebb-803b-4900-8481-b8e4cc28a19c",
          "name": "Topic",
          "type": "TOPIC",
          "belongsToGraph": [],
          "brokerType": null
        },
        {
          "id": "13599a31-eaea-4d3b-86df-02108192a103",
          "name": "Topic",
          "type": "TOPIC",
          "belongsToGraph": [],
          "brokerType": null
        }
      ],
      "events": [
        {
          "id": "093a6d51-1b7f-48ad-8ee8-c9f1dea7e553",
          "name": "1",
          "schema": "{}",
          "eventDescription": "",
          "tags": []
        },
        {
          "id": "bb52c489-f748-41d6-aded-a1f35f0bc40c",
          "name": "2",
          "schema": "{}",
          "eventDescription": "",
          "tags": []
        }
      ],
      "links": [
        {
          "id": "b5cb5a23-339e-4d62-9694-22b3f4adccfe",
          "fromId": "06beeae9-be4c-45fe-800c-0ec1030efd4b",
          "toId": "9c9edebb-803b-4900-8481-b8e4cc28a19c",
          "eventId": "093a6d51-1b7f-48ad-8ee8-c9f1dea7e553"
        },
        {
          "id": "e6db23b6-8ad5-4501-a2d5-cb617a833d67",
          "fromId": "0b9bec06-688f-4e0a-9165-beea064bb88b",
          "toId": "13599a31-eaea-4d3b-86df-02108192a103",
          "eventId": "bb52c489-f748-41d6-aded-a1f35f0bc40c"
        }
      ],
      "errors": [],
      "tags": []
    }
    """;

        MvcResult result = mockMvc.perform(post("/generateDocx")
                        .param("serviceIds", "06beeae9-be4c-45fe-800c-0ec1030efd4b")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(graphJson))
                .andExpect(status().isOk())
                .andReturn();

        String responseJson = result.getResponse().getContentAsString();

        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode root = objectMapper.readTree(responseJson);
        JsonNode downloadLinksNode = root.get("downloadLinks");

        assertNotNull(downloadLinksNode, "Ответ не содержит 'downloadLinks'");
        Iterator<String> keys = downloadLinksNode.fieldNames();
        assertTrue(keys.hasNext(), "downloadLinks пуст");

        String fileName = keys.next();
        String downloadPath = downloadLinksNode.get(fileName).asText();

        String fileId = downloadPath.replaceAll(".*/download/docx/(.*)\\.docx", "$1");
        assertFalse(fileId.isBlank(), "fileId не должен быть пустым");

        MvcResult downloadResult = mockMvc.perform(get("/download/docx/" + fileId + ".docx"))
                .andExpect(status().isOk())
                .andReturn();

        byte[] fileBytes = downloadResult.getResponse().getContentAsByteArray();

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(fileBytes))) {
            ZipEntry entry = zis.getNextEntry();
            assertNotNull(entry, "DOCX-файл должен быть валидным ZIP-архивом");
        }

        File outFile = new File("build/generated/DOCX/" + fileId + ".docx");
        outFile.getParentFile().mkdirs();
        Files.write(outFile.toPath(), fileBytes);

        log.info("DOCX файл успешно сохранён: " + outFile.getAbsolutePath());
    }

    @Test
    void testGenerateDocx_withParsedEventGraphDTO1() throws Exception {
        ClassPathResource resource = new ClassPathResource("results/consume_one_event_service.json");
        String graphJson = Files.readString(resource.getFile().toPath());

        MvcResult result = mockMvc.perform(post("/generateDocx")
                        .param("serviceIds", "a1b2c3d4-e5f6-7890-1234-567890abcdef")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(graphJson))
                .andExpect(status().isOk())
                .andReturn();

        String responseJson = result.getResponse().getContentAsString();
        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode root = objectMapper.readTree(responseJson);
        JsonNode downloadLinksNode = root.get("downloadLinks");

        assertNotNull(downloadLinksNode, "Ответ не содержит 'downloadLinks'");
        Iterator<String> keys = downloadLinksNode.fieldNames();
        assertTrue(keys.hasNext(), "downloadLinks пуст");

        String fileName = keys.next();
        String downloadPath = downloadLinksNode.get(fileName).asText();

        String fileId = downloadPath.replaceAll(".*/download/docx/(.*)\\.docx", "$1");
        assertFalse(fileId.isBlank(), "fileId не должен быть пустым");

        MvcResult downloadResult = mockMvc.perform(get("/download/docx/" + fileId + ".docx"))
                .andExpect(status().isOk())
                .andReturn();

        byte[] fileBytes = downloadResult.getResponse().getContentAsByteArray();

        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(fileBytes))) {
            ZipEntry entry = zis.getNextEntry();
            assertNotNull(entry, "DOCX-файл должен быть валидным ZIP-архивом");
        }

        File outFile = new File("build/generated/DOCX/" + fileId + ".docx");
        outFile.getParentFile().mkdirs();
        Files.write(outFile.toPath(), fileBytes);

        log.info("DOCX файл успешно сохранён: " + outFile.getAbsolutePath());
    }

    //////////////////////////////////////////--- documentationPagesRenamePost ---/////////////////////////////////////////

    @Test
    void renamePage_serverError() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);

        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_ERROR_SERVER_RENAME_PAGE.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Server error: IO error");

        Mockito.when(documentationService.renamePage(Mockito.any(RenameDocumentPageRequest.class)))
                .thenThrow(new RuntimeException("IO error"));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest();
        request.setPage(pageRef);
        request.setNewName("Интеграция с CRM");

        mockMvc.perform(post("/documentation/pages/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Error while renaming: IO error"));
    }

    @Test
    void renamePage_success() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.anyString(),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenAnswer(invocation -> {
            String key = invocation.getArgument(0);
            Object[] args = invocation.getArgument(1);
            if (args != null && args.length > 0) {
                return key + ": " + args[0];
            }
            return key;
        });

        RenameDocumentPageResponse response = new RenameDocumentPageResponse();
        response.setRelativePath("docs/OrderService/Интеграция с CRM/Интеграция с CRM.md");

        Mockito.when(documentationService.renamePage(Mockito.any(RenameDocumentPageRequest.class)))
                .thenReturn(response);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest();
        request.setPage(pageRef);
        request.setNewName("Интеграция с CRM");

        mockMvc.perform(post("/documentation/pages/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Location", response.getRelativePath()))
                .andExpect(jsonPath("$.relativePath").value(response.getRelativePath()));
    }

    @Test
    void renamePage_pageNotFound() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_PAGE_NOT_FOUND.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Page not found");

        Mockito.when(documentationService.renamePage(Mockito.any(RenameDocumentPageRequest.class)))
                .thenThrow(new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", "OrderService/Интеграция")
                ));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest();
        request.setPage(pageRef);
        request.setNewName("Интеграция с CRM");

        mockMvc.perform(post("/documentation/pages/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Code: [70041], message: Page OrderService/Интеграция not found"));
    }

    @Test
    void renamePage_conflict() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_PAGE_CONFLICT.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenAnswer(invocation -> {
            Object[] args = invocation.getArgument(1);
            if (args != null && args.length > 0) {
                return "A page with name '" + args[0] + "' already exists";
            }
            return "A page with name {0} already exists";
        });

        Mockito.when(documentationService.renamePage(Mockito.any(RenameDocumentPageRequest.class)))
                .thenThrow(new PageConflictException(
                        AppCodeMessageKey.RESP_PAGE_CONFLICT,
                        Map.of("0", "Интеграция с CRM")
                ));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest();
        request.setPage(pageRef);
        request.setNewName("Интеграция с CRM");

        mockMvc.perform(post("/documentation/pages/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Code: [70042], message: A page with name Интеграция с CRM already exists"));
    }

    @Test
    void renamePage_invalidRequest() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_INVALID_NAME.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn(
                "Invalid page name: Некорректное имя. Only letters, digits, spaces and punctuation marks are allowed, except \\ / : * ? \" < > |"
        );

        Mockito.when(documentationService.renamePage(Mockito.any(RenameDocumentPageRequest.class)))
                .thenThrow(new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_NAME,
                        Map.of("0", "Некорректное имя")
                ));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        RenameDocumentPageRequest request = new RenameDocumentPageRequest();
        request.setPage(pageRef);
        request.setNewName("Интеграция<>");

        mockMvc.perform(post("/documentation/pages/rename")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.RESP_INVALID_NAME.getCode()))
                .andExpect(jsonPath("$.message").value(
                        "Code: [70044], message: Invalid page name: Некорректное имя. Only letters, digits, spaces and punctuation marks are allowed, except \\ / : * ? \" < > |"
                ));
    }

    //////////////////////////////////////////--- documentationPagesMovePost ---//////////////////////////////////////////

    @Test
    void movePage_success() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        MoveDocumentPageResponse response = new MoveDocumentPageResponse();
        response.setRelativePath("docs/NewSection/Интеграция/Интеграция.md");

        Mockito.when(documentationService.movePage(Mockito.any(MoveDocumentPageRequest.class)))
                .thenReturn(response);

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("NewSection");

        mockMvc.perform(post("/documentation/pages/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Location", response.getRelativePath()))
                .andExpect(jsonPath("$.relativePath").value(response.getRelativePath()));
    }

    @Test
    void movePage_pageNotFound() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_PAGE_NOT_FOUND.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Page not found");

        Mockito.when(documentationService.movePage(Mockito.any(MoveDocumentPageRequest.class)))
                .thenThrow(new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", "OrderService/Интеграция")
                ));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("NewSection");

        mockMvc.perform(post("/documentation/pages/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Code: [70041], message: Page OrderService/Интеграция not found"));
    }

    @Test
    void movePage_invalidRequest() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_INVALID_PATH.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Invalid path: ../hacked");

        Mockito.when(documentationService.movePage(Mockito.any(MoveDocumentPageRequest.class)))
                .thenThrow(new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", "../hacked")
                ));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("../hacked");

        mockMvc.perform(post("/documentation/pages/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.RESP_INVALID_PATH.getCode()))
                .andExpect(jsonPath("$.message").value(
                        "Code: [70043], message: Invalid path: ../hacked"));
    }

    @Test
    void movePage_serverError() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_ERROR_SERVER_MOVE_PAGE.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Error while moving: IO error");

        Mockito.when(documentationService.movePage(Mockito.any(MoveDocumentPageRequest.class)))
                .thenThrow(new RuntimeException("IO error"));

        DocumentPageRef pageRef = new DocumentPageRef();
        pageRef.setId(UUID.fromString("118f328f-6b8e-4983-94b8-c4c98bf14884"));
        pageRef.setRelativePath("OrderService/Интеграция");

        MoveDocumentPageRequest request = new MoveDocumentPageRequest();
        request.setPage(pageRef);
        request.setDestinationDirectory("NewSection");

        mockMvc.perform(post("/documentation/pages/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Error when moving the page: IO error"));
    }

    //////////////////////////////////////////--- documentationPagesDelete ---//////////////////////////////////////////

    @Test
    void deletePage_success() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        DeleteDocumentPageResponse response = new DeleteDocumentPageResponse();
        response.setParentHasChildren(true);

        Mockito.when(documentationService.deletePage(Mockito.any(DeleteDocumentPageRequest.class)))
                .thenReturn(response);

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("OrderService/Интеграция");

        mockMvc.perform(delete("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Parent-Has-Children", "true"))
                .andExpect(jsonPath("$.parentHasChildren").value(true));
    }

    @Test
    void deletePage_pageNotFound() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_PAGE_NOT_FOUND.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Page not found");

        Mockito.when(documentationService.deletePage(Mockito.any(DeleteDocumentPageRequest.class)))
                .thenThrow(new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", "OrderService/Интеграция")
                ));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("OrderService/Интеграция");

        mockMvc.perform(delete("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Code: [70041], message: Page OrderService/Интеграция not found"));
    }

    @Test
    void deletePage_invalidRequest() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_INVALID_PATH.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Invalid path: /absolute");

        Mockito.when(documentationService.deletePage(Mockito.any(DeleteDocumentPageRequest.class)))
                .thenThrow(new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", "/absolute")
                ));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("/absolute");

        mockMvc.perform(delete("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.RESP_INVALID_PATH.getCode()))
                .andExpect(jsonPath("$.message").value(
                        "Code: [70043], message: Invalid path: /absolute"));
    }

    @Test
    void deletePage_serverError() throws Exception {
        MessageSource mockSource = Mockito.mock(MessageSource.class);
        ReflectionTestUtils.setField(messageHelper, "staticMessageSource", mockSource);

        Mockito.when(mockSource.getMessage(
                Mockito.eq(AppCodeMessageKey.RESP_ERROR_SERVER_DELETE_PAGE.getMessageKey()),
                Mockito.<Object[]>any(),
                Mockito.any(Locale.class)
        )).thenReturn("Error while deleting: IO error");

        Mockito.when(documentationService.deletePage(Mockito.any(DeleteDocumentPageRequest.class)))
                .thenThrow(new RuntimeException("IO error"));

        DeleteDocumentPageRequest request = new DeleteDocumentPageRequest();
        request.setRelativePath("OrderService/Интеграция");

        mockMvc.perform(delete("/documentation/pages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.message").value("Error when deleting the page: IO error"));
    }

    @Test
    void testDocumentationPagesLinkPost_Success() throws Exception {
        UUID eventId = UUID.randomUUID();

        EventDTO event = EventDTO.builder()
                .id(eventId)
                .name("service-1")
                .schema("default-schema")
                .build();

        EventGraphDTO eventGraph = new EventGraphDTO();
        eventGraph.setEvents(Collections.singletonList(event));

        AddPageLinkRequest request = new AddPageLinkRequest();
        request.setObjectId(eventId.toString());
        request.setObjectType("event");
        request.setPagePath("docs/service-page");
        request.setEventGraph(eventGraph);

        when(documentationService.linkPageToGraph(any(AddPageLinkRequest.class)))
                .thenAnswer(invocation -> {
                    AddPageLinkRequest req = invocation.getArgument(0);
                    req.getEventGraph().getEvents().get(0)
                            .setRelatedPages(Collections.singleton(UUID.randomUUID()));
                    return req.getEventGraph();
                });

        mockMvc.perform(post("/documentation/pages/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].relatedPages").isNotEmpty());

        verify(documentationService, times(1)).linkPageToGraph(any(AddPageLinkRequest.class));
    }


    @Test
    void testDocumentationPagesLinkPost_PageNotFound() throws Exception {
        AddPageLinkRequest request = new AddPageLinkRequest();
        request.setObjectId("service-1");
        request.setObjectType("service");
        request.setPagePath("docs/non-existent-page");
        request.setEventGraph(new EventGraphDTO());

        when(documentationService.linkPageToGraph(any(AddPageLinkRequest.class)))
                .thenThrow(new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", "")
                ));

        mockMvc.perform(post("/documentation/pages/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new ObjectMapper().writeValueAsString(request)))
                .andExpect(status().isNotFound());

        verify(documentationService, times(1)).linkPageToGraph(any(AddPageLinkRequest.class));
    }

    @Test
    void testDocumentationPagesLinkPost_RuntimeException() throws Exception {
        AddPageLinkRequest request = new AddPageLinkRequest();
        request.setObjectId("service-1");
        request.setObjectType("service");
        request.setPagePath("docs/service-page");
        request.setEventGraph(new EventGraphDTO());

        when(documentationService.linkPageToGraph(any(AddPageLinkRequest.class)))
                .thenThrow(new RuntimeException("Unexpected error"));

        mockMvc.perform(post("/documentation/pages/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(new ObjectMapper().writeValueAsString(request)))
                .andExpect(status().isInternalServerError());

        verify(documentationService, times(1)).linkPageToGraph(any(AddPageLinkRequest.class));
    }

    @Test
    void testDocumentationPagesLinkPost_Success1() throws Exception {
        UUID eventId = UUID.randomUUID();

        EventDTO event = EventDTO.builder()
                .id(eventId)
                .name("service-1")
                .schema("default-schema")
                .build();

        EventGraphDTO eventGraph = new EventGraphDTO();
        eventGraph.setEvents(Collections.singletonList(event));

        AddPageLinkRequest request = new AddPageLinkRequest();
        request.setObjectId(eventId.toString());
        request.setObjectType("event");
        request.setPagePath("docs/service-page");
        request.setEventGraph(eventGraph);

        when(documentationService.linkPageToGraph(any(AddPageLinkRequest.class)))
                .thenAnswer(invocation -> {
                    AddPageLinkRequest req = invocation.getArgument(0);
                    EventGraphDTO g = req.getEventGraph();
                    g.getEvents().get(0).setRelatedPages(Collections.singleton(UUID.randomUUID()));
                    return g;
                });

        String responseJson = mockMvc.perform(post("/documentation/pages/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.events[0].relatedPages").isNotEmpty())
                .andExpect(jsonPath("$.events[0].id").value(eventId.toString()))
                .andExpect(jsonPath("$.events[0].name").value("service-1"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        EventGraphDTO resultGraph = objectMapper.readValue(responseJson, EventGraphDTO.class);
        EventDTO linkedEvent = resultGraph.getEvents().get(0);

        assertNotNull(linkedEvent.getRelatedPages());
        assertEquals(1, linkedEvent.getRelatedPages().size());
    }


    @Test
    void documentationPagesLinksValidatePost_success() throws Exception {
        ValidateLinksResponse resp = new ValidateLinksResponse();
        resp.setTotalLinks(10);
        resp.setBrokenLinks(2);
        resp.setIssues(List.of(
                new ValidateLinksResponseIssuesInner().pageId("11111111-1111-1111-1111-111111111111").objectId("bad").type("INVALID_UUID"),
                new ValidateLinksResponseIssuesInner().pageId("22222222-2222-2222-2222-222222222222").objectId(null).type("INDEX_READ_ERROR")
        ));

        when(documentationService.validateLinks()).thenReturn(resp);

        mockMvc.perform(post("/documentation/pages/links/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLinks").value(10))
                .andExpect(jsonPath("$.brokenLinks").value(2))
                .andExpect(jsonPath("$.issues").isArray())
                .andExpect(jsonPath("$.issues[0].type").value("INVALID_UUID"));

        verify(documentationService, times(1)).validateLinks();
    }

    @Test
    void documentationPagesLinksValidatePost_badRequest() throws Exception {
        when(documentationService.validateLinks())
                .thenThrow(new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED));

        mockMvc.perform(post("/documentation/pages/links/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.REPOSITORY_NOT_CLONED.getCode()));

        verify(documentationService, times(1)).validateLinks();
    }

    @Test
    void documentationPagesLinksValidatePost_unexpectedError() throws Exception {
        when(documentationService.validateLinks())
                .thenThrow(new RuntimeException("boom"));

        mockMvc.perform(post("/documentation/pages/links/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value("ERROR"))
                .andExpect(jsonPath("$.code").value(AppCodeMessageKey.RESP_UNEXPECTED_ERROR.getCode()));

        verify(documentationService, times(1)).validateLinks();
    }
}
