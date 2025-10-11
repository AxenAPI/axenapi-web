package pro.axenix_innovation.axenapi.web.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import pro.axenix_innovation.axenapi.web.exception.eventGraph.OpenAPISpecParseException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.JsonToSchemaGenerationService;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.SchemaToJsonService;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.*;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
public class AxenAPIJsonSchemaController implements JsonApi {

    private final MessageHelper messageHelper;
    private final JsonToSchemaGenerationService jsonToSchemaGenerationService;

    @Override
    public ResponseEntity generateJsonExamplePost(
            @Valid @RequestBody GenerateJsonExamplePostRequest request) {
        log.info(messageHelper.getMessage("axenapi.info.received.json.schema", request.getJsonSchema()));

        JsonNode schemaNode;
        try {
            schemaNode = new ObjectMapper().readTree(request.getJsonSchema());
        } catch (JsonProcessingException e) {
            throw new OpenAPISpecParseException(e.getMessage(), RESP_ERROR_INVALID_INPUT_DATA);
        } catch (IllegalArgumentException e) {
            throw new OpenAPISpecParseException(e.getMessage(), RESP_ERROR_PROCESSING_JSON_SCHEMA);
        }

        String generatedJson = SchemaToJsonService.generateJsonFromSchema(schemaNode);

        log.info(messageHelper.getMessage("axenapi.info.gen.json.example", generatedJson));

        GenerateJsonExamplePost200Response response = new GenerateJsonExamplePost200Response();
        response.setJsonExample(generatedJson);
        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity generateJsonSchemaPost(@Valid @RequestBody GenerateJsonSchemaPostRequest request) {
        String generatedSchema = jsonToSchemaGenerationService.generateSchema(request.getJsonInput());

        GenerateJsonSchemaPost200Response response = new GenerateJsonSchemaPost200Response();
        response.setSchema(generatedSchema);
        return ResponseEntity.ok(response);
    }

}
