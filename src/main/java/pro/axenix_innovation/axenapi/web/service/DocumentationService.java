package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageConflictException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentationService {

    private Path baseDir;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LocalGitRepositoryService localGitRepositoryService;
    private final GitRepositoryService gitRepositoryService;
    private final IndexJsonService indexJsonService;

    @PostConstruct
    public void init() {
        this.baseDir = Paths.get(LocalGitRepositoryService.DOC_REPOSITORY_PATH)
                .toAbsolutePath()
                .normalize();
    }

    public RenameDocumentPageResponse renamePage(RenameDocumentPageRequest request) {
        try {
            ensureRepositoryReady();

            String relativePath = request.getPage().getRelativePath();
            String newName = request.getNewName();
            String pageId = request.getPage().getId().toString();

            validatePath(relativePath);
            validateName(newName);

            Path sourceDir = baseDir.resolve(relativePath).normalize();
            if (!sourceDir.startsWith(baseDir) || !Files.isDirectory(sourceDir)) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", relativePath)
                );
            }

            Path indexPath = sourceDir.resolve("_index.json");
            if (!Files.exists(indexPath)) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", relativePath)
                );
            }

            JsonNode jsonNode = objectMapper.readTree(indexPath.toFile());
            if (!jsonNode.has("id")) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", relativePath)
                );
            }

            String storedId = jsonNode.get("id").asText();
            if (!storedId.equals(pageId)) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", relativePath)
                );
            }

            Path parentDir = sourceDir.getParent();
            if (parentDir == null) {
                throw new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", relativePath)
                );
            }

            String oldName = sourceDir.getFileName().toString();
            Path targetDir = parentDir.resolve(newName).normalize();

            if (!targetDir.startsWith(baseDir)) {
                throw new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", targetDir.toString())
                );
            }
            if (Files.exists(targetDir)) {
                throw new PageConflictException(
                        AppCodeMessageKey.RESP_PAGE_CONFLICT,
                        Map.of("0", newName)
                );
            }

            ObjectNode pageIndex = indexJsonService.read(sourceDir);
            String oldTitle = pageIndex.has("title") ? pageIndex.get("title").asText() : oldName;
            pageIndex.put("title", newName);
            indexJsonService.write(sourceDir, pageIndex);

            Files.move(sourceDir, targetDir);

            Path mdOldByTitle = targetDir.resolve(oldTitle + ".md");
            Path mdOldByDir = targetDir.resolve(oldName + ".md");
            Path mdNewFile = targetDir.resolve(newName + ".md");
            Path mdToRename = null;
            if (Files.exists(mdOldByTitle)) {
                mdToRename = mdOldByTitle;
            } else if (Files.exists(mdOldByDir)) {
                mdToRename = mdOldByDir;
            } else {
                try (var stream = Files.list(targetDir)) {
                    var mdFiles = stream
                            .filter(Files::isRegularFile)
                            .filter(p -> {
                                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                                return n.endsWith(".md") && !n.equals("readme.md");
                            })
                            .toList();
                    if (mdFiles.size() == 1) {
                        mdToRename = mdFiles.get(0);
                    }
                }
            }
            if (mdToRename != null && !mdToRename.equals(mdNewFile)) {
                Files.move(mdToRename, mdNewFile);
            }

            updateParentChildTitle(parentDir, pageId, newName);

            String newRelativePath = baseDir.relativize(targetDir).toString().replace("\\", "/");
            RenameDocumentPageResponse response = new RenameDocumentPageResponse();
            response.setRelativePath(newRelativePath);
            return response;

        } catch (IOException e) {
            throw new RuntimeException("Ошибка при работе с файловой системой", e);
        }
    }


    public DeleteDocumentPageResponse deletePage(DeleteDocumentPageRequest request) {
        try {
            ensureRepositoryReady();

            String relativePath = request.getRelativePath();
            validatePath(relativePath);

            Path pageDir = baseDir.resolve(relativePath).normalize();
            if (!pageDir.startsWith(baseDir) || !Files.isDirectory(pageDir)) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", relativePath)
                );
            }

            String pageId = extractPageId(pageDir);
            Path parentDir = pageDir.getParent();

            String pageName = pageDir.getFileName().toString();
            Path mdFile = parentDir.resolve(pageName + ".md");
            if (Files.exists(mdFile)) {
                Files.delete(mdFile);
            }

            deleteRecursively(pageDir);

            if (parentDir != null) {
                try {
                    ObjectNode parentIndex = indexJsonService.read(parentDir);
                    indexJsonService.removeChild(parentIndex, pageId);
                    indexJsonService.write(parentDir, parentIndex);
                } catch (IOException e) {
                    log.warn("Не удалось обновить родительский _index.json при удалении", e);
                }
            }

            boolean parentHasChildren = parentDir != null && hasChildren(parentDir);
            DeleteDocumentPageResponse response = new DeleteDocumentPageResponse();
            response.setParentHasChildren(parentHasChildren);
            return response;

        } catch (IOException e) {
            throw new RuntimeException("Ошибка при удалении страницы", e);
        }
    }

    public CreateDocumentPageResponse createPage(CreateDocumentPageRequest request) {
        try {
            // Check repository connectivity, activation and cloning state
            GitRepo documentationRepo = gitRepositoryService.getDocumentationGitRepository();
            if (documentationRepo == null) {
                throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
            }
            if (documentationRepo.getEnabled() == null || !documentationRepo.getEnabled()) {
                throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_ENABLED);
            }
            if (!localGitRepositoryService.isRepositoryExists() || !Files.isDirectory(baseDir)) {
                throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
            }

            String targetDirectory = request.getTargetDirectory();
            String pageTitle = request.getPageName();
            DocumentPageKind kind = request.getKind();
            if (kind == null) {
                kind = DocumentPageKind.MARKDOWN;
            }

            validatePath(targetDirectory);
            validateName(pageTitle);

            String dirName = sanitizeName(pageTitle);

            Path parentDir = baseDir.resolve(targetDirectory).normalize();
            if (!parentDir.startsWith(baseDir)) {
                throw new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", targetDirectory.toString())
                );
            }
            ensureParentDirectoryExists(parentDir);

            Path pageDir = parentDir.resolve(dirName).normalize();
            if (!pageDir.startsWith(baseDir)) {
                throw new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", targetDirectory + "/" + dirName)
                );
            }
            if (Files.exists(pageDir)) {
                throw new PageConflictException(AppCodeMessageKey.RESP_PAGE_CONFLICT, Map.of("0", dirName));
            }
            Files.createDirectories(pageDir);

            String ext = getFileExtension(kind);
            Path pageFile = pageDir.resolve(dirName + "." + ext);

            UUID pageId = UUID.randomUUID();

            // Prepare in-memory _index.json objects
            ObjectNode pageIndex = indexJsonService.newIndex(pageId.toString(), pageTitle);
            ObjectNode parentIndex = getOrCreateIndex(parentDir);
            indexJsonService.addOrUpdateChild(parentIndex, pageId.toString(), pageTitle, false);

            // create content file
            String header = "# " + pageTitle + System.lineSeparator() + System.lineSeparator();
            Files.writeString(pageFile, header, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

            // Persist index files once
            indexJsonService.write(pageDir, pageIndex);
            indexJsonService.write(parentDir, parentIndex);

            CreateDocumentPageResponse response = new CreateDocumentPageResponse();
            String newRelativePath = baseDir.relativize(pageFile).toString().replace("\\", "/");
            response.setRelativePath(newRelativePath);
            return response;

        } catch (IOException e) {
            throw new RuntimeException("Ошибка при создании страницы документации", e);
        }
    }

    /**
     * Build DocumentationPageInfo by content file relative path (e.g., dir/page.md)
     */
    public DocumentationPageInfo getPageInfoByContentPath(String relativeContentPath) {
        ensureRepositoryReady();
        if (relativeContentPath == null || relativeContentPath.isBlank() || !relativeContentPath.endsWith(".md")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", relativeContentPath));
        }
        String normalized = relativeContentPath.replace("\\", "/");
        if (normalized.contains("..") || normalized.startsWith("/")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", relativeContentPath));
        }
        Path content = baseDir.resolve(normalized).normalize();
        if (!content.startsWith(baseDir) || !Files.isRegularFile(content)) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", normalized));
        }
        Path pageDir = content.getParent();
        try {
            ObjectNode childIndex = indexJsonService.read(pageDir);
            String title = childIndex.has("title") ? childIndex.get("title").asText() : pageDir.getFileName().toString();
            String pagePath = resolveContentPath(pageDir, title);

            DocumentationPageInfo info = new DocumentationPageInfo();
            if (childIndex.has("id")) {
                info.setId(UUID.fromString(childIndex.get("id").asText()));
            }
            info.setTitle(title);

            // tags
            if (childIndex.has("tags") && childIndex.get("tags").isArray()) {
                List<String> tags = new ArrayList<>();
                childIndex.get("tags").forEach(n -> tags.add(n.asText()));
                info.setTags(tags);
            } else {
                info.setTags(new ArrayList<>());
            }

            // linked_objects
            if (childIndex.has("linked_objects") && childIndex.get("linked_objects").isArray()) {
                List<LinkedObject> linked = new ArrayList<>();
                childIndex.get("linked_objects").forEach(n -> {
                    try {
                        if (n.has("type") && n.has("id")) {
                            String typeStr = n.get("type").asText();
                            String idStr = n.get("id").asText();
                            LinkedObject.TypeEnum typeEnum = LinkedObject.TypeEnum.fromValue(typeStr.toUpperCase(Locale.ROOT));
                            UUID uuid = UUID.fromString(idStr);
                            LinkedObject lo = new LinkedObject(typeEnum, uuid);
                            linked.add(lo);
                        }
                    } catch (IllegalArgumentException e) {
                        log.warn("Invalid linked_object: {}", n, e);
                    }
                });
                info.setLinkedObjects(linked);
            } else {
                info.setLinkedObjects(new ArrayList<>());
            }

            // has_children
            boolean hasChildren = childIndex.has("child_pages") && childIndex.get("child_pages").isArray() && childIndex.get("child_pages").size() > 0;
            info.setHasChildren(hasChildren);

            // order from parent index
            int order = 0;
            Path parentDir = pageDir.getParent();
            if (parentDir != null) {
                try {
                    ObjectNode parentIndex = indexJsonService.read(parentDir);
                    if (parentIndex.has("child_pages") && parentIndex.get("child_pages").isArray() && childIndex.has("id")) {
                        String id = childIndex.get("id").asText();
                        for (JsonNode childRef : parentIndex.get("child_pages")) {
                            if (childRef.has("id") && id.equals(childRef.get("id").asText())) {
                                order = childRef.has("order") ? childRef.get("order").asInt() : 0;
                                break;
                            }
                        }
                    }
                } catch (IOException ex) {
                    log.debug("Cannot read parent index for order at {}: {}", parentDir, ex.getMessage());
                }
            }
            info.setOrder(order);

            info.setPagePath(pagePath);
            Path absoluteContentPath = baseDir.resolve(pagePath).normalize();
            info.setAbsolutePath(absoluteContentPath.toString());

            return info;
        } catch (IOException e) {
            throw new RuntimeException("Ошибка при чтении страницы документации", e);
        }
    }

    public MoveDocumentPageResponse movePage(MoveDocumentPageRequest request) {
        try {
            ensureRepositoryReady();

            String sourceRelativePath = request.getPage().getRelativePath();
            String targetParentRelativePath = request.getDestinationDirectory();

            validatePath(sourceRelativePath);
            validatePath(targetParentRelativePath);

            Path sourcePageDir = baseDir.resolve(sourceRelativePath).normalize();
            if (!sourcePageDir.startsWith(baseDir) || !Files.isDirectory(sourcePageDir)) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", sourceRelativePath)
                );
            }

            Path targetParentDir = baseDir.resolve(targetParentRelativePath).normalize();
            if (!targetParentDir.startsWith(baseDir) || !Files.isDirectory(targetParentDir)) {
                throw new PageNotFoundException(
                        AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", targetParentRelativePath)
                );
            }

            String pageName = sourcePageDir.getFileName().toString();
            Path targetPageDir = targetParentDir.resolve(pageName).normalize();

            if (!targetPageDir.startsWith(baseDir)) {
                throw new InvalidRequestException(
                        AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", targetPageDir.toString())
                );
            }

            if (Files.exists(targetPageDir)) {
                throw new PageConflictException(
                        AppCodeMessageKey.RESP_PAGE_CONFLICT,
                        Map.of("0", pageName)
                );
            }

            String pageId = extractPageId(sourcePageDir);
            Path oldParentDir = sourcePageDir.getParent();

            Files.move(sourcePageDir, targetPageDir);

            Path oldMdFile = oldParentDir.resolve(pageName + ".md");
            Path newMdFile = targetParentDir.resolve(pageName + ".md");
            if (Files.exists(oldMdFile)) {
                Files.move(oldMdFile, newMdFile);
            }

            if (oldParentDir != null) {
                ObjectNode oldParentIndex = indexJsonService.read(oldParentDir);
                indexJsonService.removeChild(oldParentIndex, pageId);
                indexJsonService.write(oldParentDir, oldParentIndex);
            }

            ObjectNode newParentIndex = indexJsonService.read(targetParentDir);
            indexJsonService.addOrUpdateChild(newParentIndex, pageId, pageName, false);

            Integer order = request.getOrder();
            if (order != null) {
                if (newParentIndex.has("child_pages") && newParentIndex.get("child_pages").isArray()) {
                    for (JsonNode child : newParentIndex.get("child_pages")) {
                        if (child.has("id") && pageId.equals(child.get("id").asText())) {
                            if (child instanceof ObjectNode childObj) {
                                childObj.put("order", order);
                            }
                            break;
                        }
                    }
                }
            }
            indexJsonService.write(targetParentDir, newParentIndex);

            String newRelativePath = baseDir.relativize(targetPageDir).toString().replace("\\", "/");
            MoveDocumentPageResponse response = new MoveDocumentPageResponse();
            response.setRelativePath(newRelativePath);
            return response;

        } catch (IOException e) {
            throw new RuntimeException("Ошибка при перемещении страницы", e);
        }
    }


    private void ensureRepositoryReady() {
        GitRepo documentationRepo = gitRepositoryService.getDocumentationGitRepository();
        if (documentationRepo == null) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        }
        if (Boolean.FALSE.equals(documentationRepo.getEnabled())) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_ENABLED);
        }
        if (!localGitRepositoryService.isRepositoryExists() || !Files.isDirectory(baseDir)) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
        }
    }

    private void updateParentChildTitle(Path parentDir, String pageId, String newTitle) {
        try {
            ObjectNode parentNode = indexJsonService.read(parentDir);
            indexJsonService.addOrUpdateChild(parentNode, pageId, newTitle, false);
            indexJsonService.write(parentDir, parentNode);
        } catch (IOException e) {
            log.warn("Не удалось обновить родительский _index.json в: {}", parentDir, e);
        }
    }

    private String extractPageId(Path pageDir) throws IOException {
        ObjectNode node = indexJsonService.read(pageDir);
        if (node.has("id")) {
            return node.get("id").asText();
        }
        throw new InvalidRequestException(
                AppCodeMessageKey.RESP_INVALID_PATH,
                Map.of("0", "Missing 'id' in _index.json")
        );
    }

    private void deleteRecursively(Path path) throws IOException {
        if (Files.isDirectory(path)) {
            try (var stream = Files.list(path)) {
                stream.forEach(p -> {
                    try {
                        deleteRecursively(p);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
            }
            Files.delete(path);
        } else {
            Files.delete(path);
        }
    }

    public boolean hasChildren(Path dir) {
        try {
            return Files.list(dir)
                    .anyMatch(p -> !"_index.json".equals(p.getFileName().toString()));
        } catch (IOException e) {
            return false;
        }
    }


    private void validatePath(String path) {
        if (path == null || path.isBlank() || path.contains("..") || path.startsWith("/")) {
            throw new InvalidRequestException(
                    AppCodeMessageKey.RESP_INVALID_PATH,
                    Map.of("0", path)
            );
        }
    }

    private void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new InvalidRequestException(
                    AppCodeMessageKey.RESP_INVALID_NAME,
                    Map.of("0", name)
            );
        }
        if (name.matches(".*[\\\\/:*?\"<>|].*")) {
            throw new InvalidRequestException(
                    AppCodeMessageKey.RESP_INVALID_NAME,
                    Map.of("0", name)
            );
        }
    }

    private String sanitizeName(String name) {
        String s = name.trim();
        s = s.replaceAll("[\\\\/:*?\"<>|]", "_");
        return s;
    }

    private String getFileExtension(DocumentPageKind kind) {
        return switch (kind) {
            case MARKDOWN -> "md";
            case PLANTUML -> "puml";
            case OPENAPI -> "yaml";
        };
    }

    private ObjectNode getOrCreateIndex(Path dir) throws IOException {
        Path indexPath = dir.resolve("_index.json");
        if (Files.exists(indexPath)) {
            return indexJsonService.read(dir);
        }
        ObjectNode obj = indexJsonService.newIndex(UUID.randomUUID().toString(), dir.getFileName() != null ? dir.getFileName().toString() : "root");
        Files.createDirectories(dir);
        indexJsonService.write(dir, obj);
        return obj;
    }

    private void ensureParentDirectoryExists(Path parentDir) throws IOException {
        if (Files.isDirectory(parentDir)) {
            return;
        }
        Path grandParent = parentDir.getParent();
        if (grandParent == null) {
            Files.createDirectories(parentDir);
            return;
        }
        String parentName = parentDir.getFileName().toString();
        Path existingPage = findExistingParentFile(grandParent, parentName);
        if (existingPage != null) {
            Files.createDirectories(parentDir);
            // create index for the parent section
            ObjectNode parentIndex = indexJsonService.newIndex(UUID.randomUUID().toString(), parentName);
            indexJsonService.write(parentDir, parentIndex);

            // move the existing page into the new directory, keeping its name
            Path moved = parentDir.resolve(existingPage.getFileName().toString());
            Files.move(existingPage, moved);

            // register the parent section in the grandparent index
            addChildToParent(grandParent, parentIndex.get("id").asText(), parentName);
            return;
        }
        // no file to convert; just create directory
        Files.createDirectories(parentDir);
    }

    private Path findExistingParentFile(Path dir, String baseName) {
        String[] exts = {".md", ".puml", ".yaml", ".yml"};
        for (String ext : exts) {
            Path candidate = dir.resolve(baseName + ext);
            if (Files.exists(candidate) && Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private void addChildToParent(Path parentDir, String pageId, String pageTitle) {
        try {
            ObjectNode parentIndex = getOrCreateIndex(parentDir);
            indexJsonService.addOrUpdateChild(parentIndex, pageId, pageTitle, false);
            indexJsonService.write(parentDir, parentIndex);
        } catch (IOException e) {
            log.warn("Не удалось обновить родительский _index.json в: {}", parentDir, e);
        }
    }

    public Path findPageDirById(UUID pageId) throws IOException {
        try (var stream = Files.walk(baseDir)) {
            Optional<Path> result = stream
                    .filter(Files::isDirectory)
                    .filter(dir -> Files.exists(dir.resolve("_index.json")))
                    .filter(dir -> {
                        try {
                            ObjectNode node = indexJsonService.read(dir);
                            return node.has("id") && pageId.toString().equals(node.get("id").asText());
                        } catch (IOException e) {
                            return false;
                        }
                    })
                    .findFirst();

            if (result.isPresent()) {
                return result.get();
            } else {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                        Map.of("0", pageId.toString()));
            }
        }
    }

    public EventGraphDTO linkPageToGraph(AddPageLinkRequest request) {
        if (request == null) {
            throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                    Map.of("0", "Пустой запрос"));
        }

        EventGraphDTO graph = request.getEventGraph();
        if (graph == null) {
            throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                    Map.of("0", "Пустой граф (eventGraph == null)"));
        }

        ensureRepositoryReady();
        if (request.getObjectId() == null || request.getObjectId().isBlank()) {
            throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                    Map.of("0", "Не указан objectId"));
        }

        try {
            Path pageDir;
            if (request.getPageId() != null && !request.getPageId().isBlank()) {
                UUID pid;
                try {
                    pid = UUID.fromString(request.getPageId());
                } catch (IllegalArgumentException ex) {
                    throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                            Map.of("0", "Некорректный UUID страницы: " + request.getPageId()));
                }
                pageDir = findPageDirById(pid);
            } else if (request.getPagePath() != null && !request.getPagePath().isBlank()) {
                validatePath(request.getPagePath());
                Path resolved = baseDir.resolve(request.getPagePath()).normalize();
                if (!resolved.startsWith(baseDir)) {
                    throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                            Map.of("0", request.getPagePath()));
                }
                if (Files.isDirectory(resolved)) {
                    pageDir = resolved;
                } else if (Files.isRegularFile(resolved)) {
                    pageDir = resolved.getParent();
                } else {
                    throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                            Map.of("0", request.getPagePath()));
                }
            } else {
                throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", "Не указан pageId или pagePath"));
            }

            linkGraphNodeToPage(pageDir, request.getObjectId());

            UUID pageUuid = pageIdFromDir(pageDir);
            UUID objectUuid;
            try {
                objectUuid = UUID.fromString(request.getObjectId());
            } catch (IllegalArgumentException e) {
                throw new BadRequestException(AppCodeMessageKey.RESP_INVALID_PATH,
                        Map.of("0", "Некорректный UUID объекта: " + request.getObjectId()));
            }

            boolean updated = false;

            String type = request.getObjectType();
            if (type != null) type = type.trim().toLowerCase(Locale.ROOT);

            if (type == null || "event".equals(type)) {
                if (graph.getEvents() != null) {
                    for (EventDTO event : graph.getEvents()) {
                        if (objectUuid.equals(event.getId())) {
                            if (event.getRelatedPages() == null) {
                                event.setRelatedPages(new LinkedHashSet<>());
                            }
                            event.getRelatedPages().add(pageUuid);
                            updated = true;
                            break;
                        }
                    }
                }
            }

            if (!updated && (type == null || "service".equals(type) || "topic".equals(type) || "http".equals(type))) {
                if (graph.getNodes() != null) {
                    for (NodeDTO node : graph.getNodes()) {
                        if (objectUuid.equals(node.getId())) {
                            if (node.getRelatedPages() == null) {
                                node.setRelatedPages(new LinkedHashSet<>());
                            }
                            node.getRelatedPages().add(pageUuid);
                            updated = true;
                            break;
                        }
                    }
                }
            }

            if (!updated) {
                log.warn("Объект с id {} не найден в графе (type={})", objectUuid, request.getObjectType());
            }

            return graph;

        } catch (PageNotFoundException | BadRequestException e) {
            throw e;
        } catch (Exception e) {
            log.error("Ошибка при привязке страницы к графу", e);
            throw new RuntimeException("Ошибка при привязке страницы к графу: " + e.getMessage(), e);
        }
    }


    private UUID pageIdFromDir(Path pageDir) throws IOException {
        ObjectNode index = indexJsonService.read(pageDir);
        return UUID.fromString(index.get("id").asText());
    }

    public void linkGraphNodeToPage(Path pageDir, String objectId) throws IOException {
        ObjectNode index = indexJsonService.read(pageDir);

        if (!index.has("related_objects") || !index.get("related_objects").isArray()) {
            index.set("related_objects", objectMapper.createArrayNode());
        }

        var arrayNode = (com.fasterxml.jackson.databind.node.ArrayNode) index.get("related_objects");

        boolean exists = false;
        for (JsonNode node : arrayNode) {
            if (node.asText().equals(objectId)) {
                exists = true;
                break;
            }
        }
        if (!exists) {
            arrayNode.add(objectId);
        }

        indexJsonService.write(pageDir, index);
    }

    public DocumentationTreeResponse getTreeByPath(String pagePath) {
        ensureRepositoryReady();

        // If pagePath is null or blank, return first level tree
        if (pagePath == null || pagePath.isBlank()) {
            DocumentationTreeResponse resp = new DocumentationTreeResponse();
            List<DocumentationTreeLevel> levels = new ArrayList<>();
            levels.add(buildLevel(baseDir));
            resp.setLevels(levels);
            return resp;
        }

        if (pagePath.contains("..") || pagePath.startsWith("/")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", pagePath));
        }
        if (!pagePath.endsWith(".md")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Path must end with .md"));
        }
        String normalized = pagePath.replace("\\", "/");
        int lastSlash = normalized.lastIndexOf('/');
        if (lastSlash <= 0) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", pagePath));
        }
        String[] segments = normalized.substring(0, lastSlash).split("/");

        Path curr = baseDir;
        List<DocumentationTreeLevel> levels = new ArrayList<>();

        for (String segment : segments) {
            DocumentationTreeLevel level = buildLevel(curr);
            levels.add(level);

            // Find next directory by directory name among children
            Path nextDir = findChildDirBySegment(curr, segment);
            if (nextDir == null) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", pagePath));
            }
            curr = nextDir;
        }

        // add the level of the target directory as well
        levels.add(buildLevel(curr));

        DocumentationTreeResponse resp = new DocumentationTreeResponse();
        resp.setLevels(levels);
        return resp;
    }

    public DocumentationTreeLevel getLevel(String levelPath) {
        ensureRepositoryReady();
        Path dir;
        if (levelPath == null || levelPath.isBlank()) {
            dir = baseDir;
        } else {
            validatePath(levelPath);
            dir = baseDir.resolve(levelPath).normalize();
            if (!dir.startsWith(baseDir) || !Files.isDirectory(dir)) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", levelPath));
            }
        }
        return buildLevel(dir);
    }

    private DocumentationTreeLevel buildLevel(Path dir) {
        try {
            ObjectNode parentIndex = indexJsonService.read(dir);
            Map<String, Path> childIdToDir = mapChildIdToDir(dir, parentIndex);

            List<DocumentationPageInfo> items = new ArrayList<>();
            if (parentIndex.has("child_pages") && parentIndex.get("child_pages").isArray()) {
                List<JsonNode> children = new ArrayList<>();
                parentIndex.get("child_pages").forEach(children::add);
                children.sort((a, b) -> {
                    int oa = a.has("order") ? a.get("order").asInt() : Integer.MAX_VALUE;
                    int ob = b.has("order") ? b.get("order").asInt() : Integer.MAX_VALUE;
                    int c = Integer.compare(oa, ob);
                    if (c != 0) return c;
                    String ta = a.has("title") ? a.get("title").asText("") : "";
                    String tb = b.has("title") ? b.get("title").asText("") : "";
                    c = ta.compareTo(tb);
                    if (c != 0) return c;
                    String ia = a.has("id") ? a.get("id").asText("") : "";
                    String ib = b.has("id") ? b.get("id").asText("") : "";
                    return ia.compareTo(ib);
                });

                for (JsonNode childRef : children) {
                    String id = childRef.has("id") ? childRef.get("id").asText() : null;
                    Path childDir = id != null ? childIdToDir.get(id) : null;
                    if (childDir == null) {
                        // hidden or mismatch; skip
                        continue;
                    }
                    ObjectNode childIndex = indexJsonService.read(childDir);

                    // Soft validations
                    String childIndexId = childIndex.has("id") ? childIndex.get("id").asText() : null;
                    if (id != null && childIndexId != null && !id.equals(childIndexId)) {
                        log.error("Child id mismatch: ref {} vs index {} at {}", id, childIndexId, childDir);
                    }
                    if (childRef.has("title") && childIndex.has("title")) {
                        String rt = childRef.get("title").asText();
                        String it = childIndex.get("title").asText();
                        if (!Objects.equals(rt, it)) {
                            log.warn("Title mismatch for {}: ref '{}' vs index '{}'", id, rt, it);
                        }
                    }

                    String title = childIndex.has("title") ? childIndex.get("title").asText() : childDir.getFileName().toString();
                    String contentPath = resolveContentPath(childDir, title);

                    DocumentationPageInfo item = new DocumentationPageInfo();
                    item.setId(UUID.fromString(childIndex.get("id").asText()));
                    item.setTitle(title);
                    // tags
                    if (childIndex.has("tags") && childIndex.get("tags").isArray()) {
                        List<String> tags = new ArrayList<>();
                        childIndex.get("tags").forEach(n -> tags.add(n.asText()));
                        item.setTags(tags);
                    } else {
                        item.setTags(new ArrayList<>());
                    }
                    // linked_objects
                    if (childIndex.has("linked_objects") && childIndex.get("linked_objects").isArray()) {
                        List<LinkedObject> linked = new ArrayList<>();
                        childIndex.get("linked_objects").forEach(n -> {
                            try {
                                if (n.has("type") && n.has("id")) {
                                    String typeStr = n.get("type").asText();
                                    String idStr = n.get("id").asText();
                                    LinkedObject.TypeEnum typeEnum = LinkedObject.TypeEnum.fromValue(typeStr.toUpperCase(Locale.ROOT));
                                    UUID uuid = UUID.fromString(idStr);
                                    LinkedObject lo = new LinkedObject(typeEnum, uuid);
                                    linked.add(lo);
                                }
                            } catch (IllegalArgumentException e) {
                                log.warn("Invalid linked_object: {}", n, e);
                            }
                        });
                        item.setLinkedObjects(linked);
                    } else {
                        item.setLinkedObjects(new ArrayList<>());
                    }
                    // has_children
                    boolean hasChildren = childIndex.has("child_pages") && childIndex.get("child_pages").isArray() && childIndex.get("child_pages").size() > 0;
                    item.setHasChildren(hasChildren);

                    // order
                    int order = childRef.has("order") ? childRef.get("order").asInt() : 0;
                    item.setOrder(order);

                    item.setPagePath(contentPath);
                    
                    // Set absolute path
                    Path absoluteContentPath = baseDir.resolve(contentPath).normalize();
                    item.setAbsolutePath(absoluteContentPath.toString());

                    items.add(item);
                }
            }

            DocumentationTreeLevel level = new DocumentationTreeLevel();
            level.setPages(items);
            String levelPath = baseDir.relativize(dir).toString().replace("\\", "/");
            level.setLevelPath(levelPath);
            if (parentIndex.has("id")) {
                level.setParentPageUUID(UUID.fromString(parentIndex.get("id").asText()));
            }
            return level;
        } catch (IOException e) {
            throw new RuntimeException("Ошибка при чтении уровня документации", e);
        }
    }

    private Map<String, Path> mapChildIdToDir(Path parent, ObjectNode parentIndex) throws IOException {
        Map<String, Path> map = new HashMap<>();
        
        // Collect IDs from parent's child_pages
        Set<String> allowedIds = new HashSet<>();
        if (parentIndex.has("child_pages") && parentIndex.get("child_pages").isArray()) {
            parentIndex.get("child_pages").forEach(childRef -> {
                if (childRef.has("id")) {
                    allowedIds.add(childRef.get("id").asText());
                }
            });
        }
        
        // Map only directories that are listed in parent's child_pages
        try (var stream = Files.list(parent)) {
            stream.filter(Files::isDirectory).forEach(d -> {
                Path indexPath = d.resolve("_index.json");
                if (Files.exists(indexPath)) {
                    try {
                        ObjectNode idx = indexJsonService.read(d);
                        if (idx.has("id")) {
                            String childId = idx.get("id").asText();
                            // Only add if this ID is in parent's child_pages
                            if (allowedIds.contains(childId)) {
                                map.put(childId, d);
                            }
                        }
                    } catch (IOException ignored) {}
                }
            });
        }
        return map;
    }

    private Path findChildDirBySegment(Path parent, String segmentName) {
        try (var stream = Files.list(parent)) {
            return stream.filter(Files::isDirectory)
                    .filter(d -> d.getFileName().toString().equals(segmentName))
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private String resolveContentPath(Path pageDir, String title) {
        try {
            // Preferred <title>.md
            Path preferred = pageDir.resolve(title + ".md");
            if (Files.exists(preferred)) {
                return baseDir.relativize(preferred).toString().replace("\\", "/");
            }
            // Find .md files excluding README.md
            List<Path> mds = new ArrayList<>();
            try (var stream = Files.list(pageDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> {
                            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                            return n.endsWith(".md") && !n.equals("readme.md");
                        })
                        .forEach(mds::add);
            }
            if (mds.size() == 1) {
                return baseDir.relativize(mds.get(0)).toString().replace("\\", "/");
            }
            // Try directory name
            String dirName = pageDir.getFileName().toString();
            for (Path p : mds) {
                String n = p.getFileName().toString();
                if (n.equals(dirName + ".md")) {
                    return baseDir.relativize(p).toString().replace("\\", "/");
                }
            }
            if (!mds.isEmpty()) {
                log.warn("Ambiguous markdown selection in {}: choose first", pageDir);
                return baseDir.relativize(mds.get(0)).toString().replace("\\", "/");
            }
            return baseDir.relativize(preferred).toString().replace("\\", "/");
        } catch (IOException e) {
            throw new RuntimeException("Ошибка при определении markdown-файла", e);
        }
    }

    public ValidateLinksResponse validateLinks() {
        ensureRepositoryReady();
        AtomicInteger total = new AtomicInteger();
        AtomicInteger broken = new AtomicInteger();
        List<ValidateLinksResponseIssuesInner> issues = new ArrayList<>();

        try (var stream = Files.walk(baseDir)) {
            stream
                .filter(Files::isDirectory)
                .forEach(dir -> {
                    Path indexPath = dir.resolve("_index.json");
                    if (!Files.exists(indexPath)) return;
                    try {
                        ObjectNode node = indexJsonService.read(dir);
                        String pageId = node.has("id") ? node.get("id").asText() : null;

                        if (node.has("related_objects") && node.get("related_objects").isArray()) {
                            for (JsonNode rel : node.get("related_objects")) {
                                total.getAndIncrement();
                                String objectId = rel.isNull() ? null : rel.asText();
                                boolean invalid = (objectId == null || objectId.isBlank());
                                if (!invalid) {
                                    try {
                                        UUID.fromString(objectId);
                                    } catch (IllegalArgumentException ex) {
                                        invalid = true;
                                    }
                                }
                                if (invalid) {
                                    broken.getAndIncrement();
                                    issues.add(new ValidateLinksResponseIssuesInner()
                                            .pageId(pageId)
                                            .objectId(objectId)
                                            .type("INVALID_UUID")
                                    );
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.warn("Не удалось прочитать _index.json для директории {}: {}", dir, e.getMessage());
                        broken.getAndIncrement();
                        issues.add(new ValidateLinksResponseIssuesInner()
                                .pageId(null)
                                .objectId(null)
                                .type("INDEX_READ_ERROR")
                        );
                    }
                });
        } catch (IOException e) {
            throw new RuntimeException("Ошибка при проверке связей: " + e.getMessage(), e);
        }

        ValidateLinksResponse resp = new ValidateLinksResponse();
        resp.setTotalLinks(total.get());
        resp.setBrokenLinks(broken.get());
        resp.setIssues(issues);
        return resp;
    }
}
