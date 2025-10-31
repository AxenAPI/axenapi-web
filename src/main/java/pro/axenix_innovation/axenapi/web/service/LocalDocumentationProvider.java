package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.SearchResultWithTotal;
import pro.axenix_innovation.axenapi.web.exception.BadRequestException;
import pro.axenix_innovation.axenapi.web.exception.InvalidRequestException;
import pro.axenix_innovation.axenapi.web.exception.PageConflictException;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.model.*;
import pro.axenix_innovation.axenapi.web.repository.DocPageGraphLinkRepository;
import pro.axenix_innovation.axenapi.web.service.git.GitRepositoryService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
@Profile("local")
public class LocalDocumentationProvider implements DocumentationProvider{

    @Getter
    private Path baseDir;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final LocalGitRepositoryService localGitRepositoryService;
    private final GitRepositoryService gitRepositoryService;
    private final IndexJsonService indexJsonService;
    private DocPageIndexService docPageIndexService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final DocPageGraphLinkRepository linkRepository;
    
    private static final Pattern MARKDOWN_HEADING_PATTERN = Pattern.compile("^#\\s+(.+)$", Pattern.MULTILINE);
    
    private String extractTitleFromMarkdown(String content) {
        Matcher matcher = MARKDOWN_HEADING_PATTERN.matcher(content);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return null;
    }

    private static class NoopDocPageIndexService extends DocPageIndexService {
        public NoopDocPageIndexService(IndexJsonService indexJsonService,
                                       LocalGitRepositoryService localGitRepositoryService) {
            super(null, null, indexJsonService, localGitRepositoryService, event -> {});
        }
        @Override
        public java.util.Optional<DocPageIndexService.Record> resolveByUuid(java.util.UUID pageUuid) { return java.util.Optional.empty(); }
        @Override
        public void refreshIndexForPageDir(java.nio.file.Path pageDir) { }
        @Override
        public void removeFromIndexByUuid(java.util.UUID pageUuid) { }
        @Override
        public void updateGraphLinks(java.util.UUID pageUuid, java.util.Collection<pro.axenix_innovation.axenapi.web.model.LinkedObject> linked) { }
        @Override
        public void upsertGraphLink(java.util.UUID pageUuid, java.util.UUID objectUuid, String type) { }
    }

    @PostConstruct
    public void init() {
        this.docPageIndexService = new NoopDocPageIndexService(indexJsonService, localGitRepositoryService);

        refreshBaseDir();
    }

