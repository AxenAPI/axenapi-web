package pro.axenix_innovation.axenapi.web.util;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.MessageSource;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SolidOpenAPITranslatorTest {

    private MessageHelper messageHelper;

    @BeforeEach
    void setUp() {
        messageHelper = mock(MessageHelper.class);
        when(messageHelper.getMessage(anyString(), any())).thenReturn("stub message");
        when(messageHelper.getMessage(any(AppCodeMessageKey.class), any())).thenReturn("stub message");
    }

    @Test
    void testGetWithoutRequestBody() throws OpenAPISpecParseException {
        String spec = """
openapi: 3.0.0
info:
  title: Simple API
  version: 1.0.0
paths:
  /test:
    get:
      summary: Simple get request
      responses:
        '200':
          description: OK
""";
        EventGraphFacade graph = SolidOpenAPITranslator.parseOPenAPI(spec, messageHelper);
        assertNotNull(graph);
        assertEquals(2, graph.getNodes().size());
        assertEquals(1, graph.getLinks().size());
        assertNull(graph.getLinks().get(0).getEventId());
    }

    @Test
    void shouldSuccessfullyParseSpecToGraphWithCustomBodyContent() throws Exception {
        // given
        String jsonSpec = Files.readString(
            Paths.get("src/test/resources/specs/json/consume_http_nodes_with_custom_body.json"),
            StandardCharsets.UTF_8
        );

        // when
        var graphFacade = SolidOpenAPITranslator.parseOPenAPI(jsonSpec, messageHelper);

        var requestId = Arrays.stream(graphFacade.getEvents())
                .filter(e -> e.getName().equals("Request"))
                .map(EventDTO::getId)
                .findFirst().get();
        var responseId = Arrays.stream(graphFacade.getEvents())
                .filter(e -> e.getName().equals("Response"))
                .map(EventDTO::getId)
                .findFirst().get();
        
        // then
        assertThat(graphFacade.getNodes())
            .filteredOn(n -> n.getType().equals(NodeDTO.TypeEnum.HTTP))
            .extracting("name", "methodType", "httpRequestBody", "httpResponses")
            .containsExactlyInAnyOrderElementsOf(
                List.of(
                    Tuple.tuple(
                        "GET /events",
                        NodeDTO.MethodTypeEnum.GET,
                        null,
                        List.of(
                            new HttpResponseDTO(
                                HttpStatusCodeEnum._200,
                                null,
                                Collections.emptyList(),
                                List.of(
                                    new HttpContentDTO(
                                        HttpContentTypeEnum.TEXT_PLAIN,
                                        null,
                                        Collections.emptyList(),
                                        new HttpContentBodyDefault(
                                            HttpContentTypeEnum.TEXT_PLAIN.toString(),
                                            "{\"content\":{\"text/plain\":{\"schema\":{\"required\":[\"field1\",\"field2\"],\"type\":\"object\",\"properties\":{\"field1\":{\"type\":\"string\",\"exampleSetFlag\":false,\"types\":[\"string\"]},\"field2\":{\"$ref\":\"#/components/schemas/Request\",\"exampleSetFlag\":false}},\"description\":\"Тестовый объект\",\"example\":\"example\",\"exampleSetFlag\":true,\"types\":[\"object\"]},\"exampleSetFlag\":false}}}",
                                            HttpContentBodyDefault.FormatEnum.JSON
                                        ),
                                        null
                                    )
                                )
                            )
                        )
                    ),
                    Tuple.tuple(
                        "POST /events",
                        NodeDTO.MethodTypeEnum.POST,
                        new HttpRequestBodyDTO(
                            null,
                            false,
                            List.of(
                                new HttpContentDTO(
                                    HttpContentTypeEnum.TEXT_PLAIN,
                                    null,
                                    Collections.emptyList(),
                                    new HttpContentBodyDefault(
                                        HttpContentTypeEnum.TEXT_PLAIN.toString(),
                                        "{\"content\":{\"text/plain\":{\"schema\":{\"required\":[\"field1\",\"field2\"],\"type\":\"object\",\"properties\":{\"field1\":{\"type\":\"string\",\"exampleSetFlag\":false,\"types\":[\"string\"]},\"field2\":{\"$ref\":\"#/components/schemas/HttpContentTypeItem\",\"exampleSetFlag\":false}},\"description\":\"Тестовый объект\",\"example\":\"example\",\"exampleSetFlag\":true,\"types\":[\"object\"]},\"exampleSetFlag\":false}}}",
                                        HttpContentBodyDefault.FormatEnum.JSON
                                    ),
                                    null
                                )
                            )
                        ),
                        List.of(
                            new HttpResponseDTO(
                                HttpStatusCodeEnum._200,
                                null,
                                Collections.emptyList(),
                                Collections.emptyList()
                            )
                        )
                    ),
                    Tuple.tuple(
                        "PATCH /events",
                        NodeDTO.MethodTypeEnum.PATCH,
                        new HttpRequestBodyDTO(
                            null,
                            false,
                            List.of(
                                new HttpContentDTO(
                                    HttpContentTypeEnum.APPLICATION_JSON,
                                    null,
                                    Collections.emptyList(),
                                    new HttpContentBodyEventReference(
                                        HttpContentTypeEnum.APPLICATION_JSON.toString(),
                                        requestId
                                    ),
                                    // todo: deprecated
                                    requestId
                                ),

                                new HttpContentDTO(
                                    HttpContentTypeEnum.MULTIPART_FORM_DATA,
                                    null,
                                    Collections.emptyList(),
                                    new HttpContentBodyMultipart(
                                        Map.ofEntries(
                                            Map.entry("file", HttpContentBodyMultipart.InnerEnum.SINGLE),
                                            Map.entry("files", HttpContentBodyMultipart.InnerEnum.LIST)
                                        ),
                                        HttpContentTypeEnum.MULTIPART_FORM_DATA.toString(),
                                        requestId
                                    ),
                                    // todo: deprecated
                                    requestId
                                )
                            )
                        ),
                        List.of(
                            new HttpResponseDTO(
                                HttpStatusCodeEnum._200,
                                null,
                                Collections.emptyList(),
                                List.of(
                                    new HttpContentDTO(
                                        HttpContentTypeEnum.APPLICATION_JSON,
                                        null,
                                        Collections.emptyList(),
                                        new HttpContentBodyEventReference(
                                            HttpContentTypeEnum.APPLICATION_JSON.toString(),
                                            responseId
                                        ),
                                        // todo: deprecated
                                        responseId
                                    ),

                                    new HttpContentDTO(
                                        HttpContentTypeEnum.MULTIPART_FORM_DATA,
                                        null,
                                        Collections.emptyList(),
                                        new HttpContentBodyMultipart(
                                            Map.ofEntries(
                                                Map.entry("file", HttpContentBodyMultipart.InnerEnum.SINGLE),
                                                Map.entry("files", HttpContentBodyMultipart.InnerEnum.LIST)
                                            ),
                                            HttpContentTypeEnum.MULTIPART_FORM_DATA.toString(),
                                            responseId
                                        ),
                                        // todo: deprecated
                                        responseId
                                    )
                                )
                            )
                        )
                    )
                )
            );
    }
}
