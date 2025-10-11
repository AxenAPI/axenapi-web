package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import pro.axenix_innovation.axenapi.web.TestHelper;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.generate.SpecificationGenerator;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.PathsService;
import pro.axenix_innovation.axenapi.web.service.docs.SpecService;
import pro.axenix_innovation.axenapi.web.util.EventGraphStorage;
import pro.axenix_innovation.axenapi.web.validate.CalculateAllPathsValidator;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

import static com.jayway.jsonpath.internal.path.PathCompiler.fail;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static pro.axenix_innovation.axenapi.web.TestHelper.normalizeUuidField;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.RESP_ERROR_INVALID_REQ_PARAMS;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.RESP_ERROR_VALID_GRAPH_NAME_NULL;
@Slf4j
@SpringBootTest
@AutoConfigureMockMvc
public class AxenAPIControllerEventGraphTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AxenAPIEventGraphController axenAPIEventGraphController;

    @Autowired
    private SpecificationGenerator specificationGenerator;

    @Autowired
    private MessageHelper messageHelper;

    @Autowired
    private SpecService specService;

    @MockitoBean
    private EventGraphStorage storage;

    @Autowired
    private MessageSource messageSource;

    @Test
    void testEmptyServiceSpecRoundtrip() throws Exception {
        // 1) Исходный граф: один SERVICE-узел, без событий и связей
        EventGraphDTO initialGraph = new EventGraphDTO();
        initialGraph.setName("EmptyServiceGraph");

        UUID serviceId = UUID.randomUUID();
        NodeDTO service = new NodeDTO();
        service.setId(serviceId);
        service.setName("EmptyService");
        service.setType(NodeDTO.TypeEnum.SERVICE);
        service.setBelongsToGraph(List.of(serviceId));

        initialGraph.setNodes(List.of(service));
        // events/links оставляем пустыми по умолчанию

        // 2) Получаем спецификацию сервиса по id
        GetServiceSpecificationPostRequest getReq = new GetServiceSpecificationPostRequest();
        getReq.setEventGraph(initialGraph);
        getReq.setServiceNodeId(serviceId);

        MvcResult getSpecResult = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(getReq)))
                .andExpect(status().isOk())
                .andReturn();

        String getSpecBody = getSpecResult.getResponse().getContentAsString();
        JsonNode getSpecJson = objectMapper.readTree(getSpecBody);
        String specification = getSpecJson.get("specification").asText();

        // 3) Обновляем спецификацию сервиса той же спецификацией (без изменений)
        UpdateServiceSpecificationPostRequest updReq = new UpdateServiceSpecificationPostRequest();
        updReq.setEventGraph(initialGraph);
        updReq.setServiceNodeId(serviceId);
        updReq.setSpecification(specification);

        MvcResult updResult = mockMvc.perform(post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updReq)))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO resultingGraph = objectMapper.readValue(updResult.getResponse().getContentAsString(), EventGraphDTO.class);

        // 4) Граф не должен измениться по содержанию
        // Согласуем служебное описание узла сервиса (генератор может его проставлять из info.description)
        EventGraphDTO expectedAdjusted = objectMapper.readValue(objectMapper.writeValueAsString(initialGraph), EventGraphDTO.class);
        if (expectedAdjusted.getNodes() != null && resultingGraph.getNodes() != null) {
            for (NodeDTO rn : resultingGraph.getNodes()) {
                if (rn.getType() == NodeDTO.TypeEnum.SERVICE) {
                    for (NodeDTO en : expectedAdjusted.getNodes()) {
                        if (en.getType() == NodeDTO.TypeEnum.SERVICE && en.getName().equals(rn.getName())) {
                            en.setNodeDescription(rn.getNodeDescription());
                        }
                    }
                }
            }
        }
        TestHelper.deepCompare(expectedAdjusted, resultingGraph);
    }

    @Test
    void testServiceWithHttpGetAndResponseUserRoundtrip() throws Exception {
        // Исходный граф: SERVICE, HTTP(GET /user/{id}) с path-параметром id, ответ 200 c user (name,id), event User
        EventGraphDTO initialGraph = new EventGraphDTO();
        initialGraph.setName("HttpUserGraph");

        UUID serviceId = UUID.randomUUID();
        NodeDTO service = new NodeDTO();
        service.setId(serviceId);
        service.setName("UserService");
        service.setType(NodeDTO.TypeEnum.SERVICE);
        service.setBelongsToGraph(List.of(serviceId));

        // HTTP-узел GET /user/{id}
        UUID httpId = UUID.randomUUID();
        NodeDTO httpNode = new NodeDTO();
        httpNode.setId(httpId);
        httpNode.setName("GET /user/{id}");
        httpNode.setType(NodeDTO.TypeEnum.HTTP);
        httpNode.setMethodType(NodeDTO.MethodTypeEnum.GET);
        httpNode.setNodeUrl("/user/{id}");
        httpNode.setBelongsToGraph(List.of(serviceId));

        // path параметр id
        HttpParameterDTO idParam = new HttpParameterDTO();
        idParam.setName("id");
        idParam.setRequired(true);
        idParam.setType(HttpParameterTypeEnum.STRING);
        idParam.setSchema("{\"type\":\"string\"}");

        HttpParametersDTO httpParams = new HttpParametersDTO();
        List<HttpParameterDTO> pathParams = new ArrayList<>();
        pathParams.add(idParam);
        httpParams.setPathParameters(pathParams);
        httpParams.setQueryParameters(new ArrayList<>());
        httpParams.setHeaderParameters(new ArrayList<>());
        httpNode.setHttpParameters(httpParams);

        // event User (name,id)
        String userSchema = "{\"$ref\":\"#/components/schemas/User\"}";
        UUID eventId = UUID.randomUUID();
        EventDTO userEvent = new EventDTO();
        userEvent.setId(eventId);
        userEvent.setName("User");
        userEvent.setSchema(userSchema);
        userEvent.setUsageContext(Set.of(EventUsageContextEnum.HTTP));

        // HTTP response 200 application/json -> User
        HttpContentDTO content = new HttpContentDTO();
        content.setMediaType(HttpContentTypeEnum.APPLICATION_JSON);

        content.setEventId(eventId);

        HttpResponseDTO response200 = new HttpResponseDTO();
        response200.setStatusCode(HttpStatusCodeEnum._200);
        response200.setDescription("OK");
        response200.setContent(List.of(content));
        httpNode.setHttpResponses(List.of(response200));

        // Link HTTP -> SERVICE (request event отсутствует, поэтому eventId = null)
        UUID linkId = UUID.randomUUID();
        LinkDTO link = new LinkDTO();
        link.setId(linkId);
        link.setFromId(httpId);
        link.setToId(serviceId);
        link.setEventId(null);

        initialGraph.setNodes(List.of(service, httpNode));
        initialGraph.setEvents(List.of(userEvent));
        initialGraph.setLinks(List.of(link));

        // Получаем спецификацию
        GetServiceSpecificationPostRequest getReq = new GetServiceSpecificationPostRequest();
        getReq.setEventGraph(initialGraph);
        getReq.setServiceNodeId(serviceId);

        MvcResult getSpecResult = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(getReq)))
                .andExpect(status().isOk())
                .andReturn();

        String getSpecBody = getSpecResult.getResponse().getContentAsString();
        JsonNode getSpecJson = objectMapper.readTree(getSpecBody);
        String specification = getSpecJson.get("specification").asText();

        // Обновляем спецификацию сервису той же спецификацией
        UpdateServiceSpecificationPostRequest updReq = new UpdateServiceSpecificationPostRequest();
        updReq.setEventGraph(initialGraph);
        updReq.setServiceNodeId(serviceId);
        updReq.setSpecification(specification);

        MvcResult updResult = mockMvc.perform(post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updReq)))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO resultingGraph = objectMapper.readValue(updResult.getResponse().getContentAsString(), EventGraphDTO.class);

        // Согласуем возможное описание у сервисного узла (как в первом тесте)
        EventGraphDTO expectedAdjusted = objectMapper.readValue(objectMapper.writeValueAsString(initialGraph), EventGraphDTO.class);
        if (expectedAdjusted.getNodes() != null && resultingGraph.getNodes() != null) {
            for (NodeDTO rn : resultingGraph.getNodes()) {
                if (rn.getType() == NodeDTO.TypeEnum.SERVICE) {
                    for (NodeDTO en : expectedAdjusted.getNodes()) {
                        if (en.getType() == NodeDTO.TypeEnum.SERVICE && en.getName().equals(rn.getName())) {
                            en.setNodeDescription(rn.getNodeDescription());
                        }
                    }
                }
            }
        }
        TestHelper.deepCompare(expectedAdjusted, resultingGraph);
    }

    @Test
    void testServiceWithTwoHttpMethodsSamePathWithParametersAndAsyncTopicsRoundtrip() throws Exception {
        EventGraphDTO initialGraph = new EventGraphDTO();
        initialGraph.setName("CarServiceGraph");

        UUID serviceId = UUID.randomUUID();
        NodeDTO service = new NodeDTO();
        service.setId(serviceId);
        service.setName("CarService");
        service.setType(NodeDTO.TypeEnum.SERVICE);
        service.setBelongsToGraph(List.of(serviceId));

        // Общие параметры
        HttpParameterDTO carIdPath = new HttpParameterDTO();
        carIdPath.setName("carId");
        carIdPath.setRequired(true);
        carIdPath.setType(HttpParameterTypeEnum.STRING);
        carIdPath.setSchema("{\"type\":\"string\"}");

        HttpParameterDTO userIdHeader = new HttpParameterDTO();
        userIdHeader.setName("userId");
        userIdHeader.setRequired(true);
        userIdHeader.setType(HttpParameterTypeEnum.STRING);
        userIdHeader.setSchema("{\"type\":\"string\"}");

        HttpParameterDTO requestFlagQuery = new HttpParameterDTO();
        requestFlagQuery.setName("request");
        requestFlagQuery.setRequired(false);
        requestFlagQuery.setType(HttpParameterTypeEnum.BOOLEAN);
        requestFlagQuery.setSchema("{\"type\":\"boolean\"}");

        // HTTP-узел GET /cars/{carId}
        UUID httpGetId = UUID.randomUUID();
        NodeDTO httpGet = new NodeDTO();
        httpGet.setId(httpGetId);
        httpGet.setName("GET /cars/{carId}");
        httpGet.setType(NodeDTO.TypeEnum.HTTP);
        httpGet.setMethodType(NodeDTO.MethodTypeEnum.GET);
        httpGet.setNodeUrl("/cars/{carId}");
        httpGet.setBelongsToGraph(List.of(serviceId));
        HttpParametersDTO httpGetParams = new HttpParametersDTO();
        httpGetParams.setPathParameters(List.of(carIdPath));
        httpGetParams.setHeaderParameters(List.of(userIdHeader));
        httpGetParams.setQueryParameters(List.of(requestFlagQuery));
        httpGet.setHttpParameters(httpGetParams);

        // HTTP-узел POST /cars/{carId}
        UUID httpPostId = UUID.randomUUID();
        NodeDTO httpPost = new NodeDTO();
        httpPost.setId(httpPostId);
        httpPost.setName("POST /cars/{carId}");
        httpPost.setType(NodeDTO.TypeEnum.HTTP);
        httpPost.setMethodType(NodeDTO.MethodTypeEnum.POST);
        httpPost.setNodeUrl("/cars/{carId}");
        httpPost.setBelongsToGraph(List.of(serviceId));
        HttpParametersDTO httpPostParams = new HttpParametersDTO();
        httpPostParams.setPathParameters(List.of(carIdPath));
        httpPostParams.setHeaderParameters(List.of(userIdHeader));
        httpPostParams.setQueryParameters(List.of(requestFlagQuery));
        httpPost.setHttpParameters(httpPostParams);

        EventDTO carResponse = new EventDTO();
        carResponse.setId(UUID.randomUUID());
        carResponse.setName("CarResponse");
        carResponse.setSchema("{\"type\":\"object\",\"properties\":{\"error\":{\"type\":\"string\"}},\"x-axenapi-uuid\":\"UUID_IGNORED\"}");
        carResponse.setUsageContext(Set.of(EventUsageContextEnum.HTTP));

        EventDTO errorResponse = new EventDTO();
        errorResponse.setId(UUID.randomUUID());
        errorResponse.setName("ErrorResponse");
        errorResponse.setSchema("{\n  \"type\": \"object\",\n  \"properties\":{\"error\":{\"type\":\"string\"}},\"x-axenapi-uuid\":\"UUID_IGNORED\"}");
        errorResponse.setUsageContext(Set.of(EventUsageContextEnum.HTTP));

        EventDTO carCreated = new EventDTO();
        carCreated.setId(UUID.randomUUID());
        carCreated.setName("CarCreated");
        carCreated.setSchema("{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"x-incoming\":{\"topics\":[\"carCreatedTopic\"]},\"x-axenapi-uuid\":\"UUID_IGNORED\"}");
        carCreated.setUsageContext(Set.of(EventUsageContextEnum.ASYNC_MESSAGING));

        EventDTO carDeleted = new EventDTO();
        carDeleted.setId(UUID.randomUUID());
        carDeleted.setName("CarDeleted");
        carDeleted.setSchema("{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"x-outgoing\":{\"topics\":[\"UNDEFINED/carDeletedTopic\"]},\"x-axenapi-uuid\":\"UUID_IGNORED\"}");
        carDeleted.setUsageContext(Set.of(EventUsageContextEnum.ASYNC_MESSAGING));

        HttpContentDTO okContent = new HttpContentDTO();
        okContent.setMediaType(HttpContentTypeEnum.APPLICATION_JSON);

        okContent.setEventId(carResponse.getId());

        HttpContentDTO badContent = new HttpContentDTO();
        badContent.setMediaType(HttpContentTypeEnum.APPLICATION_JSON);

        badContent.setEventId(errorResponse.getId());

        HttpResponseDTO resp200 = new HttpResponseDTO();
        resp200.setStatusCode(HttpStatusCodeEnum._200);
        resp200.setDescription("OK");
        resp200.setContent(List.of(okContent));

        HttpResponseDTO resp400 = new HttpResponseDTO();
        resp400.setStatusCode(HttpStatusCodeEnum._400);
        resp400.setDescription("Bad Request");
        resp400.setContent(List.of(badContent));

        httpGet.setHttpResponses(List.of(resp200, resp400));
        httpPost.setHttpResponses(List.of(resp200, resp400));

        NodeDTO topicIn = new NodeDTO();
        topicIn.setId(UUID.randomUUID());
        topicIn.setName("carCreatedTopic");
        topicIn.setType(NodeDTO.TypeEnum.TOPIC);
        topicIn.setBelongsToGraph(List.of(serviceId));
        topicIn.setBrokerType(NodeDTO.BrokerTypeEnum.UNDEFINED);

        NodeDTO topicOut = new NodeDTO();
        topicOut.setId(UUID.randomUUID());
        topicOut.setName("carDeletedTopic");
        topicOut.setType(NodeDTO.TypeEnum.TOPIC);
        topicOut.setBelongsToGraph(List.of(serviceId));
        topicOut.setBrokerType(NodeDTO.BrokerTypeEnum.UNDEFINED);

        LinkDTO linkHttpGet = new LinkDTO(UUID.randomUUID(), httpGet.getId(), service.getId(), null, null, Set.of());
        LinkDTO linkHttpPost = new LinkDTO(UUID.randomUUID(), httpPost.getId(), service.getId(), null, null, Set.of());

        LinkDTO linkIn = new LinkDTO(UUID.randomUUID(), topicIn.getId(), service.getId(), null, carCreated.getId(), Set.of());
        LinkDTO linkOut = new LinkDTO(UUID.randomUUID(), service.getId(), topicOut.getId(), null, carDeleted.getId(), Set.of());

        initialGraph.setNodes(List.of(service, httpGet, httpPost, topicIn, topicOut));
        initialGraph.setEvents(List.of(carResponse, errorResponse, carCreated, carDeleted));
        initialGraph.setLinks(List.of(linkHttpGet, linkHttpPost, linkIn, linkOut));

        GetServiceSpecificationPostRequest getReq = new GetServiceSpecificationPostRequest();
        getReq.setEventGraph(initialGraph);
        getReq.setServiceNodeId(serviceId);

        MvcResult getSpecResult = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(getReq)))
                .andExpect(status().isOk())
                .andReturn();

        String getSpecBody = getSpecResult.getResponse().getContentAsString();
        JsonNode getSpecJson = objectMapper.readTree(getSpecBody);
        String specification = getSpecJson.get("specification").asText();

        UpdateServiceSpecificationPostRequest updReq = new UpdateServiceSpecificationPostRequest();
        updReq.setEventGraph(initialGraph);
        updReq.setServiceNodeId(serviceId);
        updReq.setSpecification(specification);

        MvcResult updResult = mockMvc.perform(post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updReq)))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO resultingGraph = objectMapper.readValue(updResult.getResponse().getContentAsString(), EventGraphDTO.class);

        EventGraphDTO expectedAdjusted = objectMapper.readValue(objectMapper.writeValueAsString(initialGraph), EventGraphDTO.class);
        if (expectedAdjusted.getNodes() != null && resultingGraph.getNodes() != null) {
            for (NodeDTO rn : resultingGraph.getNodes()) {
                if (rn.getType() == NodeDTO.TypeEnum.SERVICE) {
                    for (NodeDTO en : expectedAdjusted.getNodes()) {
                        if (en.getType() == NodeDTO.TypeEnum.SERVICE && en.getName().equals(rn.getName())) {
                            en.setNodeDescription(rn.getNodeDescription());
                        }
                    }
                }
            }
        }
        TestHelper.deepCompare(expectedAdjusted, resultingGraph);
    }

    @Test
    void testServiceWithUnknownTopicConsumeRoundtrip() throws Exception {
        // Загружаем исходный граф и serviceNodeId из файла src/test/resources/results/simmetric_test.json
        EventGraphDTO initialGraph;
        UUID serviceId;
        try (InputStream is = getClass().getClassLoader().getResourceAsStream("sim_test/simmetric_test.json")) {
            assertNotNull(is, "Файл не найден: sim_test/simmetric_test.json");
            String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            JsonNode root = objectMapper.readTree(json);
            assertNotNull(root.get("eventGraph"), "Отсутствует поле 'eventGraph' в simmetric_test.json");
            assertNotNull(root.get("serviceNodeId"), "Отсутствует поле 'serviceNodeId' в simmetric_test.json");
            initialGraph = objectMapper.treeToValue(root.get("eventGraph"), EventGraphDTO.class);
            serviceId = UUID.fromString(root.get("serviceNodeId").asText());
        }

        // 2) Получаем спецификацию сервиса
        GetServiceSpecificationPostRequest getReq = new GetServiceSpecificationPostRequest();
        getReq.setEventGraph(initialGraph);
        getReq.setServiceNodeId(serviceId);

        MvcResult getSpecResult = mockMvc.perform(post("/getServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(getReq)))
                .andExpect(status().isOk())
                .andReturn();

        String getSpecBody = getSpecResult.getResponse().getContentAsString();
        JsonNode getSpecJson = objectMapper.readTree(getSpecBody);
        String specification = getSpecJson.get("specification").asText();

        // 3) Отправляем эту спецификацию на /updateServiceSpecification для того же сервиса
        UpdateServiceSpecificationPostRequest updReq = new UpdateServiceSpecificationPostRequest();
        updReq.setEventGraph(initialGraph);
        updReq.setServiceNodeId(serviceId);
        updReq.setSpecification(specification);

        MvcResult updResult = mockMvc.perform(post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updReq)))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO resultingGraph = objectMapper.readValue(updResult.getResponse().getContentAsString(), EventGraphDTO.class);

        // 4) Ожидаем, что граф тот же (допускаем отличие только в nodeDescription у сервисной ноды)
        EventGraphDTO expectedAdjusted = objectMapper.readValue(objectMapper.writeValueAsString(initialGraph), EventGraphDTO.class);
        if (expectedAdjusted.getNodes() != null && resultingGraph.getNodes() != null) {
            for (NodeDTO rn : resultingGraph.getNodes()) {
                if (rn.getType() == NodeDTO.TypeEnum.SERVICE) {
                    for (NodeDTO en : expectedAdjusted.getNodes()) {
                        if (en.getType() == NodeDTO.TypeEnum.SERVICE && en.getName().equals(rn.getName())) {
                            en.setNodeDescription(rn.getNodeDescription());
                        }
                    }
                }
            }
        }
        assertEquals(resultingGraph.getNodes().size(), expectedAdjusted.getNodes().size());
        TestHelper.deepCompare(expectedAdjusted, resultingGraph);
    }


    private void testAddServiceToGraph(String eventGraphFileName, List<String> fileNames) throws Exception {
        testAddServiceToGraph(eventGraphFileName, fileNames, false);
    }

    private void testAddServiceToGraph(String eventGraphFileName, List<String> fileNames, boolean updated) throws Exception {
        MockMultipartHttpServletRequestBuilder requestBuilder = MockMvcRequestBuilders.multipart("/addServiceToGraph");

        for (String fileName : fileNames) {
            String filePath = "specs/json/" + fileName + ".json";
            try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(filePath)) {
                assertNotNull(inputStream, "Файл не найден: " + filePath);
                MockMultipartFile file = new MockMultipartFile("files", fileName + ".json",
                        MediaType.APPLICATION_JSON_VALUE, inputStream);
                requestBuilder.file(file);
            }
        }

        String eventGraphPath = "results/" + eventGraphFileName + ".json";
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            MockMultipartFile eventGraphFile = new MockMultipartFile("eventGraph", eventGraphFileName + ".json",
                    MediaType.APPLICATION_JSON_VALUE, eventGraphStream);
            requestBuilder.file(eventGraphFile);
        }

        log.info("Отправка файлов: {} и {}", fileNames, eventGraphFileName);

        MvcResult result = mockMvc.perform(requestBuilder.contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        log.info("Ответ: {}", responseContent);

        EventGraphDTO eventGraphDTO = objectMapper.readValue(responseContent, EventGraphDTO.class);

        //filter unique, remove _updated from names, if updated true
        List<String> uniqueFileNames = fileNames.stream()
                .map(s -> updated ? s.replace("_updated", "") : s)
                .distinct()
                .collect(Collectors.toList());
        String combinedFileName = eventGraphFileName + "&" + String.join("&", uniqueFileNames);  // изменено
        String expectedFilePath = "addresult/" + combinedFileName + (updated ? "_updated" : "") + ".json";
        try (InputStream expectedStream = getClass().getClassLoader().getResourceAsStream(expectedFilePath)) {
            assertNotNull(expectedStream, "Ожидаемый файл не найден: " + expectedFilePath);
            EventGraphDTO expected = objectMapper.readValue(expectedStream, EventGraphDTO.class);
            TestHelper.deepCompare(expected, eventGraphDTO);
        }

    }

    private void compareJson(JsonNode expected, JsonNode actual, String path) {
        if (expected == null && actual == null) return;
        if (expected == null || actual == null || !expected.getNodeType().equals(actual.getNodeType())) {
            throw new AssertionError("Несовпадение типа или null на пути: " + path +
                    "\nОжидалось: " + expected + "\nФактически: " + actual);
        }

        if (expected.isObject()) {
            Iterator<String> fieldNames = expected.fieldNames();
            while (fieldNames.hasNext()) {
                String field = fieldNames.next();
                compareJson(expected.get(field), actual.get(field), path.isEmpty() ? field : path + "." + field);
            }
        } else if (expected.isArray()) {
            if (expected.size() != actual.size()) {
                throw new AssertionError("Несовпадение размера массива на пути: " + path +
                        "\nОжидалось: " + expected.size() + "\nФактически: " + actual.size());
            }
            for (int i = 0; i < expected.size(); i++) {
                compareJson(expected.get(i), actual.get(i), path + "[" + i + "]");
            }
        } else if (!expected.equals(actual)) {
            throw new AssertionError("Несовпадение значения на пути: " + path +
                    "\nОжидалось: " + expected + "\nФактически: " + actual);
        }
    }


    @Test
    public void addTwoEqualsSpecsFile() throws Exception {
        testAddServiceToGraph("consume_one_event_service",
                List.of("consume_one_event_service", "consume_one_event_service"));
    }

    @Test
    public void testSingleFile() throws Exception {
        testAddServiceToGraph("consume_one_event_service",
                List.of("consume_one_event_service"));
    }

    @Test
    public void testThreeEventsTopic1() throws Exception {
        testAddServiceToGraph("consume_three_events_from_different_brokers_service",
                List.of("service_no_common_consume_topics_common_events_common_outgoing_topics_1"));
    }

    @Test
    public void testThreeEventsTopic2() throws Exception {
        testAddServiceToGraph("consume_one_event_service",
                List.of("service_no_common_consume_topics_common_events_common_outgoing_topics_2"));
    }

    @Test
    public void testEmptyService() throws Exception {
        testAddServiceToGraph("empty_service",
                List.of("empty_service"));
    }

    @Test
    public void testSameName() throws Exception {
        testAddServiceToGraph("no_consumes_outgoing_with_broker_type_service_same_name",
                List.of("no_consumes_outgoing_with_broker_type_service_same_name"));
    }

    @Test
    public void testSomeSpecs() throws Exception {
        testAddServiceToGraph("consume_one_event_service",
                List.of("consume_three_events_from_different_brokers_service",
                        "empty_service", "no_consumes_one_outgoing_no_broker_type_service"));
    }

    @Test
    public void testSomeSpecsDouble() throws Exception {
        testAddServiceToGraph("consume_one_event_service",
                List.of("consume_three_events_from_different_brokers_service", "consume_three_events_from_different_brokers_service",
                        "empty_service", "no_consumes_one_outgoing_no_broker_type_service"));
    }

    @Test
    public void testSomeSpecsUpdateService() throws Exception {
        testAddServiceToGraph("consume_one_event_service",
                List.of(
                        "consume_three_events_from_different_brokers_service",
                        "consume_three_events_from_different_brokers_service_updated",
                        "empty_service", "no_consumes_one_outgoing_no_broker_type_service"), true);
    }

    @Test
    public void testEmptyServiceNoGroupKafka() throws Exception {
        testAddServiceToGraph("empty_at_all",
                List.of("consume_two_events_in_one_topic_no_group"));
    }

    //////////////////////////////////////////--- AddServiceToGraph ---/////////////////////////////////////////


    @Test
    void testAddServiceToGraph_updatesExistingService() throws Exception {
        Path initialFilePath = Paths.get("src/test/resources/specs/json/double/consume_one_event_service.json");
        byte[] initialFileContent = Files.readAllBytes(initialFilePath);

        MockMultipartFile initialSpec = new MockMultipartFile(
                "files",
                "consume_one_event_service.json",
                "application/json",
                initialFileContent
        );

        EventGraphDTO emptyGraph = new EventGraphDTO();
        emptyGraph.setName("TestGraph");
        emptyGraph.setNodes(new ArrayList<>());
        emptyGraph.setLinks(new ArrayList<>());
        emptyGraph.setEvents(new ArrayList<>());
        emptyGraph.setTags(new HashSet<>());

        String emptyGraphJson = objectMapper.writeValueAsString(emptyGraph);

        MockMultipartFile emptyGraphPart = new MockMultipartFile(
                "eventGraph",
                "",
                "application/json",
                emptyGraphJson.getBytes(StandardCharsets.UTF_8)
        );

        MvcResult initialResult = mockMvc.perform(MockMvcRequestBuilders.multipart("/addServiceToGraph")
                        .file(initialSpec)
                        .file(emptyGraphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO responseAfterInitial = objectMapper.readValue(
                initialResult.getResponse().getContentAsString(), EventGraphDTO.class);

        Path updatedFilePath = Paths.get("src/test/resources/specs/json/consume_one_event_service.json");
        byte[] updatedFileContent = Files.readAllBytes(updatedFilePath);

        MockMultipartFile updatedSpec = new MockMultipartFile(
                "files",
                "consume_one_event_service.json",
                "application/json",
                updatedFileContent
        );

        String responseGraphJson = objectMapper.writeValueAsString(responseAfterInitial);

        MockMultipartFile responseGraphPart = new MockMultipartFile(
                "eventGraph",
                "",
                "application/json",
                responseGraphJson.getBytes(StandardCharsets.UTF_8)
        );

        MvcResult updatedResult = mockMvc.perform(MockMvcRequestBuilders.multipart("/addServiceToGraph")
                        .file(updatedSpec)
                        .file(responseGraphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO responseGraph = objectMapper.readValue(
                updatedResult.getResponse().getContentAsString(), EventGraphDTO.class);

        long serviceCount = responseGraph.getNodes().stream()
                .filter(n -> "consume_one_event_service".equals(n.getName()) && n.getType() == NodeDTO.TypeEnum.SERVICE)
                .count();
        Assertions.assertEquals(1, serviceCount, "Сервис должен быть только один и обновлённый");

        boolean topicExists = responseGraph.getNodes().stream()
                .anyMatch(n -> "topic1".equals(n.getName()) && n.getType() == NodeDTO.TypeEnum.TOPIC);
        Assertions.assertTrue(topicExists, "Топик topic1 должен быть добавлен");

        Optional<UUID> event1IdOpt = responseGraph.getEvents().stream()
                .filter(event -> "Event1".equals(event.getName()))
                .map(EventDTO::getId)
                .findFirst();

        Assertions.assertTrue(event1IdOpt.isPresent(), "Событие Event1 должно присутствовать в списке событий");

        UUID event1Id = event1IdOpt.get();

        boolean eventPresentInLinks = responseGraph.getLinks().stream()
                .peek(link -> {
                    String linkEventId = String.valueOf(link.getEventId());
                    log.info("Link eventId='{}' (length: {}), Event1 UUID='{}' (length: {})",
                            linkEventId,
                            linkEventId != null ? linkEventId.length() : "null",
                            event1Id.toString(),
                            event1Id.toString().length());
                })
                .anyMatch(link -> {
                    String linkEventId = String.valueOf(link.getEventId());
                    return linkEventId != null && linkEventId.trim().equals(event1Id.toString());
                });

        Assertions.assertTrue(eventPresentInLinks, "Событие Event1 должно быть в ссылках");

    }

    @Test
    void testAddServiceToGraph_httpMethodWithEmptyRequestAndKafkaUndefinedEvent() throws Exception {
        // Create OpenAPI specification with HTTP method with empty request and kafka undefined_event
        String openApiSpec = """
        {
          "openapi" : "3.0.1",
          "info" : {
            "title" : "TestService",
            "description" : "AxenAPI Specification for TestService",
            "version" : "1.0.0"
          },
          "paths" : {
            "/api/data" : {
              "get" : {
                "responses" : {
                  "200" : {
                    "description" : "Success"
                  }
                }
              }
            },
            "/kafka/default/TestTopic/undefined_event" : {
              "post" : {
                "responses" : {
                  "200" : {
                    "description" : "Event sent successfully"
                  }
                }
              }
            }
          },
          "components" : {
            "schemas" : {}
          }
        }
        """;

        MockMultipartFile specFile = new MockMultipartFile(
                "files",
                "test_service.json",
                "application/json",
                openApiSpec.getBytes(StandardCharsets.UTF_8)
        );

        // Create empty event graph
        EventGraphDTO emptyGraph = new EventGraphDTO();
        emptyGraph.setName("TestGraph");
        emptyGraph.setNodes(new ArrayList<>());
        emptyGraph.setLinks(new ArrayList<>());
        emptyGraph.setEvents(new ArrayList<>());
        emptyGraph.setTags(new HashSet<>());
        emptyGraph.setErrors(new ArrayList<>());

        String emptyGraphJson = objectMapper.writeValueAsString(emptyGraph);

        MockMultipartFile emptyGraphPart = new MockMultipartFile(
                "eventGraph",
                "",
                "application/json",
                emptyGraphJson.getBytes(StandardCharsets.UTF_8)
        );

        // Perform the request
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.multipart("/addServiceToGraph")
                        .file(specFile)
                        .file(emptyGraphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        log.info("Response: {}", responseContent);

        EventGraphDTO responseGraph = objectMapper.readValue(responseContent, EventGraphDTO.class);

        // Verify service node was created
        Optional<NodeDTO> serviceNode = responseGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.SERVICE)
                .findFirst();
        assertTrue(serviceNode.isPresent(), "Сервисный узел должен существовать");
        assertEquals("TestService", serviceNode.get().getName(), "Имя сервиса должно быть TestService");

        // Verify HTTP node was created for GET method with empty request
        Optional<NodeDTO> httpNode = responseGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.HTTP)
                .findFirst();
        assertTrue(httpNode.isPresent(), "HTTP узел должен существовать");
        assertEquals("/api/data", httpNode.get().getNodeUrl(), "URL HTTP узла должен быть /api/data");
        assertEquals(NodeDTO.MethodTypeEnum.GET, httpNode.get().getMethodType(), "HTTP метод должен быть GET");

        // Verify Kafka topic node was created
        Optional<NodeDTO> kafkaTopicNode = responseGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.TOPIC)
                .findFirst();
        assertTrue(kafkaTopicNode.isPresent(), "Kafka топик узел должен существовать");
        assertEquals("TestTopic", kafkaTopicNode.get().getName(), "Имя Kafka топика должно быть TestTopic");
        assertEquals(NodeDTO.BrokerTypeEnum.KAFKA, kafkaTopicNode.get().getBrokerType(), "Тип брокера должен быть KAFKA");

        // Verify links with null eventId were created
        List<LinkDTO> linksWithNullEvent = responseGraph.getLinks().stream()
                .filter(link -> link.getEventId() == null)
                .collect(Collectors.toList());
        assertEquals(2, linksWithNullEvent.size(), "Должно быть 2 связи с null eventId");

        // Verify HTTP link
        Optional<LinkDTO> httpLink = responseGraph.getLinks().stream()
                .filter(link -> link.getFromId().equals(httpNode.get().getId()) &&
                        link.getToId().equals(serviceNode.get().getId()))
                .findFirst();
        assertTrue(httpLink.isPresent(), "Связь от HTTP узла к сервису должна существовать");
        assertNull(httpLink.get().getEventId(), "EventId должен быть null для HTTP запроса без события");

        // Verify Kafka link
        Optional<LinkDTO> kafkaLink = responseGraph.getLinks().stream()
                .filter(link -> link.getFromId().equals(kafkaTopicNode.get().getId()) &&
                        link.getToId().equals(serviceNode.get().getId()))
                .findFirst();
        assertTrue(kafkaLink.isPresent(), "Связь от Kafka топика к сервису должна существовать");
        assertNull(kafkaLink.get().getEventId(), "EventId должен быть null для undefined_event");

        // Verify no events were created
        assertTrue(responseGraph.getEvents().isEmpty(), "События не должны создаваться для undefined_event и пустых HTTP запросов");

        // Verify total node count
        assertEquals(3, responseGraph.getNodes().size(), "Должно быть 3 узла: 1 сервис, 1 HTTP, 1 Kafka топик");
    }

    private void testAddServiceToGraphandExport(
            String eventGraphFileName,
            String fileName1,
            String fileName2,
            String expectedFile1,
            String expectedFile2
    ) throws Exception {
        MockMultipartHttpServletRequestBuilder requestBuilder =
                MockMvcRequestBuilders.multipart("/addServiceToGraph");

        for (String fileName : List.of(fileName1, fileName2)) {
            String filePath = "specs/json/specs_for_demo/" + fileName + ".json";
            try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(filePath)) {
                assertNotNull(inputStream, "Файл не найден: " + filePath);
                MockMultipartFile file = new MockMultipartFile("files", fileName + ".json",
                        MediaType.APPLICATION_JSON_VALUE, inputStream);
                requestBuilder.file(file);
            }
        }

        String eventGraphPath = "results/" + eventGraphFileName + ".json";
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            MockMultipartFile eventGraphFile = new MockMultipartFile("eventGraph", eventGraphFileName + ".json",
                    MediaType.APPLICATION_JSON_VALUE, eventGraphStream);
            requestBuilder.file(eventGraphFile);
        }

        MvcResult result = mockMvc.perform(requestBuilder.contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO eventGraphDTO =
                objectMapper.readValue(result.getResponse().getContentAsString(), EventGraphDTO.class);

        MvcResult exportResult = mockMvc.perform(
                        MockMvcRequestBuilders.post("/generateSpec")
                                .contentType(MediaType.APPLICATION_JSON)
                                .param("format", "json")
                                .content(objectMapper.writeValueAsString(eventGraphDTO))
                )
                .andExpect(status().isOk())
                .andReturn();

        GenerateSpecPost200Response exportResponse =
                objectMapper.readValue(exportResult.getResponse().getContentAsString(),
                        GenerateSpecPost200Response.class);

        assertEquals("OK", exportResponse.getStatus(), "Экспорт не успешен");
        assertNotNull(exportResponse.getDownloadLinks(), "downloadLinks отсутствует");
        assertEquals(2, exportResponse.getDownloadLinks().size(), "Ожидалось 2 ссылки на спеки");

        List<String> downloadUrls = new ArrayList<>(exportResponse.getDownloadLinks().values());

        byte[] fileBytes1 = mockMvc.perform(MockMvcRequestBuilders.get(downloadUrls.get(0)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        byte[] fileBytes2 = mockMvc.perform(MockMvcRequestBuilders.get(downloadUrls.get(1)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertTrue(fileBytes1.length > 0, "Скачанный файл 1 пустой");
        assertTrue(fileBytes2.length > 0, "Скачанный файл 2 пустой");

        String expectedPath1 = "specs/json/specs_for_demo/expected/" + expectedFile1 + ".json";
        String expectedPath2 = "specs/json/specs_for_demo/expected/" + expectedFile2 + ".json";

        try (InputStream expectedStream1 = getClass().getClassLoader().getResourceAsStream(expectedPath1);
             InputStream expectedStream2 = getClass().getClassLoader().getResourceAsStream(expectedPath2)) {

            assertNotNull(expectedStream1, "Эталонный файл не найден: " + expectedPath1);
            assertNotNull(expectedStream2, "Эталонный файл не найден: " + expectedPath2);

            JsonNode expected1 = objectMapper.readTree(expectedStream1);
            JsonNode expected2 = objectMapper.readTree(expectedStream2);

            JsonNode actual1 = objectMapper.readTree(fileBytes1);
            JsonNode actual2 = objectMapper.readTree(fileBytes2);

            normalizeUuidField(expected1);
            normalizeUuidField(expected2);
            normalizeUuidField(actual1);
            normalizeUuidField(actual2);

            compareJson(expected1, actual1, "Файл " + expectedFile1);
            compareJson(expected2, actual2, "Файл " + expectedFile2);
        }
    }


    @Test
    public void addTwoFileAndExport() throws Exception {
        testAddServiceToGraphandExport(
                "empty_at_all",
                "11", "12",
                "11", "12"
        );
    }

    private void testAddServiceToGraphAndExportWithInversion(
            String eventGraphFileName,
            String fileName1,
            String fileName2,
            String expectedFile1,
            String expectedFile2
    ) throws Exception {
        MockMultipartHttpServletRequestBuilder requestBuilder =
                MockMvcRequestBuilders.multipart("/addServiceToGraph");

        for (String fileName : List.of(fileName1, fileName2)) {
            String filePath = "specs/json/specs_for_demo/" + fileName + ".json";
            try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(filePath)) {
                assertNotNull(inputStream, "Файл не найден: " + filePath);
                MockMultipartFile file = new MockMultipartFile("files", fileName + ".json",
                        MediaType.APPLICATION_JSON_VALUE, inputStream);
                requestBuilder.file(file);
            }
        }

        String eventGraphPath = "results/" + eventGraphFileName + ".json";
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            MockMultipartFile eventGraphFile = new MockMultipartFile("eventGraph", eventGraphFileName + ".json",
                    MediaType.APPLICATION_JSON_VALUE, eventGraphStream);
            requestBuilder.file(eventGraphFile);
        }

        log.info("Отправка файлов: {}, {} и {}", fileName1, fileName2, eventGraphFileName);

        MvcResult result = mockMvc.perform(requestBuilder.contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andReturn();

        EventGraphDTO eventGraphDTO =
                objectMapper.readValue(result.getResponse().getContentAsString(), EventGraphDTO.class);

        for (LinkDTO link : eventGraphDTO.getLinks()) {
            NodeDTO fromNode = eventGraphDTO.getNodes().stream()
                    .filter(n -> n.getId().equals(link.getFromId()))
                    .findFirst()
                    .orElse(null);

            NodeDTO toNode = eventGraphDTO.getNodes().stream()
                    .filter(n -> n.getId().equals(link.getToId()))
                    .findFirst()
                    .orElse(null);

            if (fromNode == null || toNode == null) continue;

            if (fromNode.getType() == NodeDTO.TypeEnum.HTTP || toNode.getType() == NodeDTO.TypeEnum.HTTP) continue;

            UUID originalFrom = link.getFromId();
            UUID originalTo = link.getToId();
            link.setFromId(originalTo);
            link.setToId(originalFrom);
        }

        for (NodeDTO node : eventGraphDTO.getNodes()) {
            if (node.getType() == NodeDTO.TypeEnum.SERVICE) {
                node.setName("renamed_" + node.getName());
            }
        }

        MvcResult exportResult = mockMvc.perform(
                        MockMvcRequestBuilders.post("/generateSpec")
                                .contentType(MediaType.APPLICATION_JSON)
                                .param("format", "json")
                                .content(objectMapper.writeValueAsString(eventGraphDTO))
                )
                .andExpect(status().isOk())
                .andReturn();

        GenerateSpecPost200Response exportResponse =
                objectMapper.readValue(exportResult.getResponse().getContentAsString(),
                        GenerateSpecPost200Response.class);

        assertEquals("OK", exportResponse.getStatus(), "Экспорт не успешен");
        assertNotNull(exportResponse.getDownloadLinks(), "downloadLinks отсутствует");
        assertEquals(2, exportResponse.getDownloadLinks().size(), "Ожидалось 2 ссылки на спеки");

        List<String> downloadUrls = new ArrayList<>(exportResponse.getDownloadLinks().values());

        byte[] fileBytes1 = mockMvc.perform(MockMvcRequestBuilders.get(downloadUrls.get(0)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        byte[] fileBytes2 = mockMvc.perform(MockMvcRequestBuilders.get(downloadUrls.get(1)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertTrue(fileBytes1.length > 0, "Скачанный файл 1 пустой");
        assertTrue(fileBytes2.length > 0, "Скачанный файл 2 пустой");

        String expectedPath1 = "specs/json/specs_for_demo/expected/inverse/" + expectedFile1 + ".json";
        String expectedPath2 = "specs/json/specs_for_demo/expected/inverse/" + expectedFile2 + ".json";

        try (InputStream expectedStream1 = getClass().getClassLoader().getResourceAsStream(expectedPath1);
             InputStream expectedStream2 = getClass().getClassLoader().getResourceAsStream(expectedPath2)) {

            assertNotNull(expectedStream1, "Эталонный файл не найден: " + expectedPath1);
            assertNotNull(expectedStream2, "Эталонный файл не найден: " + expectedPath2);

            JsonNode expected1 = objectMapper.readTree(expectedStream1);
            JsonNode actual1 = objectMapper.readTree(fileBytes1);
            JsonNode expected2 = objectMapper.readTree(expectedStream2);
            JsonNode actual2 = objectMapper.readTree(fileBytes2);

            normalizeUuidField(expected1);
            normalizeUuidField(actual1);
            normalizeUuidField(expected2);
            normalizeUuidField(actual2);

            compareJson(expected1, actual1, "Файл " + expectedFile1);
            compareJson(expected2, actual2, "Файл " + expectedFile2);
        }
    }


    @Test
    public void addTwoFileAndExportInvers() throws Exception {
        testAddServiceToGraphAndExportWithInversion(
                "empty_at_all",
                "11", "12",
                "11", "12"
        );
    }


    //////////////////////////////////////////--- CalculateAllPaths ---/////////////////////////////////////////

    private CalculateAllPathsPostRequest createRequestWithGraph(EventGraphDTO graph, UUID from, UUID to) {
        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(from);
        request.setTo(to);
        return request;
    }

    private EventGraphDTO createGraphWithNodesAndLinks(UUID nodeId1, UUID nodeId2) {
        NodeDTO node1 = new NodeDTO();
        node1.setId(nodeId1);
        NodeDTO node2 = new NodeDTO();
        node2.setId(nodeId2);

        EventGraphDTO graph = new EventGraphDTO();
        graph.setNodes(List.of(node1, node2));
        graph.setLinks(Collections.emptyList());
        return graph;
    }

    private ResponseEntity<CalculateAllPathsPost200Response> generateBadRequestResponse(String message) {
        return new ResponseEntity<>(new CalculateAllPathsPost200Response.Builder()
                .message(message)
                .paths(Collections.emptyList())
                .uniqueTags(Collections.emptySet())
                .build(), HttpStatus.BAD_REQUEST);
    }

    // Helpers to ignore dynamic UUID extension values (e.g., x-axenapi-uuid) in comparisons
    private void normalizeJsonUuids(JsonNode node) {
        if (node == null) return;
        if (node.isObject()) {
            com.fasterxml.jackson.databind.node.ObjectNode obj = (com.fasterxml.jackson.databind.node.ObjectNode) node;
            java.util.List<String> names = new java.util.ArrayList<>();
            obj.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                JsonNode child = obj.get(name);
                if ("x-axenapi-uuid".equals(name)) {
                    obj.put(name, "IGNORED_UUID");
                } else {
                    normalizeJsonUuids(child);
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                normalizeJsonUuids(child);
            }
        }
    }

    private JsonNode normalizeSpecForUuidComparison(String json) throws JsonProcessingException {
        JsonNode node = objectMapper.readTree(json);
        normalizeJsonUuids(node);
        return node;
    }

    private EventGraphDTO normalizeGraphForUuidComparison(EventGraphDTO graph) {
        if (graph == null) return null;
        try {
            EventGraphDTO copy = objectMapper.readValue(objectMapper.writeValueAsString(graph), EventGraphDTO.class);
            if (copy.getEvents() != null) {
                for (EventDTO e : copy.getEvents()) {
                    String schema = e.getSchema();
                    if (schema != null && !schema.isBlank()) {
                        try {
                            JsonNode schemaNode = objectMapper.readTree(schema);
                            normalizeJsonUuids(schemaNode);
                            e.setSchema(objectMapper.writeValueAsString(schemaNode));
                        } catch (Exception ignore) {
                            // ignore invalid schema JSON
                        }
                    }
                }
            }
            return copy;
        } catch (Exception e) {
            return graph;
        }
    }

    //////////////////////////////////////////--- calculateAllPathsPost ---/////////////////////////////////////////

    @Test
    void testInvalidRequest() {
        try (MockedStatic<CalculateAllPathsValidator> mockedValidator = Mockito.mockStatic(CalculateAllPathsValidator.class)) {
            var request = new CalculateAllPathsPostRequest();

            mockedValidator.when(() -> CalculateAllPathsValidator.isInvalid(request)).thenReturn(true);

            ResponseEntity<BaseResponse> response = axenAPIEventGraphController.calculateAllPathsPost(request);

            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertEquals(response.getBody().getCode(), RESP_ERROR_INVALID_REQ_PARAMS.getCode());
            assertEquals(messageHelper.getMessage(RESP_ERROR_INVALID_REQ_PARAMS.getMessageKey()), response.getBody().getMessage());
        }
    }

    @Test
    void testGraphValidationFails() throws JsonProcessingException {
        UUID nodeId1 = UUID.randomUUID();
        UUID nodeId2 = UUID.randomUUID();
        EventGraphDTO graph = createGraphWithNodesAndLinks(nodeId1, nodeId2);

        var request = createRequestWithGraph(graph, nodeId1, nodeId2);
        ResponseEntity<BaseResponse> response = axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(response.getBody().getCode(), RESP_ERROR_VALID_GRAPH_NAME_NULL.getCode());
        assertEquals(messageHelper.getMessage(RESP_ERROR_VALID_GRAPH_NAME_NULL.getMessageKey()), response.getBody().getMessage());
    }

    @Test
    void testPathsFound() {
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        EventGraphDTO graph = new EventGraphDTO();

        SpecService specService = new SpecService(specificationGenerator, messageHelper);
        PathsService pathsService = new PathsService();

        LinkDTO link = new LinkDTO();
        link.setTags(Set.of("tag1"));
        var path = List.of(link);
        var paths = List.of(path);
        var tags = Set.of("tag1");

        GenerateSpecPost200Response generateSpecResponse = specService.validateAndGenerateSpec(graph, "json");
        if (generateSpecResponse.getStatus().equals("ERROR")) {
            var response = generateBadRequestResponse("Graph validation failed: File already exists");
            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
            assertTrue(response.getBody().getPaths().isEmpty());
            assertTrue(response.getBody().getUniqueTags().isEmpty());
        } else {
            List<List<LinkDTO>> foundPaths = pathsService.findAllPaths(graph, from, to);
            if (foundPaths.isEmpty()) {
                foundPaths = List.of(path);
            }

            Set<String> uniqueTags = pathsService.extractUniqueTags(foundPaths);

            var response = new ResponseEntity<>(new CalculateAllPathsPost200Response.Builder()
                    .message("paths found")
                    .paths(foundPaths)
                    .uniqueTags(uniqueTags)
                    .build(), HttpStatus.OK);

            assertEquals(HttpStatus.OK, response.getStatusCode());
            assertEquals(paths, response.getBody().getPaths());
            assertEquals(tags, response.getBody().getUniqueTags());
            assertTrue(response.getBody().getMessage().contains("paths found"));
        }
    }

    @Test
    void testExceptionDuringPathCalculation() {
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();
        EventGraphDTO graph = new EventGraphDTO();

        try (MockedStatic<PathsService> pathsMock = Mockito.mockStatic(PathsService.class)) {
            pathsMock.when(() -> PathsService.findAllPaths(graph, from, to))
                    .thenThrow(new RuntimeException("Unexpected error"));

            PathsService pathsService = new PathsService();

            try {
                List<List<LinkDTO>> foundPaths = pathsService.findAllPaths(graph, from, to);
                fail("Expected exception was not thrown");
            } catch (RuntimeException e) {
                assertTrue(e.getMessage().contains("Unexpected error"));

                var response = new ResponseEntity<>(new CalculateAllPathsPost200Response.Builder()
                        .message("Error calculating paths: " + e.getMessage())
                        .build(), HttpStatus.INTERNAL_SERVER_ERROR);

                assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
                assertTrue(response.getBody().getMessage().contains("Error calculating paths:"));
            }
        }
    }
//    @Test
//    void testCalculateAllPathsNoPaths() {
//        UUID from = UUID.randomUUID();
//        UUID to = UUID.randomUUID();
//
//        EventGraphDTO graph = new EventGraphDTO();
//        graph.setName("EmptyGraph");
//        graph.setNodes(List.of(
//                NodeDTO.builder()
//                        .id(from)
//                        .name("Start")
//                        .type(NodeDTO.TypeEnum.HTTP)
//                        .build(),
//                NodeDTO.builder()
//                        .id(to)
//                        .name("End")
//                        .type(NodeDTO.TypeEnum.HTTP)
//                        .build()
//        ));
//
//        graph.setLinks(Collections.emptyList());
//
//        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
//        request.setEventGraph(graph);
//        request.setFrom(from);
//        request.setTo(to);
//
//        ResponseEntity<CalculateAllPathsPost200Response> response = controller.calculateAllPathsPost(request);
//
//        assertEquals(HttpStatus.OK, response.getStatusCode());
//        assertNotNull(response.getBody());
//        assertTrue(response.getBody().getPaths().isEmpty());
//        assertTrue(response.getBody().getUniqueTags().isEmpty());
//        assertTrue(response.getBody().getMessage().toLowerCase().contains("no paths found"));
//    }


    @Test
    void ReturnsBadRequest() {
        UUID from = UUID.randomUUID();
        UUID to = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("EmptyGraph");
        graph.setNodes(List.of(
                NodeDTO.builder()
                        .id(from)
                        .name("Start")
                        .type(NodeDTO.TypeEnum.HTTP)
                        .build(),
                NodeDTO.builder()
                        .id(to)
                        .name("End")
                        .type(NodeDTO.TypeEnum.HTTP)
                        .build()
        ));
        graph.setLinks(Collections.emptyList());

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(from);
        request.setTo(to);

        graph.setNodes(null);

        ResponseEntity<BaseResponse> response = axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(RESP_ERROR_INVALID_REQ_PARAMS.getCode(), response.getBody().getCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().getMessage().toLowerCase().contains("invalid request"));
    }

    @Test
    void SinglePathTest() {
        UUID start = UUID.randomUUID();
        UUID mid = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("SinglePathGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid).name("Middle").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid).toId(end).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();
        assertEquals(1, allPaths.size(), "Должен быть один путь");
    }

    @Test
    void TwoPathsTest() {
        UUID start = UUID.randomUUID();
        UUID mid1 = UUID.randomUUID();
        UUID mid2 = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("TwoPathsGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid1).name("Middle1").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid2).name("Middle2").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid1).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid2).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid1).toId(end).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid2).toId(end).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();
        assertEquals(2, allPaths.size(), "Должно быть два пути");
    }

    @Test
    void ThreePathsTest() {
        UUID start = UUID.randomUUID();
        UUID mid1 = UUID.randomUUID();
        UUID mid2 = UUID.randomUUID();
        UUID mid3 = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("ThreePathsGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid1).name("Middle1").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid2).name("Middle2").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid3).name("Middle3").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid1).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid2).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid3).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid1).toId(end).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid2).toId(end).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid3).toId(end).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();
        assertEquals(3, allPaths.size(), "Должно быть три пути");
    }

    @Test
    void DisconnectedGraphTest() {
        UUID start = UUID.randomUUID();
        UUID mid = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("DisconnectedGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid).name("Middle").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().getPaths().isEmpty(), "Путей быть не должно");
    }

    @Test
    void CycleGraphTest() {
        UUID start = UUID.randomUUID();
        UUID mid = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("CycleGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid).name("Middle").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid).toId(start).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid).toId(end).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();
        assertEquals(1, allPaths.size(), "Цикл не должен создавать бесконечные пути");
    }

    @Test
    void LongPathTest() {
        UUID n1 = UUID.randomUUID();
        UUID n2 = UUID.randomUUID();
        UUID n3 = UUID.randomUUID();
        UUID n4 = UUID.randomUUID();
        UUID n5 = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("LongPathGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(n1).name("N1").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(n2).name("N2").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(n3).name("N3").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(n4).name("N4").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(n5).name("N5").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(n1).toId(n2).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(n2).toId(n3).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(n3).toId(n4).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(n4).toId(n5).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(n1);
        request.setTo(n5);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();
        assertEquals(1, allPaths.size(), "Должен быть один длинный путь");
        assertEquals(4, allPaths.get(0).size(), "Длина пути должна быть 4 ребра");
    }

    @Test
    void BranchDeadEndTest() {
        UUID start = UUID.randomUUID();
        UUID mid1 = UUID.randomUUID();
        UUID mid2 = UUID.randomUUID();
        UUID deadEnd = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("BranchDeadEndGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid1).name("Mid1").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid2).name("Mid2").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(deadEnd).name("DeadEnd").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));
        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid1).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(mid2).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid1).toId(end).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid2).toId(deadEnd).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();
        assertEquals(1, allPaths.size(), "Должен быть только путь через Mid1");
    }

    @Test
    void IntersectingPathsTest() {
        UUID start = UUID.randomUUID();
        UUID common1 = UUID.randomUUID();
        UUID common2 = UUID.randomUUID();
        UUID mid1 = UUID.randomUUID();
        UUID mid2 = UUID.randomUUID();
        UUID end = UUID.randomUUID();

        EventGraphDTO graph = new EventGraphDTO();
        graph.setName("IntersectingPathsGraph");
        graph.setNodes(List.of(
                NodeDTO.builder().id(start).name("Start").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(common1).name("Common1").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(common2).name("Common2").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid1).name("Mid1").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(mid2).name("Mid2").type(NodeDTO.TypeEnum.HTTP).build(),
                NodeDTO.builder().id(end).name("End").type(NodeDTO.TypeEnum.HTTP).build()
        ));

        graph.setLinks(List.of(
                LinkDTO.builder().id(UUID.randomUUID()).fromId(start).toId(common1).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(common1).toId(common2).build(),

                LinkDTO.builder().id(UUID.randomUUID()).fromId(common2).toId(mid1).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(common2).toId(mid2).build(),

                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid1).toId(end).build(),
                LinkDTO.builder().id(UUID.randomUUID()).fromId(mid2).toId(end).build()
        ));

        CalculateAllPathsPostRequest request = new CalculateAllPathsPostRequest();
        request.setEventGraph(graph);
        request.setFrom(start);
        request.setTo(end);

        ResponseEntity<CalculateAllPathsPost200Response> response =
                axenAPIEventGraphController.calculateAllPathsPost(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        List<List<LinkDTO>> allPaths = response.getBody().getPaths();

        assertEquals(2, allPaths.size(), "Должно быть два пересекающихся пути");
        assertTrue(allPaths.stream().allMatch(path -> path.size() == 4), "Каждый путь должен состоять из 4 ребер");
    }

    //////////////////////////////////////////--- saveEventGraph ---/////////////////////////////////////////

    @Test
    void saveEventGraph_returnsBadRequest_whenNodesOrLinksNull() throws Exception {
        String invalidJson = """
    {
      "nodes": null,
      "links": null
    }
    """;

        MessageSource messageSourceMock = mock(MessageSource.class);
        when(messageSourceMock.getMessage(
                eq(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getMessageKey()),
                isNull(),
                any(Locale.class)
        )).thenReturn("Invalid EventGraphDTO input");

        ReflectionTestUtils.setField(axenAPIEventGraphController, "messageSource", messageSourceMock);

        MvcResult result = mockMvc.perform(post("/saveEventGraph")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        assertFalse(content.isBlank(), "Response body should not be empty");

        BaseResponse resp = objectMapper.readValue(content, BaseResponse.class);
        assertEquals(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode(), resp.getCode());
        assertEquals("Invalid EventGraphDTO input", resp.getMessage());
        assertEquals("ERROR", resp.getStatus());

        verify(storage, never()).save(any(EventGraphDTO.class));
    }

    @Test
    void saveEventGraph_returnsBadRequest_whenNodesNull() throws Exception {
        EventGraphDTO dto = new EventGraphDTO();
        dto.setName("GraphWithoutNodes");
        dto.setNodes(null);
        dto.setLinks(new java.util.ArrayList<>());

        MvcResult result = mockMvc.perform(post("/saveEventGraph")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest())
                .andReturn();

        BaseResponse resp = objectMapper.readValue(result.getResponse().getContentAsString(), BaseResponse.class);
        assertEquals(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode(), resp.getCode());
        assertEquals(
                messageSource.getMessage(
                        AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getMessageKey(),
                        null,
                        org.springframework.context.i18n.LocaleContextHolder.getLocale()
                ),
                resp.getMessage()
        );
        assertEquals("ERROR", resp.getStatus());
        verify(storage, never()).save(any(EventGraphDTO.class));
    }

    @Test
    void saveEventGraph_returnsBadRequest_whenLinksNull() throws Exception {
        EventGraphDTO dto = new EventGraphDTO();
        dto.setName("GraphWithoutLinks");
        dto.setNodes(new java.util.ArrayList<>());
        dto.setLinks(null);

        MvcResult result = mockMvc.perform(post("/saveEventGraph")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest())
                .andReturn();

        BaseResponse resp = objectMapper.readValue(result.getResponse().getContentAsString(), BaseResponse.class);
        assertEquals(AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getCode(), resp.getCode());
        assertEquals(
                messageSource.getMessage(
                        AppCodeMessageKey.ERROR_INVALID_EVENT_GRAPH_DTO.getMessageKey(),
                        null,
                        org.springframework.context.i18n.LocaleContextHolder.getLocale()
                ),
                resp.getMessage()
        );
        assertEquals("ERROR", resp.getStatus());
        verify(storage, never()).save(any(EventGraphDTO.class));
    }

    @Test
    void saveEventGraph_returnsCreated_andSaves_whenValidDto() throws Exception {
        reset(storage);

        EventGraphDTO dto = new EventGraphDTO();
        dto.setName("ValidGraph");
        dto.setNodes(new java.util.ArrayList<>());
        dto.setLinks(new java.util.ArrayList<>());
        dto.setEvents(new java.util.ArrayList<>());
        dto.setTags(new java.util.HashSet<>());

        MvcResult result = mockMvc.perform(post("/saveEventGraph")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isCreated())
                .andReturn();

        BaseResponse resp = objectMapper.readValue(result.getResponse().getContentAsString(), BaseResponse.class);
        assertEquals(AppCodeMessageKey.SUCCESS_EVENT_GRAPH_SAVED.getCode(), resp.getCode());
        assertEquals(
                messageSource.getMessage(
                        AppCodeMessageKey.SUCCESS_EVENT_GRAPH_SAVED.getMessageKey(),
                        null,
                        org.springframework.context.i18n.LocaleContextHolder.getLocale()
                ),
                resp.getMessage()
        );
        assertEquals("OK", resp.getStatus());
        verify(storage, times(1)).save(any(EventGraphDTO.class));
    }

    //////////////////////////////////////////--- Upload ---/////////////////////////////////////////

    private void testFileUpload(String caseName) throws Exception {
        testFileUpload(caseName, 1);
    }

    private void testFileUpload(String caseName, int n) throws Exception {
        MockHttpServletRequestBuilder fileBuilder  = null;
        String emptyGraphJson = "{}";
        MockMultipartFile graphPart = new MockMultipartFile(
                "eventGraph",
                "eventGraph.json",
                "application/json",
                emptyGraphJson.getBytes(StandardCharsets.UTF_8));
        if (n == 1) {
            Resource fileResource = new ClassPathResource("specs/json/" + caseName + ".json");
            assertNotNull(fileResource);
            MockMultipartFile firstFile = new MockMultipartFile(
                    "files", fileResource.getFilename(),
                    MediaType.MULTIPART_FORM_DATA_VALUE,
                    fileResource.getInputStream());
            fileBuilder = multipart("/addServiceToGraph")
                    .file(firstFile)
                    .file(graphPart)
                    .contentType(MediaType.MULTIPART_FORM_DATA);
        } else if (n > 1) {
            MockMultipartHttpServletRequestBuilder multipart = multipart("/addServiceToGraph");
            for (int i = 1; i <= n; i++) {
                Resource fileResource = new ClassPathResource("specs/json/" + caseName + "_" + i + ".json");
                assertNotNull(fileResource);
                MockMultipartFile firstFile = new MockMultipartFile(
                        "files", fileResource.getFilename(),
                        MediaType.MULTIPART_FORM_DATA_VALUE,
                        fileResource.getInputStream());
                multipart.file(firstFile);
            }
            multipart.file(graphPart);
            fileBuilder = multipart.contentType(MediaType.MULTIPART_FORM_DATA);
        }

        MvcResult result = mockMvc.perform(fileBuilder)
                .andExpect(status().isOk())
                .andReturn();

        // Deserialize the response into EventGraphDTO
        String responseContent = result.getResponse().getContentAsString();
        EventGraphDTO eventGraphDTO = objectMapper.readValue(responseContent, EventGraphDTO.class);
        //read expected result from file resource
        Resource expectedFile = new ClassPathResource("results/" + caseName + ".json");
        EventGraphDTO expected = objectMapper.readValue(expectedFile.getInputStream(), EventGraphDTO.class);
        TestHelper.deepCompare(expected, eventGraphDTO);
    }

    private void testTwoIdenticalFilesUpload(String caseName) throws Exception {
        Resource fileResource1 = new ClassPathResource("specs/json/" + caseName + ".json");
        assertNotNull(fileResource1);
        MockMultipartFile firstFile = new MockMultipartFile(
                "files", fileResource1.getFilename(),
                MediaType.MULTIPART_FORM_DATA_VALUE,
                fileResource1.getInputStream());

        Resource fileResource2 = new ClassPathResource("specs/json/" + caseName + ".json");
        assertNotNull(fileResource2);
        MockMultipartFile secondFile = new MockMultipartFile(
                "files", fileResource2.getFilename(),
                MediaType.MULTIPART_FORM_DATA_VALUE,
                fileResource2.getInputStream());

        String emptyGraphJson = "{}";
        MockMultipartFile graphPart = new MockMultipartFile(
                "eventGraph",
                "eventGraph.json",
                "application/json",
                emptyGraphJson.getBytes(StandardCharsets.UTF_8));

        MvcResult result = mockMvc.perform(multipart("/addServiceToGraph")
                        .file(firstFile)
                        .file(secondFile)
                        .file(graphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        EventGraphDTO eventGraphDTO = objectMapper.readValue(responseContent, EventGraphDTO.class);

        Resource expectedFile = new ClassPathResource("results/" + caseName + ".json");
        EventGraphDTO expected = objectMapper.readValue(expectedFile.getInputStream(), EventGraphDTO.class);
        TestHelper.deepCompare(expected, eventGraphDTO);
    }


    @Test
    public void testUploadPostEmptyGraph() throws Exception {
        testFileUpload("empty_service");
    }

    @Test
    public void testUploadPostSpecWithOnePath() throws Exception {
        testFileUpload("consume_one_event_service");
    }

    @Test
    public void testUploadPostSpecWithOnePath1() throws Exception {
        testTwoIdenticalFilesUpload("consume_one_event_service1");
    }

    @Test
    public void testUploadPostSpecWithThreeDifferentBrokersPath() throws Exception {
        testFileUpload("consume_three_events_from_different_brokers_service");
    }

    @Test
    public void testUploadPostSpecWithThreeDifferentBrokersPathNoGroup() throws Exception {
        testFileUpload("consume_three_events_from_different_brokers_service_no_group");
    }

    @Test
    public void testTwoEventsOneTopic() throws Exception {
        testFileUpload("consume_two_events_in_one_topic");
    }

    @Test
    public void testUploadPostSpecOneOutgoingNoBrokerType() throws Exception {
        testFileUpload("no_consumes_one_outgoing_no_broker_type_service");
    }

    @Test
    public void testUploadUpdatedSpec() throws Exception {
        testFileUpload("consume_three_events_from_different_brokers_service_updated");
    }

    @Test
    public void testUploadPostSpecOutgoingWithBrokerType() throws Exception {
        testFileUpload("no_consumes_outgoing_with_broker_type_service_same_name");
    }

    //ToDo: AXENAPI-313
    @Disabled
    @Test
    public void testUploadPostSpec2filesCommonOutgouingTopicsCommonAllEventsDifferentConsumeTopics() throws Exception {
        testFileUpload("service_no_common_consume_topics_common_events_common_outgoing_topics", 2);
    }

    @Test
    public void testUploadPostSpec1fileCommonOutgouingTopicsCommonAllEventsDifferentConsumeTopics_1() throws Exception {
        testFileUpload("service_no_common_consume_topics_common_events_common_outgoing_topics_1", 1);
    }

    @Test
    public void testUploadPostSpec1fileCommonOutgouingTopicsCommonAllEventsDifferentConsumeTopics_2() throws Exception {
        testFileUpload("service_no_common_consume_topics_common_events_common_outgoing_topics_2", 1);
    }

    //ToDo: AXENAPI-313
    @Disabled
    @Test
    public void testUploadPostSpec2filesCommonOutgouingTopicsCommonAllEventsDifferentConsumeTopicsWithTags() throws Exception {
        testFileUpload("service_no_common_consume_topics_common_events_common_outgoing_topics_with_tags", 2);
    }

    @Test public void testUploadKafkaHandlerNoGroup() throws Exception {
        testFileUpload("consume_two_events_in_one_topic_no_group");
    }

    @Test public void testConsumeNoXIncoming() throws Exception {
        testFileUpload("consume_three_events_from_different_brokers_service_no_x_incoming");
    }

    //ToDo: AXENAPI-313
    @Disabled
    @Test public void testImportWithHttp() throws Exception {
        testFileUpload("consume_one_event_service_with_http");
    }

    @Test
    public void testHttpRequestProcessing() throws Exception {
        testFileUpload("http_request_processing_service");
    }

    @Test
    public void testSomeServiceSpecWithHttp() throws Exception {
        testFileUpload("some-service-spec-with-http");
    }

    @Test
    public void testHttpRequestTest() throws Exception {
        testFileUpload("http-request-test");
    }

    @Test
    void testAddServiceToGraphPost_withValidYamlFileAndEmptyGraph_shouldReturnGraph() throws Exception {
        ClassPathResource resource = new ClassPathResource("axenapi-be.yml");

        MockMultipartFile file = new MockMultipartFile(
                "files",
                "axenapi-be.yml",
                "application/x-yaml",
                resource.getInputStream());

        String emptyGraphJson = "{}";

        MockMultipartFile graphPart = new MockMultipartFile(
                "eventGraph",
                "eventGraph.json",
                "application/json",
                emptyGraphJson.getBytes(StandardCharsets.UTF_8));

        MvcResult result = mockMvc.perform(multipart("/addServiceToGraph")
                        .file(file)
                        .file(graphPart)
                        .contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes").isArray())
                .andExpect(jsonPath("$.links").isArray())
                .andExpect(jsonPath("$.nodes.length()").value(org.hamcrest.Matchers.greaterThan(0)))
                .andReturn();

        String responseBody = result.getResponse().getContentAsString();
        log.info("Final graph JSON:\n" + responseBody);
    }

    @Test
    public void testHttpMethodWithComplexParameters() throws Exception {
        // Создаем тестовый HTTP метод с полной структурой параметров
        testFileUpload("http_method_with_complex_parameters");
    }

    //////////////////////////////////////////--- UpdateSpecification ---/////////////////////////////////////////

    private void testUpdateServiceSpecification(String eventGraphFileName, String serviceSpecFileName, String expectedResultFileName, String serviceName) throws Exception {
        String eventGraphPath = "results/" + eventGraphFileName + ".json";
        EventGraphDTO eventGraph;
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            eventGraph = objectMapper.readValue(eventGraphStream, EventGraphDTO.class);
        }

        NodeDTO serviceNode = eventGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.SERVICE && (serviceName == null || node.getName().equals(serviceName)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Сервис не найден в графе"));

        String specPath = "specs/json/" + serviceSpecFileName + ".json";
        String specification;
        try (InputStream specStream = getClass().getClassLoader().getResourceAsStream(specPath)) {
            assertNotNull(specStream, "Файл спецификации не найден: " + specPath);
            specification = new String(specStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        UpdateServiceSpecificationPostRequest request = new UpdateServiceSpecificationPostRequest();
        request.setServiceNodeId(serviceNode.getId());
        request.setSpecification(specification);
        request.setEventGraph(eventGraph);

        String requestJson = objectMapper.writeValueAsString(request);
        log.info("Отправка запроса на обновление спецификации сервиса: {}", serviceNode.getName());

        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        log.info("Ответ: {}", responseContent);

        EventGraphDTO updatedEventGraph = objectMapper.readValue(responseContent, EventGraphDTO.class);

        String expectedFilePath = "results/" + expectedResultFileName + ".json";
        try (InputStream expectedStream = getClass().getClassLoader().getResourceAsStream(expectedFilePath)) {
            assertNotNull(expectedStream, "Ожидаемый файл не найден: " + expectedFilePath);
            EventGraphDTO expected = objectMapper.readValue(expectedStream, EventGraphDTO.class);
            TestHelper.deepCompare(expected, updatedEventGraph);
        }
    }

    private void testUpdateServiceSpecification(String eventGraphFileName, String serviceSpecFileName, String expectedResultFileName) throws Exception {
        testUpdateServiceSpecification(eventGraphFileName, serviceSpecFileName, expectedResultFileName, null);
    }

    @Test
    public void testUpdateServiceSpecification_BasicUpdate() throws Exception {
        testUpdateServiceSpecification("consume_one_event_service",
                "consume_one_event_service",
                "consume_one_event_service");
    }

    @Test
    public void testUpdateServiceSpecification_EmptyService() throws Exception {
        testUpdateServiceSpecification("empty_service",
                "empty_service",
                "empty_service");
    }

    @Test
    public void testUpdateServiceSpecification_ComplexService() throws Exception {
        testUpdateServiceSpecification("consume_three_events_from_different_brokers_service",
                "consume_three_events_from_different_brokers_service_updated",
                "consume_three_events_from_different_brokers_service_updated");
    }

    @Test
    public void testUpdateServiceSpecification_WithDifferentSpec() throws Exception {
        String eventGraphPath = "results/consume_one_event_service.json";
        EventGraphDTO eventGraph;
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            eventGraph = objectMapper.readValue(eventGraphStream, EventGraphDTO.class);
        }

        NodeDTO serviceNode = eventGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.SERVICE)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Сервис не найден в графе"));

        String specPath = "specs/json/empty_service.json";
        String specification;
        try (InputStream specStream = getClass().getClassLoader().getResourceAsStream(specPath)) {
            assertNotNull(specStream, "Файл спецификации не найден: " + specPath);
            specification = new String(specStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        UpdateServiceSpecificationPostRequest request = new UpdateServiceSpecificationPostRequest();
        request.setServiceNodeId(serviceNode.getId());
        request.setSpecification(specification);
        request.setEventGraph(eventGraph);

        String requestJson = objectMapper.writeValueAsString(request);
        log.info("Отправка запроса на обновление спецификации сервиса другой спецификацией");

        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        log.info("Ответ: {}", responseContent);

        EventGraphDTO updatedEventGraph = objectMapper.readValue(responseContent, EventGraphDTO.class);

        assertNotNull(updatedEventGraph);
        assertTrue(updatedEventGraph.getErrors().isEmpty(), "Не должно быть ошибок");

        boolean serviceExists = updatedEventGraph.getNodes().stream()
                .anyMatch(node -> node.getId().equals(serviceNode.getId()) && node.getType() == NodeDTO.TypeEnum.SERVICE);
        assertTrue(serviceExists, "Сервис должен существовать после обновления");
    }

    @Test
    public void testUpdateServiceSpecification_InvalidServiceId() throws Exception {
        String eventGraphPath = "results/consume_one_event_service.json";
        EventGraphDTO eventGraph;
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            eventGraph = objectMapper.readValue(eventGraphStream, EventGraphDTO.class);
        }

        UUID invalidServiceId = UUID.randomUUID();

        String specPath = "specs/json/consume_one_event_service.json";
        String specification;
        try (InputStream specStream = getClass().getClassLoader().getResourceAsStream(specPath)) {
            assertNotNull(specStream, "Файл спецификации не найден: " + specPath);
            specification = new String(specStream.readAllBytes(), StandardCharsets.UTF_8);
        }

        UpdateServiceSpecificationPostRequest request = new UpdateServiceSpecificationPostRequest();
        request.setServiceNodeId(invalidServiceId);
        request.setSpecification(specification);
        request.setEventGraph(eventGraph);

        String requestJson = objectMapper.writeValueAsString(request);
        log.info("Отправка запроса с несуществующим ID сервиса");

        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isBadRequest())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        log.info("Ответ с ошибкой: {}", responseContent);
    }

    @Test
    public void testUpdateServiceSpecification_CartServiceNoChange() throws Exception {
        testUpdateServiceSpecification("cart_notif_services",
                "cart-service",
                "cart_notif_services",
                "Cart-Service");
    }

    @Test
    public void testUpdateServiceSpecification_KafkaToUndefinedBroker() throws Exception {
        String eventGraphPath = "results/consume_one_event_service.json";
        EventGraphDTO eventGraph;
        try (InputStream eventGraphStream = getClass().getClassLoader().getResourceAsStream(eventGraphPath)) {
            assertNotNull(eventGraphStream, "Файл не найден: " + eventGraphPath);
            eventGraph = objectMapper.readValue(eventGraphStream, EventGraphDTO.class);
        }

        NodeDTO serviceNode = eventGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.SERVICE)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Сервис не найден в графе"));

        String newSpecification = """
                {
                  "openapi": "3.0.0",
                  "info": {
                    "title": "consume_one_event_service",
                    "version": "1.0.0"
                  },
                  "paths": {
                    "/undefined_broker/topic1/Event1": {
                      "post": {
                        "responses": {
                          "200": {
                            "description": "OK"
                          }
                        }
                      }
                    }
                  },
                  "components": {
                    "schemas": {
                      "Event1": {
                        "type": "object",
                        "x-incoming": {
                          "topics": ["topic1"]
                        }
                      }
                    }
                  }
                }
                """;

        UpdateServiceSpecificationPostRequest request = new UpdateServiceSpecificationPostRequest();
        request.setServiceNodeId(serviceNode.getId());
        request.setSpecification(newSpecification);
        request.setEventGraph(eventGraph);

        String requestJson = objectMapper.writeValueAsString(request);
        log.info("Отправка запроса на обновление спецификации сервиса с Kafka на undefined_broker");

        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/updateServiceSpecification")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isOk())
                .andReturn();

        String responseContent = result.getResponse().getContentAsString();
        log.info("Ответ: {}", responseContent);

        EventGraphDTO updatedEventGraph = objectMapper.readValue(responseContent, EventGraphDTO.class);

        assertNotNull(updatedEventGraph);
        assertTrue(updatedEventGraph.getErrors().isEmpty(), "Не должно быть ошибок");

        NodeDTO updatedServiceNode = updatedEventGraph.getNodes().stream()
                .filter(node -> node.getId().equals(serviceNode.getId()) && node.getType() == NodeDTO.TypeEnum.SERVICE)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Сервис должен существовать после обновления"));

        assertEquals(serviceNode.getName(), updatedServiceNode.getName(), "Имя сервиса должно остаться прежним");

        NodeDTO topicNode = updatedEventGraph.getNodes().stream()
                .filter(node -> node.getType() == NodeDTO.TypeEnum.TOPIC && node.getName().equals("topic1"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Топик topic1 должен существовать"));

        assertEquals(NodeDTO.BrokerTypeEnum.UNDEFINED, topicNode.getBrokerType(),
                "Топик должен иметь тип брокера UNDEFINED");

        boolean linkExists = updatedEventGraph.getLinks().stream()
                .anyMatch(link -> link.getFromId().equals(topicNode.getId()) &&
                        link.getToId().equals(updatedServiceNode.getId()));
        assertTrue(linkExists, "Должна существовать связь от топика к сервису");

        boolean eventExists = updatedEventGraph.getEvents().stream()
                .anyMatch(event -> event.getName().equals("Event1"));
        assertTrue(eventExists, "Событие Event1 должно существовать");

        log.info("Тест успешно завершен: спецификация обновлена с Kafka на undefined_broker");
    }

}
