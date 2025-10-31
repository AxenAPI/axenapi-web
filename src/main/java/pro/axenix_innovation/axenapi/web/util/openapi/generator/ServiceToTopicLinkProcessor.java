package pro.axenix_innovation.axenapi.web.util.openapi.generator;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.LinkDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;

import java.util.*;

import static pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey.WARN_NO_OPEN_API_SPEC_FOUND_SKIP_OUT;

@Slf4j
@Component
public class ServiceToTopicLinkProcessor {

    @SuppressWarnings("unchecked")
    public void process(Map<String, OpenAPI> openApiMap, LinkDTO link, NodeDTO fromNode, NodeDTO toNode, EventDTO event, MessageHelper messageHelper)
            throws JsonProcessingException {

        OpenAPI openAPI = openApiMap.get(fromNode.getName());
        if (openAPI == null) {
            log.warn(messageHelper.getMessage(WARN_NO_OPEN_API_SPEC_FOUND_SKIP_OUT, fromNode.getName()));
            return;
        }
        OpenApiHelper.ensureComponents(openAPI);

        if (event == null) {
            log.warn("Event is null for outgoing link from service {} to topic {}, skipping schema creation",
                    fromNode.getName(), toNode.getName());
            return;
        }

        Schema<?> schema = OpenApiHelper.getOrCreateSchema(openAPI, event);

        if (schema.getExtensions() != null) {
            schema.getExtensions().remove("x-incoming");
            schema.getExtensions().remove("x-outgoing");
        }

        String topicSpec = (toNode.getBrokerType() != null ? toNode.getBrokerType().toString() : "UNDEFINED")
                + "/" + toNode.getName();

        Map<String, Object> xOutgoing = new LinkedHashMap<>();
        List<String> outgoingTopics = new ArrayList<>();
        outgoingTopics.add(topicSpec);
        xOutgoing.put("topics", outgoingTopics);

        Set<String> allTags = new LinkedHashSet<>();
        if (event.getTags() != null) allTags.addAll(event.getTags());
        if (link.getTags() != null) allTags.addAll(link.getTags());
        if (!allTags.isEmpty()) xOutgoing.put("tags", new ArrayList<>(allTags));

        schema.addExtension("x-outgoing", xOutgoing);

        if (toNode.getDocumentationFileLinks() != null && !toNode.getDocumentationFileLinks().isEmpty()) {
            schema.addExtension("x-documentation-file-links", new ArrayList<>(toNode.getDocumentationFileLinks()));
        }

        openAPI.getComponents().addSchemas(event.getName(), schema);
    }
}
