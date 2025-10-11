package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.util.SchemaProcessor;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@UtilityClass
public class OpenApiHelper {
    public static final String EXT_X_AXENAPI_UUID = "x-axenapi-uuid";
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final Map<UUID, String> EVENT_ID_TO_NAME = new HashMap<>();

    // todo: рефакторинг подхода с установкой значений для статического поля. 
    // При такой реализации напрашивается создание отдельных инстансов с собственным состоянием
    public static void setEventIdToName(Map<UUID, String> map) {
        EVENT_ID_TO_NAME.clear();
        EVENT_ID_TO_NAME.putAll(map == null ? Map.of() : map);
    }

    public static ApiResponses createSimpleResponses() {
        ApiResponses apiResponses = new ApiResponses();
        ApiResponse apiResponse = new ApiResponse();
        apiResponse.setDescription("Event sent successfully");
        apiResponses.addApiResponse("200", apiResponse);
        return apiResponses;
    }

    public static void ensureComponents(OpenAPI openAPI) {
        if (openAPI.getComponents() == null) {
            openAPI.setComponents(new Components());
        }
        if (openAPI.getComponents().getSchemas() == null) {
            openAPI.getComponents().setSchemas(new HashMap<>());
        }
    }

    public static Schema<?> getOrCreateSchema(OpenAPI openAPI, EventDTO event) throws JsonProcessingException {
        String eventName = event.getName();
        if (eventName == null || eventName.isBlank()) {
            throw new IllegalArgumentException("Event name is missing");
        }

        Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        Schema<?> schema = schemas.get(eventName);
        if (schema == null) {
            schema = SchemaProcessor.deserializeSchema(event.getSchema());
            if (schema.getExtensions() == null) {
                schema.setExtensions(new HashMap<>());
            }
            // propagate eventDescription into schema.description if absent
            if (event.getEventDescription() != null && (schema.getDescription() == null || schema.getDescription().isBlank())) {
                schema.setDescription(event.getEventDescription());
            }
            if (schema != null) {
                schemas.put(eventName, schema);
            }
        } else {
            if (schema.getExtensions() == null) {
                schema.setExtensions(new HashMap<>());
            }
            // propagate eventDescription into schema.description if absent
            if (event.getEventDescription() != null && (schema.getDescription() == null || schema.getDescription().isBlank())) {
                schema.setDescription(event.getEventDescription());
            }
        }
        if (event.getId() != null) {
            schema.addExtension(EXT_X_AXENAPI_UUID, event.getId().toString());
        }
        return schema;
    }

    // todo: выяснить для чего планировалось использовать eventId

    public static ApiResponses createHttpResponses(UUID eventId, NodeDTO node) throws JsonProcessingException {
        ApiResponses responses = new ApiResponses();

        if (node.getHttpResponses() != null) {
            for (pro.axenix_innovation.axenapi.web.model.HttpResponseDTO httpResponse : node.getHttpResponses()) {
                ApiResponse apiResponse = new ApiResponse();
                apiResponse.setDescription(httpResponse.getDescription());

                if (httpResponse.getContent() != null && !httpResponse.getContent().isEmpty()) {
                    Content content = new Content();
                    for (pro.axenix_innovation.axenapi.web.model.HttpContentDTO contentDto : httpResponse.getContent()) {
                        prepareMediaType(contentDto, content);
                    }
                    if (!content.isEmpty()) {
                        apiResponse.setContent(content);
                    }
                }

                responses.addApiResponse(httpResponse.getStatusCode().getValue(), apiResponse);
            }
        }

        return responses;
    }

    public static RequestBody createHttpRequestBody(String fallbackRefName, NodeDTO node) throws JsonProcessingException {
        RequestBody rb = new RequestBody();

        if (node.getHttpRequestBody() != null && node.getHttpRequestBody().getContent() != null) {
            rb.setDescription(node.getHttpRequestBody().getDescription());
            rb.setRequired(Boolean.TRUE.equals(node.getHttpRequestBody().getRequired()));

            Content content = new Content();
            for (pro.axenix_innovation.axenapi.web.model.HttpContentDTO contentDto : node.getHttpRequestBody().getContent()) {
                if (contentDto.getMediaType() == null) continue;

                prepareMediaType(contentDto, content);
            }

            if (!content.isEmpty()) {
                rb.setContent(content);
                return rb;
            }
            return null;
        }

        // todo: выяснить в чем задача данного блока кода
        // возможность восстановления requestBody на основе события,
        // если httpRequestBody не заполнен.
        if (fallbackRefName != null) {
            Schema<?> schema = new Schema<>().$ref("#/components/schemas/" + fallbackRefName);
            MediaType mt = new MediaType().schema(schema);
            Content content = new Content();
            content.addMediaType("application/json", mt);
            rb.setContent(content);
            rb.setDescription("Event: " + fallbackRefName);
            rb.setRequired(true);
            return rb;
        }

        return null;
    }
    
