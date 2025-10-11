package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import pro.axenix_innovation.axenapi.web.model.*;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

public class OpenApiHelperTest {

    private static final ObjectMapper jsonMapper = new ObjectMapper()
        .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    @Test
    void testCreateHttpResponsesWithDefinedResponses() throws JsonProcessingException {
        // GIVEN - узел с определенными HTTP ответами
        NodeDTO node = new NodeDTO();
        
        HttpResponseDTO response400 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._400)
                .description("Bad Request");
        
        HttpResponseDTO response500 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._500)
                .description("Internal Server Error");
        
        node.setHttpResponses(Arrays.asList(response400, response500));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - должны быть только определенные ответы
        assertEquals(2, responses.size());
        assertTrue(responses.containsKey("400"));
        assertTrue(responses.containsKey("500"));
        assertFalse(responses.containsKey("200"));
        assertFalse(responses.containsKey("404"));
        
        assertEquals("Bad Request", responses.get("400").getDescription());
        assertEquals("Internal Server Error", responses.get("500").getDescription());
    }

    @Test
    void testCreateHttpResponsesWithSuccessResponseWithoutContent() throws JsonProcessingException {
        // GIVEN - узел с 200 ответом без контента
        NodeDTO node = new NodeDTO();
        
        HttpResponseDTO response200 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._200)
                .description("Success");
        
        node.setHttpResponses(Collections.singletonList(response200));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - по новой логике контент не подставляется автоматически без eventId
        assertEquals(1, responses.size());
        assertTrue(responses.containsKey("200"));
        
        ApiResponse successResponse = responses.get("200");
        assertEquals("Success", successResponse.getDescription());
        assertNull(successResponse.getContent());
    }

    private static Content generateCustomContent(HttpContentTypeEnum type) {
        var properties = Map.ofEntries(
            Map.entry(
                RandomStringUtils.insecure().nextAlphabetic(10),
                new Schema<>()
                    .type("string")
            ),
            Map.entry(
                RandomStringUtils.insecure().nextAlphabetic(10),
                new Schema<>()
                    .type("string")
            )
        );
        
        var schema = new Schema<>()
            .type("object")
            .description(RandomStringUtils.insecure().nextAlphabetic(10))
            .example(RandomStringUtils.insecure().nextAlphabetic(10))
            .required(List.copyOf(properties.keySet()))
            .properties(properties);
        
        var media = new MediaType();
        media.setSchema(schema);
        
        var content = new Content();
        content.addMediaType(type.toString(), media);
        
        return content;
    }

    private static String mapToJsonString(Content content) {
        try {
            return jsonMapper.writeValueAsString(Map.of("content", content));
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }
    
    public static Stream<Pair<HttpContentDTO, MediaType>> caseForCheckCustomContent() {
        return Arrays.stream(HttpContentTypeEnum.values())
            .filter(t -> !t.equals(HttpContentTypeEnum.APPLICATION_JSON))
            .filter(t -> !t.equals(HttpContentTypeEnum.MULTIPART_FORM_DATA))
            .map(t -> {
                var content = generateCustomContent(t);
                
                return Pair.of(
                    HttpContentDTO.builder()
                        .mediaType(t)
                        .body(
                            HttpContentBodyDefault.builder()
                                .type(t.toString())
                                .description(mapToJsonString(content))
                                .format(HttpContentBodyDefault.FormatEnum.JSON)
                                .build()
                        )
                        .build(),
                    content.get(t.toString())
                );
            });
    }

    @ParameterizedTest
    @MethodSource("caseForCheckCustomContent")
    void testCreateHttpRequestBodyWithCustomContent(Pair<HttpContentDTO, MediaType> pair) throws JsonProcessingException {
        // GIVEN - узел с кастомным контентом
        NodeDTO node = new NodeDTO();;

        var request = new HttpRequestBodyDTO();
        request.setRequired(true);
        request.setDescription(RandomStringUtils.insecure().nextAlphabetic(10));
        request.setContent(Collections.singletonList(pair.getKey()));

        node.setHttpRequestBody(request);

        // WHEN
        RequestBody result = OpenApiHelper.createHttpRequestBody(UUID.randomUUID().toString(), node);

        // THEN - должен использоваться кастомный контент
        assertTrue(result.getRequired());
        assertEquals(request.getDescription(), result.getDescription());

        MediaType mediaType = result.getContent().get(pair.getKey().getMediaType().toString());

        assertThat(mediaType.getSchema())
            .extracting(
                "type", "description",
                "example"
            )
            .containsExactly(
                pair.getValue().getSchema().getType(),
                pair.getValue().getSchema().getDescription(),
                pair.getValue().getSchema().getExample()
            );

        assertThat(mediaType.getSchema().getRequired())
            .containsExactlyInAnyOrderElementsOf(
                pair.getValue().getSchema().getRequired()
            );

        Map<String, Schema> map = pair.getValue().getSchema().getProperties();

        assertThat(mediaType.getSchema().getProperties().keySet())
            .containsExactlyInAnyOrderElementsOf(
                pair.getValue().getSchema().getProperties().keySet()
            );
        assertThat(mediaType.getSchema().getProperties().values())
            .extracting("type")
            .containsExactlyInAnyOrderElementsOf(
                map.values()
                    .stream()
                    .map(s -> s.getType())
                    .collect(Collectors.toList())
            );
    }
    
    @ParameterizedTest
    @MethodSource("caseForCheckCustomContent")
    void testCreateHttpResponsesWithCustomContent(Pair<HttpContentDTO, MediaType> pair) throws JsonProcessingException {
        // GIVEN - узел с кастомным контентом
        NodeDTO node = new NodeDTO();;
        
        HttpResponseDTO response = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._200)
                .description("Success")
                .content(Collections.singletonList(pair.getKey()));

        node.setHttpResponses(Collections.singletonList(response));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - должен использоваться кастомный контент
        assertEquals(1, responses.size());
        assertTrue(responses.containsKey("200"));
        
        ApiResponse badRequestResponse = responses.get("200");
        assertEquals("Success", badRequestResponse.getDescription());
        assertNotNull(badRequestResponse.getContent());
        
        MediaType mediaType = badRequestResponse.getContent().get(pair.getKey().getMediaType().toString());
        
        assertThat(mediaType.getSchema())
            .extracting(
                "type", "description",
                "example"
            )
            .containsExactly(
                pair.getValue().getSchema().getType(),
                pair.getValue().getSchema().getDescription(),
                pair.getValue().getSchema().getExample()
            );

        assertThat(mediaType.getSchema().getRequired())
            .containsExactlyInAnyOrderElementsOf(
                pair.getValue().getSchema().getRequired()
            );

        Map<String, Schema> map = pair.getValue().getSchema().getProperties();
        
        assertThat(mediaType.getSchema().getProperties().keySet())
            .containsExactlyInAnyOrderElementsOf(
                pair.getValue().getSchema().getProperties().keySet()
            );
        assertThat(mediaType.getSchema().getProperties().values())
            .extracting("type")
            .containsExactlyInAnyOrderElementsOf(
                map.values()
                    .stream()
                    .map(s -> s.getType())
                    .collect(Collectors.toList())
            );
    }

    private static final UUID eventId = UUID.randomUUID();
    private static final Map<UUID, String> eventMap = Map.of(eventId, RandomStringUtils.insecure().nextAlphabetic(10), UUID.randomUUID(), "");
    
    private static MediaType generateMultipartType(UUID eventId, Map<String, HttpContentBodyMultipart.InnerEnum> fields) {
        var properties = new HashMap<>();
        properties.put("event", new Schema<>().$ref("#/components/schemas/" + eventMap.get(eventId)));
        
        fields.entrySet()
            .stream()
            .filter(e -> !e.getKey().equals("event"))
            .map(e ->
                Map.entry(
                    e.getKey(),
                    e.getValue().equals(HttpContentBodyMultipart.InnerEnum.SINGLE)
                        ? new Schema<>()
                            .type("string")
                            .format("binary")
                        : new Schema<>()
                            .type("array")
                            .items(
                                new Schema<>()
                                    .type("string")
                                    .format("binary")
                            )
                )
            ).forEach(e -> properties.put(e.getKey(), e.getValue()));

        var schema = new Schema<>()
            .type("object")
            .required(List.copyOf(properties.keySet()))
            .properties(properties);

        var media = new MediaType();
        media.setSchema(schema);

        return media;
    }
    
    @Test
    void testCreateHttpRequestBodyWithMultipartContent() throws JsonProcessingException {
        // given
        final var file = "file";
        final var files = "files";
        final var event = "event";
        var propMap = Map.ofEntries(
            Map.entry(file, HttpContentBodyMultipart.InnerEnum.SINGLE),
            Map.entry(files, HttpContentBodyMultipart.InnerEnum.LIST)
        );
        
        var content = HttpContentDTO.builder()
            .mediaType(HttpContentTypeEnum.MULTIPART_FORM_DATA)
            .body(
                HttpContentBodyMultipart.builder()
                    .type(HttpContentTypeEnum.MULTIPART_FORM_DATA.toString())
                    .eventId(eventId)
                    .files(propMap)
                    .build()
            )
            .build();
        var expectedMultipartType = generateMultipartType(eventId, propMap);
        var expectedEventRef = "#/components/schemas/" + eventMap.get(eventId);
        
        NodeDTO node = new NodeDTO();;

        var request = new HttpRequestBodyDTO();
        request.setRequired(true);
        request.setDescription(RandomStringUtils.insecure().nextAlphabetic(10));
        request.setContent(Collections.singletonList(content));

        node.setHttpRequestBody(request);
        
        OpenApiHelper.setEventIdToName(eventMap);

        // when
        RequestBody result = OpenApiHelper.createHttpRequestBody(UUID.randomUUID().toString(), node);

        // then
        assertTrue(result.getRequired());
        assertEquals(request.getDescription(), result.getDescription());

        MediaType mediaType = result.getContent().get(HttpContentTypeEnum.MULTIPART_FORM_DATA.toString());

        assertThat(mediaType.getSchema().getRequired())
            .containsExactlyInAnyOrderElementsOf(
                expectedMultipartType.getSchema().getRequired()
            );

        Map<String, Schema> map = mediaType.getSchema().getProperties();
        
        Schema eventSchema = map.get(event);
        assertThat(eventSchema)
            .extracting(Schema::get$ref)
            .isEqualTo(expectedEventRef);
        
        Schema fileSchema = map.get(file);
        Schema filesSchema = map.get(files);

        assertThat(fileSchema)
            .extracting(Schema::getType, Schema::getFormat)
            .containsExactly("string", "binary");

        assertThat(filesSchema)
            .extracting(Schema::getType, s -> s.getItems().getType(), s -> s.getItems().getFormat())
            .containsExactly("array", "string", "binary");
    }

    @Test
    void testCreateHttpResponsesWithMultipartContent() throws JsonProcessingException {
        // given
        final var file = "file";
        final var files = "files";
        final var event = "event";
        var propMap = Map.ofEntries(
            Map.entry(file, HttpContentBodyMultipart.InnerEnum.SINGLE),
            Map.entry(files, HttpContentBodyMultipart.InnerEnum.LIST)
        );

        var content = HttpContentDTO.builder()
            .mediaType(HttpContentTypeEnum.MULTIPART_FORM_DATA)
            .body(
                HttpContentBodyMultipart.builder()
                    .type(HttpContentTypeEnum.MULTIPART_FORM_DATA.toString())
                    .eventId(eventId)
                    .files(propMap)
                    .build()
            )
            .build();
        var expectedMultipartType = generateMultipartType(eventId, propMap);
        var expectedEventRef = "#/components/schemas/" + eventMap.get(eventId);

        NodeDTO node = new NodeDTO();;

        HttpResponseDTO response = new HttpResponseDTO()
            .statusCode(HttpStatusCodeEnum._200)
            .description("Success")
            .content(Collections.singletonList(content));

        node.setHttpResponses(Collections.singletonList(response));

        OpenApiHelper.setEventIdToName(eventMap);

        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);

        // THEN - должен использоваться кастомный контент
        assertEquals(1, responses.size());
        assertTrue(responses.containsKey("200"));

        ApiResponse apiResponse = responses.get("200");
        assertEquals("Success", apiResponse.getDescription());
        assertNotNull(apiResponse.getContent());

        MediaType mediaType = apiResponse.getContent().get(HttpContentTypeEnum.MULTIPART_FORM_DATA.toString());

        assertThat(mediaType.getSchema().getRequired())
            .containsExactlyInAnyOrderElementsOf(
                expectedMultipartType.getSchema().getRequired()
            );

        Map<String, Schema> map = mediaType.getSchema().getProperties();

        Schema eventSchema = map.get(event);
        assertThat(eventSchema)
            .extracting(Schema::get$ref)
            .isEqualTo(expectedEventRef);

        Schema fileSchema = map.get(file);
        Schema filesSchema = map.get(files);

        assertThat(fileSchema)
            .extracting(Schema::getType, Schema::getFormat)
            .containsExactly("string", "binary");

        assertThat(filesSchema)
            .extracting(Schema::getType, s -> s.getItems().getType(), s -> s.getItems().getFormat())
            .containsExactly("array", "string", "binary");
    }

    @Test
    void testCreateHttpResponsesWithNullHttpResponses() throws JsonProcessingException {
        // GIVEN - узел без HTTP ответов
        NodeDTO node = new NodeDTO();
        node.setHttpResponses(null);
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - должен вернуться пустой объект ответов
        assertNotNull(responses);
        assertEquals(0, responses.size());
    }

    @Test
    void testCreateHttpResponsesWithEmptyHttpResponses() throws JsonProcessingException {
        // GIVEN - узел с пустым списком HTTP ответов
        NodeDTO node = new NodeDTO();
        node.setHttpResponses(Collections.emptyList());
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - должен вернуться пустой объект ответов
        assertNotNull(responses);
        assertEquals(0, responses.size());
    }

    @Test
    void testCreateHttpResponsesWithMultipleContentTypes() throws JsonProcessingException {
        // GIVEN - узел с несколькими типами контента
        NodeDTO node = new NodeDTO();
        
        HttpContentDTO jsonContent = new HttpContentDTO()
                .mediaType(HttpContentTypeEnum.APPLICATION_JSON);
        
        HttpContentDTO textContent = new HttpContentDTO()
                .mediaType(HttpContentTypeEnum.TEXT_PLAIN);
        
        HttpResponseDTO response400 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._400)
                .description("Bad Request with multiple content types")
                .content(Arrays.asList(jsonContent, textContent));
        
        node.setHttpResponses(Collections.singletonList(response400));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - должны быть оба типа контента
        assertEquals(1, responses.size());
        assertTrue(responses.containsKey("400"));
        
        ApiResponse badRequestResponse = responses.get("400");
        assertNotNull(badRequestResponse.getContent());
        assertEquals(2, badRequestResponse.getContent().size());
        
        // Проверяем JSON контент
        MediaType jsonMediaType = badRequestResponse.getContent().get("application/json");
        assertNotNull(jsonMediaType);
        assertNull(jsonMediaType.getSchema());
        
        // Проверяем текстовый контент
        MediaType textMediaType = badRequestResponse.getContent().get("text/plain");
        assertNotNull(textMediaType);
        assertNull(textMediaType.getSchema());
    }

    @Test
    void testCreateHttpResponsesWithNon200SuccessCode() throws JsonProcessingException {
        // GIVEN - узел с 201 ответом без контента
        NodeDTO node = new NodeDTO();
        
        HttpResponseDTO response201 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._201)
                .description("Created");
        
        node.setHttpResponses(Collections.singletonList(response201));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - 201 ответ НЕ должен получить схему события по умолчанию (только 200)
        assertEquals(1, responses.size());
        assertTrue(responses.containsKey("201"));
        
        ApiResponse createdResponse = responses.get("201");
        assertEquals("Created", createdResponse.getDescription());
        assertNull(createdResponse.getContent()); // Контент не должен быть добавлен автоматически
    }

    @Test
    void testCreateHttpResponsesWithMixedResponses() throws JsonProcessingException {
        // GIVEN - узел со смешанными ответами: 200 без контента, 400 с контентом, 500 без контента
        NodeDTO node = new NodeDTO();
        
        HttpResponseDTO response200 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._200)
                .description("Success");
        
        HttpContentDTO errorContent = new HttpContentDTO()
                .mediaType(HttpContentTypeEnum.APPLICATION_JSON);
        
        HttpResponseDTO response400 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._400)
                .description("Bad Request")
                .content(Collections.singletonList(errorContent));
        
        HttpResponseDTO response500 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._500)
                .description("Internal Server Error");
        
        node.setHttpResponses(Arrays.asList(response200, response400, response500));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN
        assertEquals(3, responses.size());
        
        // 200 ответ не должен иметь контента без eventId
        ApiResponse successResponse = responses.get("200");
        assertNull(successResponse.getContent());
        
        // 400 ответ не содержит схему (нет eventId)
        ApiResponse badRequestResponse = responses.get("400");
        assertNotNull(badRequestResponse.getContent());
        assertNull(badRequestResponse.getContent().get("application/json").getSchema());
        
        // 500 ответ не должен иметь контента
        ApiResponse serverErrorResponse = responses.get("500");
        assertNull(serverErrorResponse.getContent());
    }

    @Test
    void testCreateHttpResponsesWithEmptyContent() throws JsonProcessingException {
        // GIVEN - узел с ответом, у которого пустой список контента
        NodeDTO node = new NodeDTO();
        
        HttpResponseDTO response400 = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._400)
                .description("Bad Request")
                .content(Collections.emptyList()); // Пустой список контента
        
        node.setHttpResponses(Collections.singletonList(response400));
        
        // WHEN
        ApiResponses responses = OpenApiHelper.createHttpResponses(UUID.randomUUID(), node);
        
        // THEN - ответ не должен иметь контента
        assertEquals(1, responses.size());
        ApiResponse badRequestResponse = responses.get("400");
        assertNull(badRequestResponse.getContent());
    }
}