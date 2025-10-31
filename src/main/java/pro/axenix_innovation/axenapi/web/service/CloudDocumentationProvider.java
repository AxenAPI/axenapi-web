package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.client.AdminApiClient;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.SearchResultWithTotal;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;

import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
@Profile("cloud")
public class CloudDocumentationProvider implements DocumentationProvider {

    private final AdminApiClient adminClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final BranchService branchService;
    private static final Pattern MARKDOWN_HEADING_PATTERN = Pattern.compile("^#\\s+(.+)$", Pattern.MULTILINE);

    private final GitRepositoryService gitRepositoryService;

    private JsonNode cachedRootIndex = null;

    public void invalidateCache() {
        this.cachedRootIndex = null;
    }

    private JsonNode getRootIndex() {
        if (cachedRootIndex == null) {
            String ref = branchService.getCurrentBranch();

            GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
            if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
                throw new IllegalStateException("No active documentation repository configured");
            }

            String content = adminClient.getFileContentRaw(
                    repo.getUrl(),
                    repo.getToken(),
                    "_index.json",
                    ref
            );

            if (content == null) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", "_index.json"));
            }
            try {
                cachedRootIndex = objectMapper.readTree(content);
            } catch (Exception e) {
                throw new RuntimeException("Ошибка парсинга _index.json", e);
            }
        }
        return cachedRootIndex;
    }

    @Override
    public DocumentationPageInfo getPageInfoByContentPath(String relativeContentPath) {
        if (relativeContentPath == null || relativeContentPath.isBlank()) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", relativeContentPath));
        }

        String normalized = stripLeadingSlashes(relativeContentPath);
        if (normalized.contains("..")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", relativeContentPath));
        }

        String actualFilePath;

        if (normalized.endsWith(".md")) {
            actualFilePath = normalized;
        } else if (normalized.contains("/")) {
            String[] parts = normalized.split("/");
            String lastPart = parts[parts.length - 1];
            if (parts.length >= 2 && parts[parts.length - 2].equals(lastPart)) {
                actualFilePath = normalized + ".md";
            } else {
                actualFilePath = normalized + "/" + lastPart + ".md";
            }
        } else {
            actualFilePath = normalized + "/" + normalized + ".md";
        }

        String ref = branchService.getCurrentBranch();

        GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
        if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
            throw new IllegalStateException("No active documentation repository configured");
        }

        String mdContent = adminClient.getFileContentRaw(
                repo.getUrl(),
                repo.getToken(),
                actualFilePath,
                ref
        );

        if (mdContent == null) {
            String altFilePath = normalized + ".md";
            mdContent = adminClient.getFileContentRaw(
                    repo.getUrl(),
                    repo.getToken(),
                    altFilePath,
                    ref
            );

            if (mdContent == null) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", normalized));
            }
            actualFilePath = altFilePath;
        }

        JsonNode node = findNodeByAbsolutePath(actualFilePath);

        String title = extractTitleFromMarkdown(mdContent);
        String dirName = getDirNameFromPath(actualFilePath);

        DocumentationPageInfo info = new DocumentationPageInfo();
        if (node != null && node.has("id")) {
            info.setId(UUID.fromString(node.get("id").asText()));
        }
        info.setTitle(title != null ? title : dirName);
        info.setPagePath("/" + normalized);
        info.setAbsolutePath(actualFilePath);
        info.setOrder(node != null && node.has("order") ? node.get("order").asInt() : 0);
        info.setHasChildren(node != null && node.has("has_children") && node.get("has_children").asBoolean());
        info.setTags(extractTags(node));
        info.setLinkedObjects(extractLinkedObjects(node));

        return info;
    }

    private JsonNode findNodeByAbsolutePath(String absolutePath) {
        if (absolutePath == null || absolutePath.isBlank()) {
            return null;
        }

        String pathToSearch;

        if (absolutePath.endsWith(".md")) {
            String withoutExt = absolutePath.substring(0, absolutePath.length() - 3);
            String[] segments = withoutExt.split("/");

            if (segments.length == 0) {
                return null;
            }

            if (segments.length >= 2 && segments[segments.length - 1].equals(segments[segments.length - 2])) {
                pathToSearch = withoutExt;
            } else {
                if (segments.length == 1) {
                    pathToSearch = "";
                } else {
                    pathToSearch = withoutExt.substring(0, withoutExt.lastIndexOf('/'));
                }
            }
        } else {
            pathToSearch = absolutePath;
        }

        JsonNode current = getRootIndex();
        if (pathToSearch.isEmpty()) {
            return current;
        }

        String[] segments = pathToSearch.split("/");
        for (String segment : segments) {
            if (segment.isEmpty()) continue;
            current = findChildByDirNameInNode(current, segment);
            if (current == null) {
                return null;
            }
        }

        String fileName;
        if (absolutePath.endsWith(".md")) {
            String withoutExt = absolutePath.substring(0, absolutePath.length() - 3);
            String[] parts = withoutExt.split("/");
            fileName = parts[parts.length - 1];
        } else {
            fileName = absolutePath.substring(absolutePath.lastIndexOf('/') + 1);
        }

        return findChildByDirNameInNode(current, fileName);
    }

    @Override
    public DocumentationTreeResponse getTreeByPath(String pagePath) {
        if (pagePath == null || pagePath.isBlank()) {
            DocumentationTreeLevel root = buildLevelFromNode(getRootIndex(), "");
            return new DocumentationTreeResponse(List.of(root));
        }

        String normalized = stripLeadingSlashes(pagePath);
        if (normalized.contains("..") || !normalized.endsWith(".md")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Path must end with .md"));
        }

        int lastSlash = normalized.lastIndexOf('/');
        String logicalPath = (lastSlash > 0) ? normalized.substring(0, lastSlash) : "";

        List<DocumentationTreeLevel> levels = new ArrayList<>();
        JsonNode current = getRootIndex();
        levels.add(buildLevelFromNode(current, ""));

        if (!logicalPath.isEmpty()) {
            String[] segments = logicalPath.split("/");
            String currentPath = "";

            for (String segment : segments) {
                current = findChildByDirNameInNode(current, segment);
                if (current == null) {
                    throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", pagePath));
                }

                currentPath = currentPath.isEmpty() ? segment : currentPath + "/" + segment;
                levels.add(buildLevelFromNode(current, currentPath));
            }
        }

        return new DocumentationTreeResponse(levels);
    }

    @Override
    public DocumentationPageByUuidResponse getPageByUuid(UUID uuid) {
        if (uuid == null) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_BAD_REQUEST, Map.of("0", "null"));
        }

        String uuidIndexPath = "_pages_by_uuid.json";
        String ref = branchService.getCurrentBranch();

        GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
        if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
            throw new IllegalStateException("No active documentation repository configured");
        }

        String uuidIndexContent = adminClient.getFileContentRaw(
                repo.getUrl(),
                repo.getToken(),
                uuidIndexPath,
                ref
        );

        if (uuidIndexContent == null || uuidIndexContent.isBlank()) {
            log.warn("Файл {} не найден. Поиск по UUID невозможен.", uuidIndexPath);
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", uuid.toString()));
        }

        Map<String, String> uuidToPath;
        String mdPath;
        try {
            uuidToPath = objectMapper.readValue(uuidIndexContent, new TypeReference<Map<String, String>>() {});
            mdPath = uuidToPath.get(uuid.toString());
            if (mdPath == null || !mdPath.endsWith(".md")) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", uuid.toString()));
            }
        } catch (Exception e) {
            log.error("Ошибка парсинга {}: {}", uuidIndexPath, e.getMessage(), e);
            throw new RuntimeException("Неверный формат _pages_by_uuid.json");
        }

        String pageContent = adminClient.getFileContentRaw(
                repo.getUrl(),
                repo.getToken(),
                mdPath,
                ref
        );
        if (pageContent == null) {
            log.warn("Файл {} не найден в репозитории по ссылке '{}'", mdPath, ref);
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", uuid.toString()));
        }

        DocumentationPageInfo pageInfo = getPageInfoByContentPath(mdPath);

        DocumentationPageByUuidResponse response = new DocumentationPageByUuidResponse();
        response.setUuid(pageInfo.getId());
        response.setFilePath(mdPath.startsWith("/") ? mdPath.substring(1) : mdPath);
        response.setTitle(pageInfo.getTitle());
        response.setTags(pageInfo.getTags());
        response.setLinkedObjects(pageInfo.getLinkedObjects());
        response.setContent(pageContent);

        return response;
    }

    @Override
    public DocumentationTreeLevel getLevel(String levelPath) {
        JsonNode targetNode;
        String effectiveLevelPath;

        if (levelPath == null || levelPath.isBlank()) {
            targetNode = getRootIndex();
            effectiveLevelPath = ".";
        } else {
            String normalized = stripLeadingSlashes(levelPath);
            if (normalized.contains("..") || normalized.contains("//")
                    || normalized.startsWith("/") || normalized.endsWith("/")
                    || normalized.endsWith(".md")) {
                throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", levelPath));
            }
            effectiveLevelPath = normalized;
            targetNode = findNodeByPath(normalized);
            if (targetNode == null) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", levelPath));
            }
        }

        DocumentationTreeLevel level = buildLevelFromNode(targetNode, effectiveLevelPath);

        if (!".".equals(effectiveLevelPath) && targetNode.has("id")) {
            try {
                level.setParentPageUUID(UUID.fromString(targetNode.get("id").asText()));
            } catch (Exception e) {
                log.warn("Неверный UUID в узле: {}", targetNode.get("id").asText());
            }
        }

        return level;
    }

    @Override
    public SearchResultWithTotal searchPagesWithTotal(String query, int page, int size) {
        if (query == null || query.isBlank()) {
            return new SearchResultWithTotal(new ArrayList<>(), 0);
        }

        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNum = Math.max(0, page);
        String normalizedQuery = query.toLowerCase().trim();

        List<DocumentationSearchResult> allResults = new ArrayList<>();
        searchInNodeByTitle(getRootIndex(), "", normalizedQuery, allResults);

        allResults.sort((a, b) -> {
            String titleA = a.getTitle().toLowerCase();
            String titleB = b.getTitle().toLowerCase();

            boolean aExact = titleA.equals(normalizedQuery);
            boolean bExact = titleB.equals(normalizedQuery);

            if (aExact && !bExact) return -1;
            if (!aExact && bExact) return 1;

            return a.getTitle().compareTo(b.getTitle());
        });

        int startIndex = pageNum * pageSize;
        List<DocumentationSearchResult> paginatedResults = new ArrayList<>();

        if (startIndex < allResults.size()) {
            int endIndex = Math.min(startIndex + pageSize, allResults.size());
            paginatedResults = new ArrayList<>(allResults.subList(startIndex, endIndex));
        }

        return new SearchResultWithTotal(paginatedResults, allResults.size());
    }

    private void searchInNodeByTitle(JsonNode node, String currentPath, String query, List<DocumentationSearchResult> results) {
        if (node == null || !node.has("child_pages") || !node.get("child_pages").isArray()) {
            return;
        }

        for (JsonNode child : node.get("child_pages")) {
            if (!child.isObject()) continue;

            String title = child.has("title") && child.get("title").isTextual()
                    ? child.get("title").asText().trim()
                    : (child.has("dir_name") ? child.get("dir_name").asText().trim() : "Untitled");

            String dirName = null;
            if (child.has("dir_name") && child.get("dir_name").isTextual()) {
                dirName = child.get("dir_name").asText().trim();
            } else if (child.has("slug") && child.get("slug").isTextual()) {
                dirName = child.get("slug").asText().trim();
            }

            if (dirName == null || dirName.isEmpty()) continue;

            if (title.toLowerCase().contains(query.toLowerCase())) {
                String fullPath = currentPath.isEmpty()
                        ? "/" + dirName
                        : currentPath + "/" + dirName;
                
                // Добавление расширения .md к пути для файлов, если оно отсутствует
                String pathWithExtension = fullPath;
                if (!fullPath.toLowerCase().endsWith(".md")) {
                    pathWithExtension = fullPath + ".md";
                }

                DocumentationSearchResult result = new DocumentationSearchResult();
                result.setId(child.has("id") ? UUID.fromString(child.get("id").asText()) : UUID.randomUUID());
                result.setTitle(title);
                result.setPagePath(pathWithExtension);
                boolean isDirectory = child.has("has_children") && child.get("has_children").asBoolean();
                result.setIsDirectory(isDirectory);
                result.setParentPath(currentPath.isEmpty() ? "/" : currentPath);

                if (!isDirectory) {
                    results.add(result);
                }
            }

            if (child.has("child_pages") && child.get("child_pages").isArray()) {
                String nextPath = currentPath.isEmpty() ? "/" + dirName : currentPath + "/" + dirName;
                searchInNodeByTitle(child, nextPath, query, results);
            }
        }
    }
    // --- Вспомогательные методы ---


    private DocumentationTreeLevel buildLevelFromNode(JsonNode node, String levelPath) {
        DocumentationTreeLevel level = new DocumentationTreeLevel();

        if (".".equals(levelPath)) {
            level.setLevelPath(".");
        } else {
            level.setLevelPath(levelPath);
        }

        List<DocumentationPageInfo> pages = new ArrayList<>();

        if (node.has("child_pages") && node.get("child_pages").isArray()) {
            for (JsonNode child : node.get("child_pages")) {
                if (!child.isObject()) continue;

                String dirName = null;
                if (child.has("dir_name") && child.get("dir_name").isTextual()) {
                    dirName = child.get("dir_name").asText().trim();
                } else if (child.has("slug") && child.get("slug").isTextual()) {
                    dirName = child.get("slug").asText().trim();
                }
                if (dirName == null || dirName.isEmpty()) continue;

                String title = child.has("title") && child.get("title").isTextual()
                        ? child.get("title").asText().trim()
                        : dirName;

                boolean hasChildren = false;
                if (child.has("has_children")) {
                    hasChildren = child.get("has_children").asBoolean();
                } else if (child.has("child_pages") && child.get("child_pages").isArray()) {
                    hasChildren = child.get("child_pages").size() > 0;
                }

                String pagePath;
                String absolutePath;

                if (".".equals(levelPath)) {
                    pagePath = "/" + dirName + "/" + dirName + ".md";
                    absolutePath = dirName + "/" + dirName + ".md";
                } else {
                    pagePath = "/" + levelPath + "/" + dirName + "/" + dirName + ".md";
                    absolutePath = levelPath + "/" + dirName + "/" + dirName + ".md";
                }

                DocumentationPageInfo info = new DocumentationPageInfo();
                info.setId(child.has("id") ? UUID.fromString(child.get("id").asText()) : UUID.randomUUID());
                info.setTitle(title);
                info.setOrder(child.has("order") ? child.get("order").asInt() : 0);
                info.setHasChildren(hasChildren);
                info.setPagePath(pagePath);
                info.setAbsolutePath(absolutePath);
                info.setTags(extractTags(child));
                info.setLinkedObjects(extractLinkedObjects(child));

                pages.add(info);
            }
        }

        pages.sort((a, b) -> {
            int c = Integer.compare(a.getOrder(), b.getOrder());
            if (c != 0) return c;
            return a.getTitle().compareTo(b.getTitle());
        });

        level.setPages(pages);
        return level;
    }

    private String stripLeadingSlashes(String s) {
        if (s == null) return "";
        return s.replaceAll("^/+", "");
    }

    private String getParentPath(String filePath) {
        int lastSlash = filePath.lastIndexOf('/');
        if (lastSlash <= 0) {
            return "";
        }
        return filePath.substring(0, lastSlash);
    }

    private String getDirNameFromPath(String filePath) {
        int lastSlash = filePath.lastIndexOf('/');
        String baseName = lastSlash >= 0 ? filePath.substring(lastSlash + 1) : filePath;
        return baseName.endsWith(".md") ? baseName.substring(0, baseName.length() - 3) : baseName;
    }

    private String extractTitleFromMarkdown(String content) {
        var matcher = MARKDOWN_HEADING_PATTERN.matcher(content);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return null;
    }

    private JsonNode findChildByDirName(ArrayNode children, String dirName) {
        for (JsonNode child : children) {
            if (child.isObject()) {
                JsonNode dirNameNode = child.get("dir_name");
                if (dirNameNode != null && dirName.equals(dirNameNode.asText())) {
                    return child;
                }
            }
        }
        return null;
    }

    @Override
    public boolean hasChildren(String relativeDirPath) {
        String normalized = stripLeadingSlashes(relativeDirPath);
        if (normalized.isEmpty()) {
            normalized = ".";
        }

        String indexPath = normalized.equals(".") ? "_index.json" : normalized + "/_index.json";
        String ref = branchService.getCurrentBranch();

        GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
        if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
            return false;
        }

        String indexContent = adminClient.getFileContentRaw(
                repo.getUrl(),
                repo.getToken(),
                indexPath,
                ref
        );

        if (indexContent == null) {
            return false;
        }

        try {
            ObjectNode node = (ObjectNode) objectMapper.readTree(indexContent);
            JsonNode childPages = node.get("child_pages");
            return childPages != null && childPages.isArray() && childPages.size() > 0;
        } catch (Exception e) {
            log.warn("Ошибка при проверке hasChildren для {}: {}", relativeDirPath, e.getMessage());
            return false;
        }
    }


    private List<String> extractTags(JsonNode childNode) {
        if (childNode != null && childNode.has("tags") && childNode.get("tags").isArray()) {
            List<String> tags = new ArrayList<>();
            ArrayNode tagsArray = (ArrayNode) childNode.get("tags");
            for (JsonNode tag : tagsArray) {
                if (tag.isTextual()) {
                    tags.add(tag.asText());
                }
            }
            return tags;
        }
        return new ArrayList<>();
    }

    private List<LinkedObject> extractLinkedObjects(JsonNode node) {
        if (node != null && node.has("linked_objects") && node.get("linked_objects").isArray()) {
            List<LinkedObject> linked = new ArrayList<>();
            node.get("linked_objects").forEach(n -> {
                if (n.has("type") && n.has("id")) {
                    try {
                        String typeStr = n.get("type").asText();
                        String idStr = n.get("id").asText();
                        LinkedObject.TypeEnum typeEnum = LinkedObject.TypeEnum.fromValue(typeStr.toUpperCase(Locale.ROOT));
                        UUID uuid = UUID.fromString(idStr);
                        linked.add(new LinkedObject(typeEnum, uuid));
                    } catch (Exception e) {
                        log.warn("Неверная ссылка в linked_objects: {}", n, e);
                    }
                }
            });
            return linked;
        }
        return Collections.emptyList();
    }

    private JsonNode findNodeByPath(String logicalPath) {
        if (logicalPath == null || logicalPath.isEmpty()) {
            return getRootIndex();
        }

        String[] segments = logicalPath.split("/");
        JsonNode current = getRootIndex();

        for (String segment : segments) {
            if (segment.isEmpty()) continue;
            current = findChildByDirNameInNode(current, segment);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    private JsonNode findChildByDirNameInNode(JsonNode parent, String dirName) {
        if (parent == null || !parent.has("child_pages") || !parent.get("child_pages").isArray()) {
            return null;
        }

        for (JsonNode child : parent.get("child_pages")) {
            if (!child.isObject()) continue;

            String candidateDirName = null;
            if (child.has("dir_name") && child.get("dir_name").isTextual()) {
                candidateDirName = child.get("dir_name").asText();
            } else if (child.has("slug") && child.get("slug").isTextual()) {
                candidateDirName = child.get("slug").asText();
            }

            if (dirName.equals(candidateDirName)) {
                if (child.has("child_pages") && child.get("child_pages").isArray() && child.get("child_pages").size() > 0) {
                    return child;
                }
            }
        }

        for (JsonNode child : parent.get("child_pages")) {
            if (!child.isObject()) continue;

            String candidateDirName = null;
            if (child.has("dir_name") && child.get("dir_name").isTextual()) {
                candidateDirName = child.get("dir_name").asText();
            } else if (child.has("slug") && child.get("slug").isTextual()) {
                candidateDirName = child.get("slug").asText();
            }

            if (dirName.equals(candidateDirName)) {
                return child;
            }
        }

        return null;
    }

    @Override
    public byte[] getFileContent(String filePath) {
        if (filePath == null || filePath.trim().isEmpty()) {
            throw new IllegalArgumentException("File path cannot be null or empty");
        }

        // Убираем начальный слэш, если он есть
        String normalizedFilePath = filePath.startsWith("/") ? filePath.substring(1) : filePath;

        String ref = branchService.getCurrentBranch();

        GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
        if (repo == null || !Boolean.TRUE.equals(repo.getEnabled())) {
            throw new IllegalStateException("No active documentation repository configured");
        }

        // Получаем содержимое файла через AdminApiClient
        String fileContent = adminClient.getFileContentRaw(
                repo.getUrl(),
                repo.getToken(),
                normalizedFilePath,
                ref  // используем текущую ветку
        );

        if (fileContent == null) {
            throw new IllegalArgumentException("File does not exist: " + normalizedFilePath);
        }

        // Возвращаем содержимое файла в виде байтов
        return fileContent.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Override
    public String getContentType(String fileName) {
        if (fileName == null) {
            return "application/octet-stream";
        }

        String lowerFileName = fileName.toLowerCase();
        if (lowerFileName.endsWith(".png")) {
            return "image/png";
        } else if (lowerFileName.endsWith(".jpg") || lowerFileName.endsWith(".jpeg")) {
            return "image/jpeg";
        } else if (lowerFileName.endsWith(".gif")) {
            return "image/gif";
        } else if (lowerFileName.endsWith(".svg")) {
            return "image/svg+xml";
        } else if (lowerFileName.endsWith(".pdf")) {
            return "application/pdf";
        } else if (lowerFileName.endsWith(".txt")) {
            return "text/plain";
        } else if (lowerFileName.endsWith(".json")) {
            return "application/json";
        } else if (lowerFileName.endsWith(".xml")) {
            return "application/xml";
        } else if (lowerFileName.endsWith(".html") || lowerFileName.endsWith(".htm")) {
            return "text/html";
        } else if (lowerFileName.endsWith(".css")) {
            return "text/css";
        } else if (lowerFileName.endsWith(".js")) {
            return "application/javascript";
        } else {
            return "application/octet-stream"; // fallback для облачного режима
        }
    }

    @Override
    public Path getBaseDir() {
        throw new UnsupportedOperationException();
    }
}