    private void refreshBaseDir() {
        String repoPath = localGitRepositoryService.getRepositoryLocalPath();
        if (repoPath == null || repoPath.isBlank()) {
            this.baseDir = null;
            return;
        }
        Path newBase = Paths.get(repoPath).toAbsolutePath().normalize();
        if (this.baseDir == null || !this.baseDir.equals(newBase)) {
            this.baseDir = newBase;
            indexJsonService.setBaseDir(this.baseDir);
        }
    }
    public RenameDocumentPageResponse renamePage(RenameDocumentPageRequest request) throws IOException {
        ensureRepositoryReady();

        if (request == null) {
            throw new IllegalArgumentException("Запрос не может быть null");
        }

        DocumentPageRef pageRef = request.getPage();
        String newName = request.getNewName();

        if (pageRef == null || pageRef.getRelativePath() == null) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Отсутствует page.relativePath"));
        }
        if (newName == null || newName.isBlank()) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_NAME, Map.of("0", "Новое имя пустое"));
        }

        String relativePath = stripLeadingSlashes(pageRef.getRelativePath());
        validatePath(relativePath);
        validateName(newName);

        Path pageDir = baseDir.resolve(relativePath).normalize();
        if (!pageDir.startsWith(baseDir) || !Files.isDirectory(pageDir)) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", relativePath));
        }

        Path parentDir = pageDir.getParent();
        if (parentDir == null || parentDir.equals(baseDir.getParent())) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Нельзя переименовать корень"));
        }

        String dirName = pageDir.getFileName().toString();

        ObjectNode parentIndex = indexJsonService.read(parentDir);
        if (!parentIndex.has("child_pages") || !parentIndex.get("child_pages").isArray()) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", "Родительский индекс повреждён"));
        }

        ArrayNode children = (ArrayNode) parentIndex.get("child_pages");
        ObjectNode pageNode = findChildByDirName(children, dirName);
        if (pageNode == null) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                    Map.of("0", "Страница не найдена в индексе: " + dirName));
        }

        // Получаем текущий заголовок
        String currentTitle = pageNode.has("title") ? pageNode.get("title").asText() : dirName;

        // Обновляем только заголовок в _index.json, не переименовываем каталог и файлы
        pageNode.put("title", newName);
        indexJsonService.write(parentDir, parentIndex);

        // Не публикуем событие PageRenamedEvent, так как физического переименования не происходит
        // Это предотвращает возможные побочные эффекты, такие как создание или переименование файлов

        String newRelativePath = baseDir.relativize(pageDir).toString().replace("\\", "/");
        RenameDocumentPageResponse response = new RenameDocumentPageResponse();
        response.setRelativePath(newRelativePath);
        return response;
    }

    private Path findExistingMdFile(Path dir, String oldDirName, String oldTitle) {
        Path candidate1 = dir.resolve(oldDirName + ".md");
        Path candidate2 = dir.resolve(oldTitle + ".md");
        if (Files.exists(candidate1)) {
            return candidate1;
        }
        if (Files.exists(candidate2)) {
            return candidate2;
        }
        return null;
    }

    public DeleteDocumentPageResponse deletePage(DeleteDocumentPageRequest request) throws IOException {
        ensureRepositoryReady();

        if (request == null || request.getRelativePath() == null) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "relativePath is required"));
        }

        String relativePath = stripLeadingSlashes(request.getRelativePath());
        validatePath(relativePath);

        Path pageDir = baseDir.resolve(relativePath).normalize();
        if (!pageDir.startsWith(baseDir) || !Files.isDirectory(pageDir)) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", relativePath));
        }

        Path parentDir = pageDir.getParent();
        if (parentDir == null || parentDir.equals(baseDir.getParent())) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Cannot delete root"));
        }

        String pageId = extractPageId(pageDir);
        if (pageId == null) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", "Page ID not found in index"));
        }

        try {
            deleteRecursivelyWithRetry(pageDir);
        } catch (IOException e) {
            log.error("Ошибка удаления директории {}: {}", pageDir, e.getMessage(), e);
            throw new BadRequestException(AppCodeMessageKey.RESP_DELETE_FAILED,
                    Map.of("0", pageDir.getFileName().toString(), "1", e.getMessage()));
        }

        if (parentDir != null) {
            try {
                ObjectNode parentIndex = indexJsonService.read(parentDir);
                indexJsonService.removeChild(parentIndex, pageId);
                indexJsonService.write(parentDir, parentIndex);
            } catch (IOException e) {
                log.warn("Не удалось обновить родительский _index.json при удалении страницы {}", pageId, e);
            }
        }

        try {
            UUID uuid = UUID.fromString(pageId);
            applicationEventPublisher.publishEvent(new DocPageIndexService.PageDeletedEvent(uuid, pageDir));
        } catch (Exception ex) {
            log.warn("Не удалось опубликовать PageDeletedEvent для {}: {}", pageId, ex.getMessage());
        }

        String relativeParentPath = baseDir.relativize(parentDir).toString();
        boolean parentHasChildren = parentDir != null && hasChildren(relativeParentPath.isEmpty() ? "." : relativeParentPath);
        DeleteDocumentPageResponse response = new DeleteDocumentPageResponse();
        response.setParentHasChildren(parentHasChildren);
        return response;
    }

    private void deleteRecursivelyWithRetry(Path dir) throws IOException {
        IOException lastException = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                deleteRecursively(dir);
                return;
            } catch (IOException e) {
                lastException = e;
                log.warn("Не удалось удалить файл/директорию {}, попытка {}/5: {}", dir, attempt + 1, e.getMessage());
                if (attempt < 4) {
                    try {
                        Thread.sleep(500); // Увеличиваем задержку
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        if (lastException != null) {
            throw lastException;
        }
    }

    private void deleteRecursively(Path dir) throws IOException {
        if (Files.isDirectory(dir)) {
            try (var stream = Files.walk(dir)) {
                stream.sorted(Comparator.reverseOrder())
                        .forEach(path -> {
                            try {
                                Files.delete(path);
                            } catch (IOException e) {
                                throw new UncheckedIOException(e);
                            }
                        });
            } catch (UncheckedIOException e) {
                throw e.getCause();
            }
        } else {
            Files.delete(dir);
        }
    }
    /**
     * Рекурсивно гарантирует, что директория и все её родители зарегистрированы в _index.json.
     */
    private void ensureDirectoryInIndex(Path dir) throws IOException {
        if (dir == null || dir.equals(baseDir)) {
            return;
        }

        Path parent = dir.getParent();
        if (parent != null && !parent.equals(baseDir)) {
            ensureDirectoryInIndex(parent);
        }

        try {
            indexJsonService.read(dir);
        } catch (IOException e) {
            String id = UUID.randomUUID().toString();
            String title = dir.getFileName().toString();
            ObjectNode indexNode = indexJsonService.newIndex(id, title);
            indexJsonService.write(dir, indexNode);
            log.debug("Инициализирован индекс для директории: {}", dir);
        }
    }

    public CreateDocumentPageResponse createPage(CreateDocumentPageRequest request) throws IOException {
        ensureRepositoryReady();

        if (request == null) {
            throw new IllegalArgumentException("Запрос не может быть null");
        }

        String targetDirectory = request.getTargetDirectory();
        String pageName = request.getPageName();
        DocumentPageKind kind = request.getKind();

        if (targetDirectory == null || targetDirectory.isBlank()) {
            throw new IllegalArgumentException("targetDirectory не может быть пустым");
        }
        if (pageName == null || pageName.isBlank()) {
            throw new IllegalArgumentException("pageName не может быть пустым");
        }

        if (kind == null) {
            kind = DocumentPageKind.MARKDOWN;
        }

        String extension;
        String defaultContent;
        switch (kind) {
            case MARKDOWN:
                extension = ".md";
                defaultContent = "# " + pageName + System.lineSeparator();
                break;
            case PLANTUML:
                extension = ".puml";
                defaultContent = "@startuml\n\n@enduml\n";
                break;
            case OPENAPI:
                extension = ".yaml";
                defaultContent = "openapi: 3.0.0\n" +
                        "info:\n" +
                        "  title: " + pageName + "\n" +
                        "  version: 1.0.0\n" +
                        "paths: {}\n";
                break;
            default:
                throw new IllegalArgumentException("Неподдерживаемый тип страницы: " + kind);
        }

        String normalizedDir = stripLeadingSlashes(targetDirectory);
        validatePath(normalizedDir);

        Path parentDir = baseDir.resolve(normalizedDir).normalize();
        if (!parentDir.startsWith(baseDir)) {
            throw new IllegalArgumentException("Путь выходит за пределы базовой директории");
        }

        if (!Files.exists(parentDir)) {
            Files.createDirectories(parentDir);
        }

        Path parentAsMdFile = null;
        if (parentDir.getFileName() != null) {
            parentAsMdFile = parentDir.getParent().resolve(parentDir.getFileName().toString() + ".md");
        }

        if (!Files.exists(parentDir) && parentAsMdFile != null && Files.exists(parentAsMdFile)) {
            Files.createDirectories(parentDir);
            Path newMdFile = parentDir.resolve(parentAsMdFile.getFileName());
            Files.move(parentAsMdFile, newMdFile);

            String parentId = UUID.randomUUID().toString();
            String parentTitle = parentAsMdFile.getFileName().toString().replace(".md", "");
            ObjectNode parentIndex = indexJsonService.newIndex(parentId, parentTitle);
            indexJsonService.write(parentDir, parentIndex);
            log.debug("Переименован .md файл в директорию: {}", parentDir);
        } else {
            ensureDirectoryInIndex(parentDir);
        }

        if (!Files.isDirectory(parentDir)) {
            throw new IllegalArgumentException("Родительская директория не является каталогом: " + parentDir);
        }

        ObjectNode parentIndexNode = indexJsonService.read(parentDir);

        String dirName = sanitizeName(pageName);
        Path pageDir = parentDir.resolve(dirName);
        if (Files.exists(pageDir)) {
            throw new PageConflictException(AppCodeMessageKey.RESP_PAGE_CONFLICT, Map.of("0", dirName));
        }
        Files.createDirectories(pageDir);

        Path contentFile = pageDir.resolve(dirName + extension);
        Files.write(contentFile, defaultContent.getBytes(StandardCharsets.UTF_8));

        String pageId = UUID.randomUUID().toString();
        indexJsonService.addOrUpdateChild(parentIndexNode, pageId, pageName, false);
        indexJsonService.write(parentDir, parentIndexNode);

        log.info("Создана страница: {} (id={}, kind={})", pageDir, pageId, kind);

        String relativePagePath = baseDir.relativize(contentFile).toString().replace("\\", "/");
        CreateDocumentPageResponse response = new CreateDocumentPageResponse();
        response.setRelativePath(relativePagePath);
        return response;
    }


    public DocumentationPageByUuidResponse getPageByUuid(UUID uuid) throws IOException {
        ensureRepositoryReady();
        Path pageDir = findPageDirById(uuid);

        Path parentDir = pageDir.getParent();
        if (parentDir == null) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", uuid.toString()));
        }

        ObjectNode parentIndex = indexJsonService.read(parentDir);
        String dirName = pageDir.getFileName().toString();
        ObjectNode child = findChildByDirName((ArrayNode) parentIndex.get("child_pages"), dirName);

        if (child == null) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", uuid.toString()));
        }

        if (!child.has("title")) {
            throw new IllegalStateException("Запись в индексе не содержит 'title' для UUID: " + uuid);
        }

        String title = child.get("title").asText();
        String contentPath = resolveContentPath(pageDir, title);

        if (contentPath == null || contentPath.isBlank()) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", uuid.toString()));
        }

        List<String> tags = new ArrayList<>();
        if (child.has("tags") && child.get("tags").isArray()) {
            child.get("tags").forEach(tagNode -> {
                if (tagNode.isTextual()) {
                    tags.add(tagNode.asText());
                }
            });
        }

        List<LinkedObject> linkedObjects = linkRepository.findByPage(uuid).stream()
                .map(link -> {
                    try {
                        UUID objId = link.getObjectUuid();
                        LinkedObject.TypeEnum type = LinkedObject.TypeEnum.fromValue(
                                link.getObjectType().toUpperCase(Locale.ROOT)
                        );
                        return new LinkedObject(type, objId);
                    } catch (Exception e) {
                        log.warn("Неверный тип связи для страницы {}: тип={}, объект={}",
                                uuid, link.getObjectType(), link.getObjectUuid(), e);
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .toList();

        String normalizedFilePath = contentPath.startsWith("/") ? contentPath.substring(1) : contentPath;

        DocumentationPageByUuidResponse resp = new DocumentationPageByUuidResponse();
        resp.setUuid(uuid);
        resp.setFilePath(normalizedFilePath);
        resp.setTitle(title);
        resp.setTags(tags);
        resp.setLinkedObjects(linkedObjects);
        return resp;
    }
    /**
     * Build DocumentationPageInfo by content file relative path (e.g., dir/page.md)
     */
    public DocumentationPageInfo getPageInfoByContentPath(String relativeContentPath) {
        ensureRepositoryReady();
        if (relativeContentPath == null || relativeContentPath.isBlank() || !relativeContentPath.endsWith(".md")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", relativeContentPath));
        }
        String normalized = stripLeadingSlashes(relativeContentPath);
        if (normalized.contains("..")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", relativeContentPath));
        }
        Path content = baseDir.resolve(normalized).normalize();
        if (!content.startsWith(baseDir) || !Files.isRegularFile(content)) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", normalized));
        }
        Path pageDir = content.getParent();
        if (pageDir == null || pageDir.equals(baseDir)) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", relativeContentPath));
        }

        try {
            Path parentDir = pageDir.getParent();
            ObjectNode parentIndex = indexJsonService.read(parentDir);
            String dirName = pageDir.getFileName().toString();
            ArrayNode children = (ArrayNode) parentIndex.get("child_pages");
            ObjectNode childIndex = findChildByDirName(children, dirName);

            if (childIndex == null) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", relativeContentPath));
            }

            String title = childIndex.has("title") ? childIndex.get("title").asText() : dirName;
            String pagePath = resolveContentPath(pageDir, title);
            if (pagePath == null || pagePath.isBlank()) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", content.toString()));
            }

            DocumentationPageInfo info = new DocumentationPageInfo();
            if (childIndex.has("id")) {
                info.setId(UUID.fromString(childIndex.get("id").asText()));
            }
            info.setTitle(title);

            if (childIndex.has("tags") && childIndex.get("tags").isArray()) {
                List<String> tags = new ArrayList<>();
                childIndex.get("tags").forEach(n -> tags.add(n.asText()));
                info.setTags(tags);
            } else {
                info.setTags(new ArrayList<>());
            }

            if (childIndex.has("linked_objects") && childIndex.get("linked_objects").isArray()) {
                List<LinkedObject> linked = new ArrayList<>();
                childIndex.get("linked_objects").forEach(n -> {
                    try {
                        if (n.has("type") && n.has("id")) {
                            String typeStr = n.get("type").asText();
                            String idStr = n.get("id").asText();
                            LinkedObject.TypeEnum typeEnum = LinkedObject.TypeEnum.fromValue(typeStr.toUpperCase(Locale.ROOT));
                            UUID uuid = UUID.fromString(idStr);
                            linked.add(new LinkedObject(typeEnum, uuid));
                        }
                    } catch (IllegalArgumentException e) {
                        log.warn("Invalid linked_object: {}", n, e);
                    }
                });
                info.setLinkedObjects(linked);
            } else {
                info.setLinkedObjects(new ArrayList<>());
            }

            boolean hasChildren = childIndex.has("child_pages")
                    && childIndex.get("child_pages").isArray()
                    && childIndex.get("child_pages").size() > 0;
            info.setHasChildren(hasChildren);

            // order from parent index
            int order = 0;
            if (childIndex.has("id")) {
                String id = childIndex.get("id").asText();
                for (JsonNode childRef : children) {
                    if (childRef.has("id") && id.equals(childRef.get("id").asText())) {
                        order = childRef.has("order") ? childRef.get("order").asInt() : 0;
                        break;
                    }
                }
            }
            info.setOrder(order);

            String uiPagePath = normalizeUiRelPath(pagePath);
            info.setPagePath(uiPagePath);
            Path absoluteContentPath = baseDir.resolve(pagePath).normalize();
            info.setAbsolutePath(absoluteContentPath.toString().replace("\\", "/"));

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

            ObjectNode rootIndex = indexJsonService.read(baseDir);

            if (oldParentDir != null) {
                String oldParentRel = baseDir.relativize(oldParentDir).toString().replace("\\", "/");
                String[] oldSegments = oldParentRel.isEmpty() ? new String[0] : oldParentRel.split("/");
                ObjectNode oldParentNode = findNodeByPath(rootIndex, oldSegments);
                if (oldParentNode != null) {
                    indexJsonService.removeChild(oldParentNode, pageId);
                }
            }

            String newParentRel = baseDir.relativize(targetParentDir).toString().replace("\\", "/");
            String[] newSegments = newParentRel.isEmpty() ? new String[0] : newParentRel.split("/");
            ObjectNode newParentNode = findNodeByPath(rootIndex, newSegments);
            if (newParentNode != null) {
                indexJsonService.addOrUpdateChild(newParentNode, pageId, pageName, false);

                Integer order = request.getOrder();
                if (order != null) {
                    ArrayNode children = (ArrayNode) newParentNode.get("child_pages");
                    if (children != null) {
                        for (JsonNode child : children) {
                            if (child.has("id") && pageId.equals(child.get("id").asText()) && child instanceof ObjectNode childObj) {
                                childObj.put("order", order);
                                break;
                            }
                        }
                    }
                }
            }

            indexJsonService.write(baseDir, rootIndex);

            try {
                applicationEventPublisher.publishEvent(
                        new DocPageIndexService.PageMovedEvent(UUID.fromString(pageId), sourcePageDir, targetPageDir)
                );
            } catch (Exception ex) {
                log.warn("Failed to publish PageMovedEvent for {}: {}", pageId, ex.getMessage());
            }

            String newRelativePath = baseDir.relativize(targetPageDir).toString().replace("\\", "/");
            MoveDocumentPageResponse response = new MoveDocumentPageResponse();
            response.setRelativePath(newRelativePath);
            return response;

        } catch (IOException e) {
            throw new RuntimeException("Ошибка при перемещении страницы", e);
        }
    }

    private ObjectNode findNodeByPath(ObjectNode root, String[] pathSegments) {
        ObjectNode current = root;
        for (String segment : pathSegments) {
            if (current == null || !current.has("child_pages") || !current.get("child_pages").isArray()) {
                return null;
            }
            ArrayNode children = (ArrayNode) current.get("child_pages");
            ObjectNode next = null;
            for (JsonNode child : children) {
                if (child.isObject() && child.has("dir_name") && segment.equals(child.get("dir_name").asText())) {
                    next = (ObjectNode) child;
                    break;
                }
            }
            current = next;
        }
        return current;
    }

    private void ensureRepositoryReady() {
        GitRepo repo = gitRepositoryService.getDocumentationGitRepository();
        if (repo == null) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_FOUND);
        }
        if (Boolean.FALSE.equals(repo.getEnabled())) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_ENABLED);
        }

        if (!localGitRepositoryService.isRepositoryExists() || !localGitRepositoryService.isActiveRepositoryClonedAndMatches()) {
            log.warn("Локальный репозиторий не существует или не совпадает с настройками. Попытка повторного клонирования...");
            try {
                localGitRepositoryService.recloneRepository();
            } catch (IOException e) {
                log.error("Не удалось переклонировать репозиторий: {}", e.getMessage(), e);
                throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
            }
        }

        refreshBaseDir();
        if (baseDir == null || !Files.isDirectory(baseDir)) {
            throw new BadRequestException(AppCodeMessageKey.REPOSITORY_NOT_CLONED);
        }
    }

    private String extractPageId(Path pageDir) throws IOException {
        Path parentDir = pageDir.getParent();
        if (parentDir == null) {
            throw new IllegalArgumentException("Корневая страница не поддерживается");
        }
        ObjectNode parentIndex = indexJsonService.read(parentDir);
        String dirName = pageDir.getFileName().toString();
        ObjectNode child = findChildByDirName((ArrayNode) parentIndex.get("child_pages"), dirName);
        if (child == null || !child.has("id")) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", pageDir.toString()));
        }
        return child.get("id").asText();
    }

    public boolean hasChildren(String relativeDirPath) {
        Path dir = baseDir.resolve(stripLeadingSlashes(relativeDirPath)).normalize();
        try {
            return Files.list(dir)
                    .anyMatch(p -> Files.isDirectory(p)); // есть подпапки → hasChildren = true
        } catch (IOException e) {
            return false;
        }
    }

    private void validatePath(String path) {
        if (path == null || path.isBlank() || path.contains("..")) {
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
        if (name == null) return "unnamed";
        String s = name.trim();
        s = s.replaceAll("[\\\\/:*?\"<>|]", "_");
        s = s.replaceAll("[. ]+$", "");
        if (s.isEmpty()) {
            s = "page_" + UUID.randomUUID().toString().substring(0, 8);
        }
        return s;
    }

    public Path findPageDirById(UUID pageId) throws IOException {
        ObjectNode root = indexJsonService.read(baseDir);
        Path found = findPathByPageId(root, baseDir, pageId.toString());
        if (found == null) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", pageId.toString()));
        }
        return found;
    }

    private Path findPathByPageId(ObjectNode node, Path currentPath, String targetId) throws IOException {
        if (node.has("child_pages") && node.get("child_pages").isArray()) {
            for (JsonNode child : node.get("child_pages")) {
                if (child.isObject() && child.has("id") && targetId.equals(child.get("id").asText())) {
                    String dirName = child.has("dir_name") ? child.get("dir_name").asText() : child.get("title").asText();
                    return currentPath.resolve(dirName);
                }
            }
            for (JsonNode child : node.get("child_pages")) {
                if (child.isObject() && child.has("dir_name")) {
                    String dirName = child.get("dir_name").asText();
                    Path childPath = currentPath.resolve(dirName);
                    Path found = findPathByPageId((ObjectNode) child, childPath, targetId);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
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
                String norm = stripLeadingSlashes(request.getPagePath());
                validatePath(norm);
                Path resolved = baseDir.resolve(norm).normalize();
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


            UUID pageUuid = pageIdFromDir(pageDir);
            linkGraphNodeToPage(pageDir, request.getObjectId(), pageUuid);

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

                            try {
                                ObjectNode childIndex = indexJsonService.read(pageDir);
                                String title = childIndex.has("title") ? childIndex.get("title").asText() : pageDir.getFileName().toString();
                                String contentPath = resolveContentPath(pageDir, title);
                                if (contentPath != null && !contentPath.isBlank()) {
                                    List<String> docLinks = event.getDocumentationFileLinks();
                                    if (docLinks == null) {
                                        docLinks = new ArrayList<>();
                                    }
                                    if (!docLinks.contains(contentPath)) {
                                        docLinks.add(contentPath);
                                    }
                                    event.setDocumentationFileLinks(docLinks);
                                }
                            } catch (Exception ex) {
                                log.warn("Не удалось обновить documentationFileLinks для события {}: {}", event.getId(), ex.getMessage());
                            }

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

            // update persistent mapping between page and graph node/event
            String typeNorm = (type == null || type.isBlank()) ? "EVENT" : type.toUpperCase(Locale.ROOT);
            try {
                docPageIndexService.upsertGraphLink(pageUuid, objectUuid, typeNorm);
            } catch (Exception ex) {
                log.warn("Failed to persist doc_page_graph_link for page {} and object {}: {}", pageUuid, objectUuid, ex.getMessage());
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
        Path parentDir = pageDir.getParent();
        if (parentDir == null) {
            throw new IllegalArgumentException("Корневая страница не поддерживается");
        }
        ObjectNode parentIndex = indexJsonService.read(parentDir);
        if (parentIndex == null) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                    Map.of("0", "Родительский _index.json не найден или повреждён: " + parentDir));
        }
        if (!parentIndex.has("child_pages") || !parentIndex.get("child_pages").isArray()) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                    Map.of("0", "Нет child_pages в _index.json: " + parentDir));
        }

        String dirName = pageDir.getFileName().toString();
        ObjectNode child = findChildByDirName((ArrayNode) parentIndex.get("child_pages"), dirName);
        if (child == null || !child.has("id")) {
            throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND,
                    Map.of("0", "Страница не найдена: " + dirName));
        }
        return UUID.fromString(child.get("id").asText());
    }

    public void linkGraphNodeToPage(Path pageDir, String objectId, UUID pageUuid) throws IOException {
        if (objectId == null || objectId.isBlank()) {
            throw new IllegalArgumentException("objectId не может быть пустым");
        }
        if (pageUuid == null) {
            throw new IllegalArgumentException("pageUuid не может быть null");
        }

        Path linksFile = baseDir.resolve("_page_links.json");
        ObjectNode linksRoot;
        if (Files.exists(linksFile)) {
            linksRoot = (ObjectNode) objectMapper.readTree(linksFile.toFile());
        } else {
            linksRoot = objectMapper.createObjectNode();
        }

        String pageIdStr = pageUuid.toString();
        ArrayNode pageLinks = linksRoot.has(pageIdStr) && linksRoot.get(pageIdStr).isArray()
                ? (ArrayNode) linksRoot.get(pageIdStr)
                : objectMapper.createArrayNode();

        boolean alreadyExists = false;
        for (JsonNode link : pageLinks) {
            if (objectId.equals(link.asText())) {
                alreadyExists = true;
                break;
            }
        }

        if (!alreadyExists) {
            pageLinks.add(objectId);
            linksRoot.set(pageIdStr, pageLinks);
        }

        Files.createDirectories(linksFile.getParent());
        objectMapper.writeValue(linksFile.toFile(), linksRoot);
    }

    public DocumentationTreeResponse getTreeByPath(String pagePath) {
        ensureRepositoryReady();
        synchronizeIndexWithFilesystem();

        if (pagePath == null || pagePath.isBlank()) {
            return new DocumentationTreeResponse(List.of(buildLevel(baseDir)));
        }

        String normalized = stripLeadingSlashes(pagePath);
        if (normalized.contains("..") || !normalized.endsWith(".md")) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", "Path must end with .md"));
        }

        int lastSlash = normalized.lastIndexOf('/');
        if (lastSlash <= 0) {
            throw new InvalidRequestException(AppCodeMessageKey.RESP_INVALID_PATH, Map.of("0", pagePath));
        }

        String logicalPath = normalized.substring(0, lastSlash);
        String[] segments = logicalPath.split("/");

        try {
            ObjectNode current = indexJsonService.read(baseDir);
            Path currentDir = baseDir;
            List<DocumentationTreeLevel> levels = new ArrayList<>();

            levels.add(buildLevel(currentDir));

            for (String segment : segments) {
                JsonNode childPages = current.get("child_pages");
                if (childPages == null || !childPages.isArray()) {
                    throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", pagePath));
                }
                ObjectNode childNode = findChildByDirName((ArrayNode) childPages, segment);
                if (childNode == null) {
                    throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", pagePath));
                }

                currentDir = currentDir.resolve(segment);
                if (!Files.exists(currentDir) || !Files.isDirectory(currentDir)) {
                    throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", "Directory not found: " + currentDir));
                }

                levels.add(buildLevel(currentDir));

                current = childNode;
            }

            return new DocumentationTreeResponse(levels);
        } catch (IOException e) {
            throw new RuntimeException("Ошибка при построении дерева", e);
        }
    }

    public DocumentationTreeLevel getLevel(String levelPath) {
        ensureRepositoryReady();
        synchronizeIndexWithFilesystem();

        Path dir;
        if (levelPath == null || levelPath.isBlank()) {
            dir = baseDir;
        } else {
            String norm = stripLeadingSlashes(levelPath);
            validatePath(norm);
            dir = baseDir.resolve(norm).normalize();
            if (!dir.startsWith(baseDir) || !Files.isDirectory(dir)) {
                throw new PageNotFoundException(AppCodeMessageKey.RESP_PAGE_NOT_FOUND, Map.of("0", levelPath));
            }
        }
        return buildLevel(dir);
    }

    public void synchronizeIndexWithFilesystem() {
        ensureRepositoryReady();
        try {
            log.info("Начинаю синхронизацию _index.json с файловой системой: {}", baseDir);
            ObjectNode root = indexJsonService.read(baseDir);
            synchronizeDirectory(baseDir, root);
            indexJsonService.write(baseDir, root);
            log.info("Синхронизация завершена успешно");
        } catch (IOException e) {
            log.error("Ошибка при синхронизации индекса", e);
            throw new RuntimeException("Не удалось синхронизировать _index.json", e);
        }
    }

    private void synchronizeDirectory(Path currentDir, ObjectNode parentNode) throws IOException {
        List<Path> subDirs = new ArrayList<>();
        try (var stream = Files.list(currentDir)) {
            subDirs = stream
                    .filter(Files::isDirectory)
                    .collect(Collectors.toList());
        }

        for (Path subDir : subDirs) {
            String dirName = subDir.getFileName().toString();
            String title = dirName;

            boolean hasOwnMarkdown = hasDocumentationFile(subDir);

            boolean hasChildPages = false;
            try (var childStream = Files.list(subDir)) {
                hasChildPages = childStream
                        .filter(Files::isDirectory)
                        .anyMatch(this::hasDocumentationFile);
            }

            if (!hasOwnMarkdown && hasChildPages) {
                Path mdPath = subDir.resolve(dirName + ".md");
                if (!Files.exists(mdPath)) {
                    String defaultContent = "# " + dirName + System.lineSeparator();
                    Files.write(mdPath, defaultContent.getBytes(StandardCharsets.UTF_8));
                    log.debug("Создан файл {} для контейнерной директории", mdPath);
                    hasOwnMarkdown = true;
                }
            }

            if (!hasOwnMarkdown) {
                continue;
            }

            String pageId = findOrCreatePageId(parentNode, dirName, title);
            ObjectNode childNode = findChildByDirName((ArrayNode) parentNode.get("child_pages"), dirName);

            if (childNode == null) {
                childNode = indexJsonService.newIndex(pageId, title);
                childNode.put("dir_name", dirName);
                ((ArrayNode) parentNode.get("child_pages")).add(childNode);
            } else {
                // Сохраняем существующий заголовок, если он есть, иначе используем имя директории
                String existingTitle = childNode.has("title") ? childNode.get("title").asText() : title;
                childNode.put("title", existingTitle);
                childNode.put("dir_name", dirName);
                if (!childNode.has("id")) {
                    childNode.put("id", pageId);
                }
            }

            synchronizeDirectory(subDir, childNode);
        }

        boolean hasChildren = parentNode.has("child_pages") &&
                parentNode.get("child_pages").isArray() &&
                parentNode.get("child_pages").size() > 0;
    }


    private boolean hasDocumentationFile(Path dir) {
        try (var files = Files.list(dir)) {
            return files.anyMatch(p -> {
                if (!Files.isRegularFile(p)) return false;
                String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if ("readme.md".equals(name)) return false;
                return name.endsWith(".md") || name.endsWith(".puml") || name.endsWith(".mmd");
            });
        } catch (IOException e) {
            return false;
        }
    }

    private String findOrCreatePageId(ObjectNode parentNode, String dirName, String title) {
        if (parentNode.has("child_pages") && parentNode.get("child_pages").isArray()) {
            for (JsonNode child : parentNode.get("child_pages")) {
                if (child.isObject() &&
                        child.has("dir_name") &&
                        dirName.equals(child.get("dir_name").asText()) &&
                        child.has("id")) {
                    return child.get("id").asText();
                }
            }
        }
        return UUID.randomUUID().toString();
    }

    private DocumentationTreeLevel buildLevel(Path dir) {
        try {
            ObjectNode parentIndex = indexJsonService.read(dir);

            Map<String, ObjectNode> indexedByDirName = new HashMap<>();
            Map<String, ObjectNode> indexedByTitle = new HashMap<>();

            if (parentIndex.has("child_pages") && parentIndex.get("child_pages").isArray()) {
                ArrayNode children = (ArrayNode) parentIndex.get("child_pages");
                for (JsonNode child : children) {
                    if (child.isObject()) {
                        ObjectNode obj = (ObjectNode) child;
                        if (obj.has("dir_name")) {
                            indexedByDirName.put(obj.get("dir_name").asText(), obj);
                        }
                        if (obj.has("title")) {
                            indexedByTitle.put(obj.get("title").asText(), obj);
                        }
                    }
                }
            }

            List<Path> physicalSubDirs = new ArrayList<>();
            try (var stream = Files.list(dir)) {
                physicalSubDirs = stream
                        .filter(Files::isDirectory)
                        .collect(Collectors.toList());
            }

            Set<ObjectNode> allIndexNodes = new HashSet<>();
            if (parentIndex.has("child_pages") && parentIndex.get("child_pages").isArray()) {
                ArrayNode children = (ArrayNode) parentIndex.get("child_pages");
                for (JsonNode child : children) {
                    if (child.isObject()) {
                        allIndexNodes.add((ObjectNode) child);
                    }
                }
            }

            List<DocumentationPageInfo> items = new ArrayList<>();

            Set<String> processedDirNames = new HashSet<>();
            for (Path subDir : physicalSubDirs) {
                String dirName = subDir.getFileName().toString();
                if (!hasDocumentationFile(subDir)) continue;

                ObjectNode childNode = indexedByDirName.get(dirName);
                if (childNode == null) {
                    childNode = indexedByTitle.get(dirName);
                }

                String id = childNode != null && childNode.has("id")
                        ? childNode.get("id").asText()
                        : UUID.nameUUIDFromBytes((dir + "/" + dirName).getBytes(StandardCharsets.UTF_8)).toString();

                String title = (childNode != null && childNode.has("title"))
                        ? childNode.get("title").asText()
                        : dirName;

                int order = (childNode != null && childNode.has("order"))
                        ? childNode.get("order").asInt()
                        : 0;

                String contentPath = resolveContentPath(subDir, title);
                if (contentPath == null || contentPath.isBlank()) continue;

                DocumentationPageInfo item = buildPageInfo(id, title, order, subDir, contentPath, childNode);
                items.add(item);
                processedDirNames.add(dirName);
            }

            for (ObjectNode node : allIndexNodes) {
                String dirName = node.has("dir_name") ? node.get("dir_name").asText() : null;
                String title = node.has("title") ? node.get("title").asText() : dirName;

                if (dirName != null && processedDirNames.contains(dirName)) continue;
                if (title != null && processedDirNames.contains(title)) continue;

                if (title == null || title.isBlank()) continue;

                Path virtualDir = dir.resolve(dirName != null ? dirName : sanitizeName(title));
                String id = node.has("id") ? node.get("id").asText() : UUID.randomUUID().toString();
                int order = node.has("order") ? node.get("order").asInt() : 0;

                String contentPath = resolveContentPath(virtualDir, title);
                if (contentPath == null || contentPath.isBlank()) {
                    continue;
                }

                DocumentationPageInfo item = buildPageInfo(id, title, order, virtualDir, contentPath, node);
                items.add(item);
            }

            items.sort((a, b) -> {
                int c = Integer.compare(a.getOrder(), b.getOrder());
                if (c != 0) return c;
                c = a.getTitle().compareTo(b.getTitle());
                if (c != 0) return c;
                return a.getId().compareTo(b.getId());
            });

            DocumentationTreeLevel level = new DocumentationTreeLevel();
            level.setPages(items);
            String levelPath = baseDir.relativize(dir).toString().replace("\\", "/");
            level.setLevelPath(levelPath.isEmpty() ? "." : levelPath);

            if (!dir.equals(baseDir) && parentIndex.has("id")) {
                level.setParentPageUUID(UUID.fromString(parentIndex.get("id").asText()));
            }

            return level;
        } catch (IOException e) {
            throw new RuntimeException("Ошибка при чтении уровня документации", e);
        }
    }

    private DocumentationPageInfo buildPageInfo(String idStr, String title, int order, Path pageDir, String contentPath, ObjectNode childNode) {
        DocumentationPageInfo item = new DocumentationPageInfo();
        item.setId(UUID.fromString(idStr));
        item.setTitle(title);
        item.setOrder(order);

        boolean hasChildren = false;
        if (childNode != null && childNode.has("child_pages") && childNode.get("child_pages").isArray()) {
            hasChildren = childNode.get("child_pages").size() > 0;
        } else {
            try (var stream = Files.list(pageDir)) {
                hasChildren = stream.anyMatch(p ->
                        Files.isDirectory(p) && hasDocumentationFile(p)
                );
            } catch (IOException ignored) {}
        }
        item.setHasChildren(hasChildren);

        String uiPagePath = normalizeUiRelPath(contentPath);
        item.setPagePath(uiPagePath);
        Path absoluteContentPath = baseDir.resolve(contentPath).normalize();
        item.setAbsolutePath(absoluteContentPath.toString().replace("\\", "/"));

        return item;
    }

    public String resolveContentPath(Path pageDir, String title) {
        if (!Files.exists(pageDir) || !Files.isDirectory(pageDir)) {
            log.debug("Директория не существует: {}", pageDir);
            return null;
        }

        String safeName = sanitizeName(title);
        Path preferred = pageDir.resolve(safeName + ".md");
        if (Files.exists(preferred)) {
            return baseDir.relativize(preferred).toString().replace("\\", "/");
        }

        Path indexMd = pageDir.resolve("index.md");
        if (Files.exists(indexMd)) {
            return baseDir.relativize(indexMd).toString().replace("\\", "/");
        }
        Path readme = pageDir.resolve("README.md");
        if (Files.exists(readme)) {
            return baseDir.relativize(readme).toString().replace("\\", "/");
        }

        List<Path> mds = new ArrayList<>();
        try (var stream = Files.list(pageDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.endsWith(".md") && !n.equals("readme.md");
                    })
                    .forEach(mds::add);
        } catch (IOException e) {
            log.debug("Не удалось прочитать директорию {}: {}", pageDir, e.getMessage());
            return null;
        }

        if (mds.size() == 1) {
            return baseDir.relativize(mds.get(0)).toString().replace("\\", "/");
        }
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
        return null;
    }

    private String normalizeUiRelPath(String rel) {
        if (rel == null) return null;
        String f = rel.replace("\\", "/");
        f = f.replaceAll("^/+", "");
        return "/" + f;
    }

    private String stripLeadingSlashes(String s) {
        if (s == null) return null;
        String f = s.replace("\\", "/");
        return f.replaceAll("^/+", "");
    }

    public ValidateLinksResponse validateLinks() {
        ensureRepositoryReady();

        AtomicInteger total = new AtomicInteger();
        AtomicInteger broken = new AtomicInteger();
        List<ValidateLinksResponseIssuesInner> issues = new ArrayList<>();

        Path linksFile = baseDir.resolve("_page_links.json");

        if (!Files.exists(linksFile)) {
            return new ValidateLinksResponse()
                    .totalLinks(0)
                    .brokenLinks(0)
                    .issues(Collections.emptyList());
        }

        try {
            ObjectNode linksRoot = (ObjectNode) objectMapper.readTree(linksFile.toFile());

            Iterator<Map.Entry<String, JsonNode>> fields = linksRoot.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String pageIdStr = entry.getKey();
                JsonNode linksArray = entry.getValue();

                if (!linksArray.isArray()) {
                    broken.incrementAndGet();
                    issues.add(new ValidateLinksResponseIssuesInner()
                            .pageId(pageIdStr)
                            .objectId(null)
                            .type("INVALID_FORMAT"));
                    continue;
                }

                for (JsonNode linkNode : linksArray) {
                    total.incrementAndGet();

                    if (!linkNode.isTextual()) {
                        broken.incrementAndGet();
                        issues.add(new ValidateLinksResponseIssuesInner()
                                .pageId(pageIdStr)
                                .objectId(linkNode.asText())
                                .type("NOT_STRING"));
                        continue;
                    }

                    String objectId = linkNode.asText();

                    if (objectId == null || objectId.isBlank()) {
                        broken.incrementAndGet();
                        issues.add(new ValidateLinksResponseIssuesInner()
                                .pageId(pageIdStr)
                                .objectId(objectId)
                                .type("EMPTY"));
                        continue;
                    }

                    try {
                        UUID.fromString(objectId);
                    } catch (IllegalArgumentException e) {
                        broken.incrementAndGet();
                        issues.add(new ValidateLinksResponseIssuesInner()
                                .pageId(pageIdStr)
                                .objectId(objectId)
                                .type("INVALID_UUID"));
                    }
                }
            }

        } catch (IOException e) {
            throw new RuntimeException("Не удалось прочитать _page_links.json", e);
        }

        return new ValidateLinksResponse()
                .totalLinks(total.get())
                .brokenLinks(broken.get())
                .issues(issues);
    }

    private ObjectNode findChildByDirName(ArrayNode children, String dirName) {
        for (JsonNode child : children) {
            if (child.isObject() && child.has("dir_name") && dirName.equals(child.get("dir_name").asText())) {
                return (ObjectNode) child;
            }
        }
        return null;
    }

    @Override
    public SearchResultWithTotal searchPagesWithTotal(String query, int page, int size) {
        if (query == null || query.isBlank()) {
            return new SearchResultWithTotal(new ArrayList<>(), 0);
        }

        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNum = Math.max(0, page);
        String normalizedQuery = query.toLowerCase().trim();

        try {
            Path docsBaseDir = getDocsBaseDir();
            if (docsBaseDir == null || !Files.exists(docsBaseDir)) {
                return new SearchResultWithTotal(new ArrayList<>(), 0);
            }

            Path rootIndexPath = docsBaseDir.resolve("_index.json");
            if (!Files.exists(rootIndexPath)) {
                return new SearchResultWithTotal(new ArrayList<>(), 0);
            }

            String rootIndexContent = Files.readString(rootIndexPath, StandardCharsets.UTF_8);
            JsonNode rootNode = objectMapper.readTree(rootIndexContent);

            List<DocumentationSearchResult> allResults = new ArrayList<>();
            searchInLocalNodeByTitle(rootNode, docsBaseDir, "", normalizedQuery, allResults);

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

        } catch (Exception e) {
            log.warn("Ошибка при поиске в локальной документации: {}", e.getMessage(), e);
            return new SearchResultWithTotal(new ArrayList<>(), 0);
        }
    }

    private void searchInLocalNodeByTitle(JsonNode node, Path basePath, String currentPath, String query, List<DocumentationSearchResult> results) {
        if (node == null || !node.has("child_pages") || !node.get("child_pages").isArray()) {
            return;
        }

        for (JsonNode child : node.get("child_pages")) {
            if (!child.isObject()) continue;

            String dirName = null;
            if (child.has("dir_name") && child.get("dir_name").isTextual()) {
                dirName = child.get("dir_name").asText().trim();
            } else if (child.has("slug") && child.get("slug").isTextual()) {
                dirName = child.get("slug").asText().trim();
            }

            if (dirName == null || dirName.isEmpty()) continue;

            // Определяем nextBasePath до использования
            Path nextBasePath = basePath.resolve(dirName);

            String title = child.has("title") && child.get("title").isTextual()
                    ? child.get("title").asText().trim()
                    : dirName;

            // Если заголовок совпадает с именем директории, пробуем извлечь из MD-файла
            if (title.equals(dirName)) {
                String contentPath = resolveContentPath(nextBasePath, dirName);
                if (contentPath != null) {
                    Path mdFilePath = baseDir.resolve(contentPath);
                    if (Files.exists(mdFilePath)) {
                        try {
                            String content = Files.readString(mdFilePath, StandardCharsets.UTF_8);
                            String extractedTitle = extractTitleFromMarkdown(content);
                            if (extractedTitle != null && !extractedTitle.isEmpty()) {
                                title = extractedTitle;
                            }
                        } catch (IOException e) {
                            log.warn("Не удалось прочитать файл для извлечения заголовка: {}", mdFilePath, e);
                        }
                    }
                }
            }

            String normalizedQuery = query.toLowerCase().trim();
            if (title.toLowerCase().contains(normalizedQuery)) {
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
                searchInLocalNodeByTitle(child, nextBasePath, nextPath, query, results);
            }
        }
    }

    @Override
    public byte[] getFileContent(String filePath) {
        if (filePath == null || filePath.trim().isEmpty()) {
            throw new IllegalArgumentException("File path cannot be null or empty");
        }

        // Убираем начальный слэш, если он есть
        String normalizedFilePath = filePath.startsWith("/") ? filePath.substring(1) : filePath;

        // Проверяем, что базовая директория установлена
        if (baseDir == null) {
            throw new IllegalStateException("Base directory is not initialized");
        }

        // Формируем путь к файлу
        Path requestedFile = baseDir.resolve(normalizedFilePath).normalize();

        // Проверяем, что путь не выходит за пределы базовой директории (защита от path traversal)
        if (!requestedFile.startsWith(baseDir)) {
            throw new IllegalArgumentException("Invalid file path: path escapes base directory");
        }

        // Проверяем существование файла
        if (!Files.exists(requestedFile) || Files.isDirectory(requestedFile)) {
            throw new IllegalArgumentException("File does not exist or is a directory: " + requestedFile);
        }

        try {
            // Читаем содержимое файла
            return Files.readAllBytes(requestedFile);
        } catch (IOException e) {
            log.error("Error reading file: {}", e.getMessage(), e);
            throw new RuntimeException("Error reading file: " + e.getMessage(), e);
        }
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
            // По умолчанию используем probeContentType, если файловая система поддерживает
            try {
                Path path = baseDir != null ? baseDir.resolve(fileName) : Paths.get(fileName);
                String detectedType = Files.probeContentType(path);
                return detectedType != null ? detectedType : "application/octet-stream";
            } catch (Exception e) {
                return "application/octet-stream"; // fallback
            }
        }
    }

    private Path getDocsBaseDir() {
        String baseDirPath = System.getProperty("axenapi.docs.baseDir");
        if (baseDirPath != null) {
            return Paths.get(baseDirPath);
        }
        String repoPath = localGitRepositoryService.getRepositoryLocalPath();
        if (repoPath != null) {
            return Paths.get(repoPath);
        }
        return null;
    }
}
