package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.LinkDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.*;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_NO_OPEN_API_SPEC_FOUND_SKIP_INC;

@Slf4j
@Component
public class TopicToServiceLinkProcessor {

    @SuppressWarnings("unchecked")
    public void process(Map<String, OpenAPI> openApiMap, LinkDTO link, NodeDTO toNode, NodeDTO fromNode, EventDTO event, MessageHelper messageHelper)
            throws JsonProcessingException {

        OpenAPI openAPI = openApiMap.get(toNode.getName());
        if (openAPI == null) {
            log.warn(messageHelper.getMessage(WARN_NO_OPEN_API_SPEC_FOUND_SKIP_INC, toNode.getName()));
            return;
        }
        OpenApiHelper.ensureComponents(openAPI);

        if (openAPI.getPaths() != null) {
            String topicPart = "/" + fromNode.getName() + "/";
            openAPI.getPaths().keySet().removeIf(pathKey -> pathKey.contains(topicPart));
        }

        String broker = Optional.ofNullable(fromNode.getBrokerType())
                .map(bt -> bt.toString().toLowerCase())
                .orElse("undefined");

        String path = generatePath(broker, fromNode, event, link);
        log.info(messageHelper.getMessage("axenapi.info.add.post.path.service", path, toNode.getName()));

        Set<String> tags = new LinkedHashSet<>();
        if (!link.getTags().isEmpty()) tags.addAll(link.getTags());
        if (event != null && !event.getTags().isEmpty()) tags.addAll(event.getTags());

        Operation postOp = new Operation().responses(OpenApiHelper.createSimpleResponses());
        if (!tags.isEmpty()) postOp.tags(new ArrayList<>(tags));

        PathItem pathItem = new PathItem().post(postOp);
        if (fromNode.getId() != null) {
            pathItem.addExtension(OpenApiHelper.EXT_X_AXENAPI_UUID, fromNode.getId().toString());
        }
        if (fromNode.getDocumentationFileLinks() != null && !fromNode.getDocumentationFileLinks().isEmpty()) {
            pathItem.addExtension("x-documentation-file-links", new ArrayList<>(fromNode.getDocumentationFileLinks()));
        }
        openAPI.getPaths().addPathItem(path, pathItem);

        if (event != null) {
            Schema<?> schema = OpenApiHelper.getOrCreateSchema(openAPI, event);

            if (schema.getExtensions() != null) {
                schema.getExtensions().remove("x-outgoing");
            }

            Map<String, Object> xIncoming = new LinkedHashMap<>();
            List<String> incomingTopics = new ArrayList<>();
            incomingTopics.add(fromNode.getName());
            xIncoming.put("topics", incomingTopics);

            Set<String> allTags = new LinkedHashSet<>();
            if (event.getTags() != null) allTags.addAll(event.getTags());
            if (link.getTags() != null) allTags.addAll(link.getTags());
            if (!allTags.isEmpty()) xIncoming.put("tags", new ArrayList<>(allTags));

            schema.addExtension("x-incoming", xIncoming);

            if (fromNode.getDocumentationFileLinks() != null && !fromNode.getDocumentationFileLinks().isEmpty()) {
                schema.addExtension("x-documentation-file-links", new ArrayList<>(fromNode.getDocumentationFileLinks()));
            }

            openAPI.getComponents().addSchemas(event.getName(), schema);
        }
    }

    private String generatePath(String broker, NodeDTO fromNode, EventDTO event, LinkDTO link) {
        String eventName = event == null ? "undefined_event" : event.getName();
        return switch (broker) {
            case "kafka" -> {
                String group = (link != null && link.getGroup() != null && !link.getGroup().trim().isEmpty())
                        ? link.getGroup().trim() : "default";
                yield "/kafka/" + group + "/" + fromNode.getName() + "/" + eventName;
            }
            case "jms" -> "/jms/" + fromNode.getName() + "/" + eventName;
            case "rabbitmq" -> "/rabbitmq/" + fromNode.getName() + "/" + eventName;
            case "undefined" -> "/undefined_broker/" + fromNode.getName() + "/" + eventName;
            default -> "/" + broker + "/" + fromNode.getName() + "/" + eventName;
        };
    }
}
