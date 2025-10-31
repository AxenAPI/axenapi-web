package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.PathParameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import io.swagger.v3.oas.models.responses.ApiResponses;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.*;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_HTTP_URL_SKIP_LINK;
import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_NO_OPEN_API_SPEC_FOUND_SKIP_HTTP;

@Slf4j
@Component
public class HttpToServiceLinkProcessor {
    public void process(Map<String, OpenAPI> openApiMap, LinkDTO link, NodeDTO toNode, NodeDTO fromNode, EventDTO event, MessageHelper messageHelper)
            throws JsonProcessingException {
        OpenAPI openAPI = openApiMap.get(toNode.getName());
        if (openAPI == null) {
            log.warn(messageHelper.getMessage(WARN_NO_OPEN_API_SPEC_FOUND_SKIP_HTTP, toNode.getName()));
            return;
        }
        OpenApiHelper.ensureComponents(openAPI);
        if (openAPI.getPaths() == null) {
            openAPI.setPaths(new Paths());
        }

        String httpPath = fromNode.getNodeUrl();
        if (httpPath == null || httpPath.isBlank()) {
            log.warn(messageHelper.getMessage(WARN_HTTP_URL_SKIP_LINK, fromNode.getName()));
            return;
        }

        log.info(messageHelper.getMessage("axenapi.info.add.get.patch.path.service", httpPath, toNode.getName()));

        // Определяем HTTP метод из узла, по умолчанию GET
        NodeDTO.MethodTypeEnum methodType = fromNode.getMethodType();
        if (methodType == null) {
            methodType = NodeDTO.MethodTypeEnum.GET;
        }

        if (event == null) {
            // Случай без события — создаем операцию и переносим параметры/ответы из HTTP-ноды
            Operation operation = new Operation();
            
            // Добавляем теги из ноды, если они есть
            if (fromNode.getTags() != null && !fromNode.getTags().isEmpty()) {
                operation.tags(new ArrayList<>(fromNode.getTags()));
            }
            operation.summary(fromNode.getNodeDescription());

            // Attach operation-level UUID
            if (fromNode.getId() != null) {
                operation.addExtension(OpenApiHelper.EXT_X_AXENAPI_UUID, fromNode.getId().toString());
            }

            // Параметры (path, query, header)
            List<Parameter> parameters = new ArrayList<>();
            HttpParametersDTO httpParameters = fromNode.getHttpParameters();
            if (httpParameters != null) {
                if (httpParameters.getPathParameters() != null) {
                    for (HttpParameterDTO paramDto : httpParameters.getPathParameters()) {
                        PathParameter p = new PathParameter();
                        p.setName(paramDto.getName());
                        p.setDescription(paramDto.getDescription());
                        p.setRequired(paramDto.getRequired());
                        if (paramDto.getType() != null) {
                            p.setSchema(new Schema().type(paramDto.getType().getValue()));
                        }
                        p.setExample(paramDto.getExample());
                        parameters.add(p);
                    }
                }
                if (httpParameters.getQueryParameters() != null) {
                    for (HttpParameterDTO paramDto : httpParameters.getQueryParameters()) {
                        QueryParameter p = new QueryParameter();
                        p.setName(paramDto.getName());
                        p.setDescription(paramDto.getDescription());
                        p.setRequired(paramDto.getRequired());
                        if (paramDto.getType() != null) {
                            p.setSchema(new Schema().type(paramDto.getType().getValue()));
                        }
                        p.setExample(paramDto.getExample());
                        parameters.add(p);
                    }
                }
                if (httpParameters.getHeaderParameters() != null) {
                    for (HttpParameterDTO paramDto : httpParameters.getHeaderParameters()) {
                        HeaderParameter p = new HeaderParameter();
                        p.setName(paramDto.getName());
                        p.setDescription(paramDto.getDescription());
                        p.setRequired(paramDto.getRequired());
                        if (paramDto.getType() != null) {
                            p.setSchema(new Schema().type(paramDto.getType().getValue()));
                        }
                        p.setExample(paramDto.getExample());
                        parameters.add(p);
                    }
                }
            }
            if (!parameters.isEmpty()) {
                operation.parameters(parameters);
            }

            // Тело запроса по eventId из httpRequestBody
            operation.setRequestBody(OpenApiHelper.createHttpRequestBody(null, fromNode));
            // Ответы по eventId из httpResponses (без fallback 200)
            ApiResponses generated = OpenApiHelper.createHttpResponses(null, fromNode);
            operation.setResponses(generated);

            // Сохраняем имя HTTP-ноды также на уровне операции, чтобы корректно восстановить при импорте
            operation.addExtension("x-http-name", fromNode.getName());

            // Создаем/находим PathItem и привязываем операцию по методу
            PathItem pathItem = openAPI.getPaths().computeIfAbsent(httpPath, k -> new PathItem());
            if (fromNode.getId() != null) {
                pathItem.addExtension(OpenApiHelper.EXT_X_AXENAPI_UUID, fromNode.getId().toString());
            }

            switch (methodType) {
                case GET:
                    operation.summary("Retrieve a specific event by ID");
                    pathItem.setGet(operation);
                    break;
                case POST:
                    operation.summary("Create a new resource");
                    pathItem.setPost(operation);
                    break;
                case PUT:
                    operation.summary("Update a resource");
                    pathItem.setPut(operation);
                    break;
                case DELETE:
                    operation.summary("Delete a resource");
                    pathItem.setDelete(operation);
                    break;
                case PATCH:
                    operation.summary("Partially update a resource");
                    pathItem.setPatch(operation);
                    break;
                case HEAD:
                    operation.summary("Get resource headers");
                    pathItem.setHead(operation);
                    break;
                case OPTIONS:
                    operation.summary("Get allowed methods for resource");
                    pathItem.setOptions(operation);
                    break;
                case TRACE:
                    operation.summary("Trace resource request");
                    pathItem.setTrace(operation);
                    break;
                default:
                    operation.summary("Retrieve a specific event by ID");
                    pathItem.setGet(operation);
                    break;
            }
            pathItem.description(fromNode.getNodeDescription());
            if (fromNode.getDocumentationFileLinks() != null && !fromNode.getDocumentationFileLinks().isEmpty()) {
                pathItem.addExtension("x-documentation-file-links", new ArrayList<>(fromNode.getDocumentationFileLinks()));
            }

            openAPI.getPaths().addPathItem(httpPath, pathItem);
            return;
        }

        // Случай с событием - создаем операцию в соответствии с methodType
        Set<String> httpTags = new LinkedHashSet<>();
        httpTags.add("HTTP");
        if (link.getTags() != null) {
            httpTags.addAll(link.getTags());
        }
        if (event.getTags() != null) {
            httpTags.addAll(event.getTags());
        }

        List<String> finalTags = new ArrayList<>(httpTags);

        // Создаем операцию в соответствии с methodType
        Operation operation = new Operation();
        // Attach operation-level UUID
        if (fromNode.getId() != null) {
            operation.addExtension(OpenApiHelper.EXT_X_AXENAPI_UUID, fromNode.getId().toString());
        }

        // Сначала requestBody по eventId
        operation.setRequestBody(OpenApiHelper.createHttpRequestBody(event.getName(), fromNode));
        // Затем ответы, используя fallbackRefName для 200
        operation.setResponses(OpenApiHelper.createHttpResponses(event.getId(), fromNode));

        // Добавляем параметры из httpParameters
        List<Parameter> parameters = new ArrayList<>();
        HttpParametersDTO httpParameters = fromNode.getHttpParameters();
        if (httpParameters != null) {
            if (httpParameters.getPathParameters() != null) {
                for (HttpParameterDTO paramDto : httpParameters.getPathParameters()) {
                    PathParameter p = new PathParameter();
                    p.setName(paramDto.getName());
                    p.setDescription(paramDto.getDescription());
                    p.setRequired(paramDto.getRequired());
                    if (paramDto.getType() != null) {
                        p.setSchema(new Schema().type(paramDto.getType().getValue()));
                    }
                    p.setExample(paramDto.getExample());
                    parameters.add(p);
                }
            }
            if (httpParameters.getQueryParameters() != null) {
                for (HttpParameterDTO paramDto : httpParameters.getQueryParameters()) {
                    QueryParameter p = new QueryParameter();
                    p.setName(paramDto.getName());
                    p.setDescription(paramDto.getDescription());
                    p.setRequired(paramDto.getRequired());
                    if (paramDto.getType() != null) {
                        p.setSchema(new Schema().type(paramDto.getType().getValue()));
                    }
                    p.setExample(paramDto.getExample());
                    parameters.add(p);
                }
            }
            if (httpParameters.getHeaderParameters() != null) {
                for (HttpParameterDTO paramDto : httpParameters.getHeaderParameters()) {
                    HeaderParameter p = new HeaderParameter();
                    p.setName(paramDto.getName());
                    p.setDescription(paramDto.getDescription());
                    p.setRequired(paramDto.getRequired());
                    if (paramDto.getType() != null) {
                        p.setSchema(new Schema().type(paramDto.getType().getValue()));
                    }
                    p.setExample(paramDto.getExample());
                    parameters.add(p);
                }
            }
        }

        if (!parameters.isEmpty()) {
            operation.parameters(parameters);
        }
        if (!finalTags.isEmpty()) {
            operation.tags(finalTags);
        }
        // Сохраняем имя HTTP-ноды на уровне операции
        operation.addExtension("x-http-name", fromNode.getName());

        // Устанавливаем операцию в соответствии с HTTP методом
        PathItem pathItem = openAPI.getPaths().computeIfAbsent(httpPath, k -> new PathItem());
        if (fromNode.getId() != null) {
            pathItem.addExtension(OpenApiHelper.EXT_X_AXENAPI_UUID, fromNode.getId().toString());
        }
        openAPI.getPaths().addPathItem(httpPath, pathItem);

        //todo: понять необходимость использования констант, для заполнения operation.summary
        switch (methodType) {
            case GET:
                operation.summary("Retrieve a specific event by ID");
                pathItem.setGet(operation);
                break;
            case POST:
                operation.summary("Create a new event");
                pathItem.setPost(operation);
                break;
            case PUT:
                operation.summary("Update an event");
                pathItem.setPut(operation);
                break;
            case DELETE:
                operation.summary("Delete an event");
                pathItem.setDelete(operation);
                break;
            case PATCH:
                operation.summary("Partially update an event");
                pathItem.setPatch(operation);
                break;
            case HEAD:
                operation.summary("Get event headers");
                pathItem.setHead(operation);
                break;
            case OPTIONS:
                operation.summary("Get allowed methods for event");
                pathItem.setOptions(operation);
                break;
            case TRACE:
                operation.summary("Trace event request");
                pathItem.setTrace(operation);
                break;
            default:
                operation.summary("Retrieve a specific event by ID");
                pathItem.setGet(operation);
                break;
        }

        pathItem.description(fromNode.getNodeDescription());

        if (fromNode.getDocumentationFileLinks() != null && !fromNode.getDocumentationFileLinks().isEmpty()) {
            pathItem.addExtension("x-documentation-file-links", new ArrayList<>(fromNode.getDocumentationFileLinks()));
        }

        Schema<?> schema = OpenApiHelper.getOrCreateSchema(openAPI, event);

        Map<String, Object> xIncoming = new LinkedHashMap<>();
        xIncoming.put("topics", List.of(fromNode.getName()));
        if (!httpTags.isEmpty()) {
            xIncoming.put("tags", new ArrayList<>(httpTags));
        }
        schema.addExtension("x-incoming", xIncoming);

        if (fromNode.getDocumentationFileLinks() != null && !fromNode.getDocumentationFileLinks().isEmpty()) {
            schema.addExtension("x-documentation-file-links", new ArrayList<>(fromNode.getDocumentationFileLinks()));
        }

        openAPI.getComponents().addSchemas(event.getName(), schema);
    }
}
