package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pro.axenix_innovation.axenapi.web.model.*;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class OpenApiContentGenerationTest {

    private UUID eventId;

    @BeforeEach
    void setUp() {
        eventId = UUID.randomUUID();
        OpenApiHelper.setEventIdToName(Map.of(eventId, "MyEvent"));
    }

    @Test
    void requestBodySetsRefOnlyWhenEventIdPresent() throws JsonProcessingException {
        NodeDTO node = new NodeDTO();
        HttpRequestBodyDTO body = new HttpRequestBodyDTO();
        body.setRequired(true);
        HttpContentDTO content = new HttpContentDTO();
        content.setMediaType(HttpContentTypeEnum.APPLICATION_JSON);
        content.setEventId(eventId);
        body.setContent(Collections.singletonList(content));
        node.setHttpRequestBody(body);

        RequestBody rb = OpenApiHelper.createHttpRequestBody(null, node);
        assertNotNull(rb);
        assertNotNull(rb.getContent());
        Schema<?> schema = rb.getContent().get("application/json").getSchema();
        assertNotNull(schema);
        assertEquals("#/components/schemas/MyEvent", schema.get$ref());
    }

    @Test
    void responseSetsRefOnlyWhenEventIdPresent() throws com.fasterxml.jackson.core.JsonProcessingException {
        NodeDTO node = new NodeDTO();
        HttpContentDTO content = new HttpContentDTO();
        content.setMediaType(HttpContentTypeEnum.APPLICATION_JSON);
        content.setEventId(eventId);
        HttpResponseDTO resp = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._200)
                .description("ok")
                .content(Collections.singletonList(content));
        node.setHttpResponses(Collections.singletonList(resp));

        ApiResponses responses = OpenApiHelper.createHttpResponses(null, node);
        assertTrue(responses.containsKey("200"));
        Schema<?> schema = responses.get("200").getContent().get("application/json").getSchema();
        assertNotNull(schema);
        assertEquals("#/components/schemas/MyEvent", schema.get$ref());
    }

    @Test
    void noContentGeneratedWithoutEventId() throws com.fasterxml.jackson.core.JsonProcessingException {
        NodeDTO node = new NodeDTO();
        HttpResponseDTO resp = new HttpResponseDTO()
                .statusCode(HttpStatusCodeEnum._200)
                .description("ok");
        node.setHttpResponses(Collections.singletonList(resp));

        ApiResponses responses = OpenApiHelper.createHttpResponses(null, node);
        assertTrue(responses.containsKey("200"));
        assertNull(responses.get("200").getContent());
    }
}
