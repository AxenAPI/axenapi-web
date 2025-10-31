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
import java.util.Arrays;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

@Service
@RequiredArgsConstructor
public class IndexJsonService {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private volatile Path baseDir;
    private final ReadWriteLock baseDirLock = new ReentrantReadWriteLock();

    public void setBaseDir(Path baseDir) {
        if (baseDir == null) {
            throw new IllegalArgumentException("baseDir cannot be null");
        }
        this.baseDir = baseDir.toAbsolutePath().normalize();
    }

    public Path getBaseDir() {
        return baseDir;
    }


    public ObjectNode newIndex(String id, String title) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("id", id);
        node.put("title", title);
        node.set("tags", objectMapper.createArrayNode());
        node.set("child_pages", objectMapper.createArrayNode());
        return node;
    }

    public boolean exists(Path dir) {
        baseDirLock.readLock().lock();
        try {
            ensureBaseDirSet();
            String rel = getRelativePath(baseDir, dir);
            ObjectNode root = readRootIndex(baseDir);
            return findNodeByPath(root, rel) != null;
        } catch (IOException e) {
            return false;
        } finally {
            baseDirLock.readLock().unlock();
        }
    }

    public ObjectNode read(Path dir) throws IOException {
        baseDirLock.readLock().lock();
        try {
            ensureBaseDirSet();
            String rel = getRelativePath(baseDir, dir);
            ObjectNode root = readRootIndex(baseDir);
            ObjectNode node = findNodeByPath(root, rel);
            if (node == null) {
                throw new IOException("Node not found for path: " + rel);
            }
            return node;
        } finally {
            baseDirLock.readLock().unlock();
        }
    }

    public void write(Path dir, ObjectNode index) throws IOException {
        baseDirLock.writeLock().lock();
        try {
            ensureBaseDirSet();
            String rel = getRelativePath(baseDir, dir);
            ObjectNode root = readRootIndex(baseDir);

            if (".".equals(rel)) {
                root.setAll(index);
            } else {
                removeNodeByPath(root, rel);

                String dirName = dir.getFileName().toString();
                ObjectNode newNode = objectMapper.createObjectNode();
                newNode.setAll(index);
                if (!newNode.has("dir_name")) {
                    newNode.put("dir_name", dirName);
                }

                String parentRel = rel.contains("/")
                        ? rel.substring(0, rel.lastIndexOf('/'))
                        : ".";
                ObjectNode parent = ".".equals(parentRel) ? root : findNodeByPath(root, parentRel);
                if (parent == null) {
                    throw new IOException("Parent not found for: " + rel);
                }
                getOrCreateChildren(parent).add(newNode);
            }

            writeRootIndex(root);
        } finally {
            baseDirLock.writeLock().unlock();
        }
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
            int maxOrder = 0;
            for (JsonNode ch : children) {
                if (ch.has("order")) {
                    try {
                        maxOrder = Math.max(maxOrder, ch.get("order").asInt());
                    } catch (Exception ignored) {}
                }
            }
            int nextOrder = Math.max(1, maxOrder + 1);

            ObjectNode child = objectMapper.createObjectNode();
            child.put("id", id);
            child.put("title", title);
            child.put("order", nextOrder);
            child.put("dir_name", sanitizeName(title));
            child.put("has_children", hasChildren);
            child.set("tags", objectMapper.createArrayNode());
            child.set("child_pages", objectMapper.createArrayNode());
            children.add(child);
        }

        parentIndex.set("child_pages", children);
    }

    private String sanitizeName(String name) {
        String s = name.trim();
        s = s.replaceAll("[\\\\/:*?\"<>|]", "_");
        return s;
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
                }
                updated = true;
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


    private static String getRelativePath(Path baseDir, Path dir) {
        if (dir.equals(baseDir)) {
            return ".";
        }
        return baseDir.relativize(dir.toAbsolutePath().normalize()).toString().replace("\\", "/");
    }

    private ObjectNode readRootIndex(Path baseDir) throws IOException {
        Path rootIndex = baseDir.resolve("_index.json");
        if (!Files.exists(rootIndex)) {
            return createEmptyRootIndex();
        }
        JsonNode node = objectMapper.readTree(rootIndex.toFile());
        if (!(node instanceof ObjectNode)) {
            throw new IOException("Invalid root index format");
        }
        return (ObjectNode) node;
    }

    private void writeRootIndex(ObjectNode index) throws IOException {
        Path rootIndex = baseDir.resolve("_index.json");
        Files.createDirectories(baseDir);
        objectMapper.writeValue(rootIndex.toFile(), index);
    }

    private ObjectNode createEmptyRootIndex() {
        ObjectNode root = objectMapper.createObjectNode();
        root.set("child_pages", objectMapper.createArrayNode());
        return root;
    }

    private ObjectNode findNodeByPath(ObjectNode root, String relativePath) {
        if (relativePath == null || relativePath.isEmpty() || ".".equals(relativePath)) {
            return root;
        }
        String[] parts = relativePath.split("[\\\\/]+");
        ObjectNode current = root;
        for (String dirName : parts) {
            current = findChildByDirName(current, dirName);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    private ObjectNode findChildByDirName(ObjectNode parent, String dirName) {
        if (!parent.has("child_pages") || !parent.get("child_pages").isArray()) {
            return null;
        }
        for (JsonNode child : parent.get("child_pages")) {
            if (child instanceof ObjectNode obj
                    && child.has("dir_name")
                    && dirName.equals(child.get("dir_name").asText())) {
                return obj;
            }
        }
        return null;
    }

    private boolean removeNodeByPath(ObjectNode root, String relativePath) {
        if (".".equals(relativePath)) return false;
        String[] parts = relativePath.split("[\\\\/]+");
        String parentPath = parts.length > 1
                ? String.join("/", Arrays.copyOf(parts, parts.length - 1))
                : ".";
        String targetDirName = parts[parts.length - 1];

        ObjectNode parent = ".".equals(parentPath) ? root : findNodeByPath(root, parentPath);
        if (parent == null) return false;
        return removeChildByDirName(parent, targetDirName);
    }

    private boolean removeChildByDirName(ObjectNode parent, String dirName) {
        ArrayNode children = getOrCreateChildren(parent);
        for (int i = 0; i < children.size(); i++) {
            JsonNode child = children.get(i);
            if (child.has("dir_name") && dirName.equals(child.get("dir_name").asText())) {
                children.remove(i);
                return true;
            }
        }
        return false;
    }

    private ArrayNode getOrCreateChildren(ObjectNode node) {
        if (!node.has("child_pages") || !node.get("child_pages").isArray()) {
            ArrayNode arr = objectMapper.createArrayNode();
            node.set("child_pages", arr);
            return arr;
        }
        return (ArrayNode) node.get("child_pages");
    }

    private void ensureBaseDirSet() {
        if (this.baseDir == null) {
            throw new IllegalStateException("baseDir not set in IndexJsonService. Call setBaseDir() first.");
        }
    }
}