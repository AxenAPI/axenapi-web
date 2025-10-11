package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class IndexJsonService {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public ObjectNode newIndex(String id, String title) {
        ObjectNode index = objectMapper.createObjectNode();
        index.put("id", id);
        index.put("title", title);
        index.set("tags", objectMapper.createArrayNode());
        index.set("linked_objects", objectMapper.createArrayNode());
        index.set("child_pages", objectMapper.createArrayNode());
        return index;
    }

    public ObjectNode ensureIndex(Path dir, String defaultTitle) throws IOException {
        Path indexPath = dir.resolve("_index.json");
        if (Files.exists(indexPath)) {
            return read(dir);
        }
        Files.createDirectories(dir);
        ObjectNode created = newIndex(UUID.randomUUID().toString(), defaultTitle);
        write(dir, created);
        return created;
    }

    public ObjectNode read(Path dir) throws IOException {
        Path indexPath = dir.resolve("_index.json");
        JsonNode node = objectMapper.readTree(indexPath.toFile());
        if (!(node instanceof ObjectNode)) {
            throw new IOException("Invalid _index.json structure at: " + indexPath);
        }
        return (ObjectNode) node;
    }

    public void write(Path dir, ObjectNode index) throws IOException {
        Path indexPath = dir.resolve("_index.json");
        Files.createDirectories(dir);
        objectMapper.writeValue(indexPath.toFile(), index);
    }

    public void addOrUpdateChild(ObjectNode parentIndex, String id, String title, boolean hasChildren) {
        ArrayNode children = parentIndex.has("child_pages") && parentIndex.get("child_pages").isArray()
                ? (ArrayNode) parentIndex.get("child_pages")
                : objectMapper.createArrayNode();

        boolean exists = false;
        for (JsonNode child : children) {
            if (child.has("id") && id.equals(child.get("id").asText())) {
                if (child instanceof ObjectNode childObj) {
                    childObj.put("title", title);
                    childObj.put("has_children", hasChildren);
                }
                exists = true;
                break;
            }
        }

        if (!exists) {
            ObjectNode child = objectMapper.createObjectNode();
            child.put("id", id);
            child.put("title", title);
            child.put("has_children", hasChildren);
            children.add(child);
        }

        parentIndex.set("child_pages", children);
    }

    public boolean updateChildTitle(ObjectNode parentIndex, String id, String newTitle) {
        if (!parentIndex.has("child_pages") || !parentIndex.get("child_pages").isArray()) {
            return false;
        }
        boolean updated = false;
        for (JsonNode child : parentIndex.get("child_pages")) {
            if (child.has("id") && id.equals(child.get("id").asText())) {
                if (child instanceof ObjectNode childObj) {
                    childObj.put("title", newTitle);
                    updated = true;
                }
            }
        }
        return updated;
    }

    public void removeChild(ObjectNode parentIndex, String id) {
        if (!parentIndex.has("child_pages") || !parentIndex.get("child_pages").isArray()) {
            return;
        }

        ArrayNode children = (ArrayNode) parentIndex.get("child_pages");
        ArrayNode newChildren = objectMapper.createArrayNode();

        for (JsonNode child : children) {
            if (child.has("id") && !id.equals(child.get("id").asText())) {
                newChildren.add(child);
            }
        }

        parentIndex.set("child_pages", newChildren);
    }
}