    public static final String EVENT_FIELD_NAME = "event";
    private static final String STRING_TYPE = "string";
    private static final String OBJECT_TYPE = "object";
    private static final String ARRAY_TYPE = "array";
    private static final String BINARY_FORMAT = "binary";

    private static void addMediaType(HttpContentBodyEventReference eventRef, Content content) {
        MediaType mt = new MediaType();

        if (eventRef.getEventId() != null) {
            String name = EVENT_ID_TO_NAME.get(eventRef.getEventId());

            if (name != null && !name.isBlank()) {
                mt.setSchema(new Schema<>().$ref("#/components/schemas/" + name));
            }
        }

        content.addMediaType(eventRef.getType(), mt);
    }

    private static void addMediaType(HttpContentBodyMultipart multipart, Content content) {
        MediaType mt = new MediaType();
        
        var parentSchema = new Schema<>();
        parentSchema.setType(OBJECT_TYPE);
        parentSchema.setProperties(new HashMap<>());

        // data filling
        if (multipart.getEventId() != null) {
            String name = EVENT_ID_TO_NAME.get(multipart.getEventId());

            if (name != null && !name.isBlank()) {
                parentSchema.getProperties()
                    .put(EVENT_FIELD_NAME, new Schema<>().$ref("#/components/schemas/" + name));
            }
        }

        // files filling
        if (multipart.getFiles() != null) {
            var mapSchema = multipart.getFiles()
                .entrySet()
                .stream()
                .filter(e -> e.getKey() != null)
                .filter(e -> e.getValue() != null)
                // должно быть проигнорировано, так как event зарезервированное имя для ссылки на объект
                .map(e -> {
                    if (e.getKey().equals(EVENT_FIELD_NAME)) {
                        throw new IllegalArgumentException("Ключ event нельзя использовать для имени части с файлом");
                    }

                    var typeSchema = new Schema<>();

                    if (HttpContentBodyMultipart.InnerEnum.LIST.equals(e.getValue())) {
                        var itemsSch = new Schema<>();
                        itemsSch.setType(STRING_TYPE);
                        itemsSch.setFormat(BINARY_FORMAT);

                        typeSchema.setType(ARRAY_TYPE);
                        typeSchema.setItems(itemsSch);
                    } else {
                        typeSchema.setType(STRING_TYPE);
                        typeSchema.setFormat(BINARY_FORMAT);
                    }

                    return Map.entry(e.getKey(), typeSchema);
                })
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

            parentSchema.getProperties()
                .putAll(mapSchema);
        }

        parentSchema.setRequired(List.copyOf(parentSchema.getProperties().keySet()));
        mt.setSchema(parentSchema);

        content.addMediaType(multipart.getType(), mt);
    }

    private static void addMediaType(HttpContentBodyDefault defBody, Content content) throws JsonProcessingException {
        try {
            var jsonNode = objectMapper.readTree(defBody.getDescription()).get("content");
            Map<String, MediaType> map = objectMapper.readerFor(new TypeReference<Map<String, MediaType>>() {}).readValue(jsonNode);

            map.forEach(content::addMediaType);
        } catch (JsonProcessingException e) {
            throw e;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
    
    private static void prepareMediaType(HttpContentDTO contentDto, Content content) throws JsonProcessingException {
        if (contentDto.getBody() == null) {
            MediaType mt = new MediaType();

            if (contentDto.getEventId() != null) {
                log.warn("Используется устаревший способ установки идентификатора события, для http контента.");
                
                String name = EVENT_ID_TO_NAME.get(contentDto.getEventId());

                if (name != null && !name.isBlank()) {
                    mt.setSchema(new Schema<>().$ref("#/components/schemas/" + name));
                }
            }

            content.addMediaType(contentDto.getMediaType().getValue(), mt);
        } else if (contentDto.getBody() instanceof HttpContentBodyEventReference eventRef) {
            addMediaType(eventRef, content);
        } else if (contentDto.getBody() instanceof HttpContentBodyMultipart multipart) {
            addMediaType(multipart, content);
        } else if (contentDto.getBody() instanceof HttpContentBodyDefault defBody) {
            addMediaType(defBody, content);
        } else {
            throw new IllegalArgumentException("Не поддерживаемый тип контента. Необходимо использовать HttpContentBodyEventReference или HttpContentBodyDefault");
        }
    }

}
