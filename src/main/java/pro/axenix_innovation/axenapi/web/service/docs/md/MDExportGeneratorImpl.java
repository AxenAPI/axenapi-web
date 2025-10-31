package pro.axenix_innovation.axenapi.web.service.docs.md;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.samskivert.mustache.Mustache;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StopWatch;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.DocumentationPageInfo;
import pro.axenix_innovation.axenapi.web.model.EventDTO;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.data.DocumentationDataService;
import pro.axenix_innovation.axenapi.web.service.docs.data.PreparedDocData;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;
import pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiHelper;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
class MDExportGeneratorImpl implements MDExportGenerator {
    private static final int HEADER_LEVEL = 2; // единый уровень заголовков для всех разделов
    private static final String RESOURCES_DIR = "resources";
    private static final String MD_EXTENSION = ".md";
    private static final String INDEX_FILE = "_index.json";
    private static final String APPENDIX_TITLE = "Приложение: Спецификации API";
    private static final String APPENDIX_TOC_TITLE = "Приложения";
    private static final String HTTP_METHODS_TITLE = "HTTP-методы";
    private static final String TOPICS_TITLE = "Топики";
    private static final String MODELS_TITLE = "Модели данных";
    private static final String PAGE_BREAK = """
        <div class="page-break"></div>""";
    private static final String DATE_TIME_PATTERN = "dd.MM.yyyy HH:mm";
    private static final Random RANDOM = new Random();

    private final ObjectMapper objectMapper = new ObjectMapper()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .setSerializationInclusion(JsonInclude.Include.NON_NULL)
        .registerModule(new JavaTimeModule());

    private final DocumentationProvider documentationProvider;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final DocumentationDataService documentationDataService;
    private final ExportConfig exportConfig;

    /**
     * Получает текущую ветку локального Git-репозитория.
     *
     * @return имя текущей ветки
     * @throws RuntimeException если возникла ошибка при получении ветки
     */
    private String getCurrentBranch() {
        try {
            return localGitRepositoryService.getClonedLocalGit().getRepository().getBranch();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Получает дату последнего коммита в текущей ветке.
     *
     * @return отформатированная строка даты и времени последнего коммита или пустая строка в случае ошибки
     * @throws RuntimeException если возникла ошибка при работе с репозиторием
     */
    private String getLastCommitDate() {
        try {
            var git = localGitRepositoryService.getClonedLocalGit().getRepository();
            var currBranch = git.getFullBranch();
            Ref ref = git.findRef(currBranch);

            try (RevWalk walk = new RevWalk(git)) {
                RevCommit commit = walk.parseCommit(ref.getObjectId());
                var lastCommit = commit.getAuthorIdent().getWhen().toInstant();

                return LocalDateTime
                    .ofInstant(lastCommit, ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern(DATE_TIME_PATTERN));
            } catch (Exception e) {
                log.warn("Failed to get last commit time for branch '{}': {}", currBranch, e.getMessage());
            }

            return "";
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Заполняет шаблон титульной страницы данными проекта.
     *
     * @param projectName название проекта
     * @param services    список названий сервисов
     * @param version     версия (ветка)
     * @param updateDate  дата обновления
     * @return заполненная титульная страница в формате Markdown/HTML
     */
    private String fillTitlePage(String projectName, List<String> services, String version, String updateDate) {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(ExportConstants.TITLE_PAGE_TEMPLATE)) {
            if (is == null) {
                throw new IOException("Template not found: " + ExportConstants.TITLE_PAGE_TEMPLATE);
            }

            return Mustache.compiler()
                .compile(new InputStreamReader(is, StandardCharsets.UTF_8))
                .execute(
                    Map.ofEntries(
                        Map.entry("projectName", projectName),
                        Map.entry("services", services),
                        Map.entry("version", version),
                        Map.entry("updateDate", updateDate)
                    )
                );
        } catch (IOException e) {
            log.error("Error filling title page template", e);
            return "";
        }
    }

    @Override
    public String generate(String taskId, EventGraphFacade eventGraph, Collection<UUID> serviceIds) {
        var result = Path.of(exportConfig.getBasePath() + taskId + "/" + ExportConstants.DOC_MD);
        if (Files.exists(result)) {
            log.info(ExportConstants.LOG_EXISTS_TEMPLATE, "Markdown", taskId);
            return result.toAbsolutePath().toString();
        }

        var stopWatch = new StopWatch();

        stopWatch.start("prepare data for doc");
        var preparedData = documentationDataService.prepare(eventGraph, serviceIds);
        stopWatch.stop();

        // подготавливаем карту якорных ссылок (без #) для будущих разделов
        var anchorIds = buildAnchorIdMap(preparedData);

        var title = fillTitlePage(
            "Сводная документация",
            preparedData.services()
                .stream()
                .map(s -> s.getServiceNode().getName())
                .toList(),
            getCurrentBranch(),
            getLastCommitDate()
        );

        stopWatch.start("build headers");
        // собираем оглавление с якорными ссылками на будущие разделы
        var headers = buildDocumentHeader(preparedData, anchorIds);
        stopWatch.stop();

        stopWatch.start("compose md docx");

        try {
            // собираем контент в один файл согласно иерархии с буферизованным чтением
            var path = Path.of(exportConfig.getBasePath() + taskId + "/" + ExportConstants.DOC_MD_TEMP);
            Files.createDirectories(path.getParent());

            try (BufferedWriter writer = Files.newBufferedWriter(path)) {
                writer.write(title);
                writer.newLine();
                writer.write(PAGE_BREAK);
                writer.newLine();

                writer.newLine();
                writer.write("## " + ExportConstants.TOC_TITLE);
                writer.newLine();
                writer.newLine();
                writer.write(headers);
                writer.newLine();
                writer.write(PAGE_BREAK);
                writer.newLine();

                appendNodeContent(preparedData.pageTreeNode(), writer, new ArrayList<>(), path.getParent(), anchorIds);

                appendApplicationSection(preparedData, writer, anchorIds);
            }

            Files.move(path, result);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        stopWatch.stop();

        log.info(stopWatch.prettyPrint(TimeUnit.SECONDS));

        return result.toAbsolutePath().toString();
    }

    /**
     * Строит markdown-заголовок (оглавление) по дереву путей с якорными ссылками.
     *
     * @param data      подготовленные данные документации
     * @param anchorIds карта якорных ссылок
     * @return строка оглавления в формате Markdown
     */
    private String buildDocumentHeader(PreparedDocData data, Map<String, String> anchorIds) {
        StringBuilder sb = new StringBuilder();

        appendNodeLine(data.pageTreeNode(), sb, new ArrayList<>(), 0, anchorIds);
        appendApplicationHeader(data, sb, anchorIds);

        return sb.toString();
    }

    /**
     * Рекурсивно добавляет строку в оглавление для узла дерева страниц.
     *
     * @param node      текущий узел дерева
     * @param sb        StringBuilder для накопления оглавления
     * @param path      текущий путь в дереве
     * @param depth     текущая глубина вложенности
     * @param anchorIds карта якорных ссылок
     */
    private void appendNodeLine(PreparedDocData.PageTreeNode node, StringBuilder sb, List<String> path, int depth, Map<String, String> anchorIds) {
        List<String> newPath = new ArrayList<>(path);

        if (node.getParent() != null) {
            newPath.add(node.getName());
        }

        depth++;

        String anchorId = anchorIds.getOrDefault(pageAnchorKey(newPath), "");
        String anchor = anchorId.isBlank() ? "" : "#" + anchorId;
        sb.append("  ".repeat(depth))
            .append("- [")
            .append(node.getName())
            .append("](")
            .append(anchor)
            .append(")")
            .append(System.lineSeparator());

        for (PreparedDocData.PageTreeNode child : node.getChildren()) {
            appendNodeLine(child, sb, newPath, depth, anchorIds);
        }
    }
    
    /**
     * Добавляет заголовок и подразделы приложения (спецификации API) в оглавление.
     *
     * @param data      подготовленные данные документации
     * @param sb        StringBuilder для накопления оглавления
     * @param anchorIds карта якорных ссылок
     */
    private void appendApplicationHeader(PreparedDocData data, StringBuilder sb, Map<String, String> anchorIds) {
        String appendixAnchorId = resolveAnchorId(
            anchorIds,
            appendixAnchorKey(),
            toAnchorId(APPENDIX_TITLE)
        );
        sb.append("- [")
            .append(APPENDIX_TOC_TITLE)
            .append("](#")
            .append(appendixAnchorId)
            .append(")")
            .append(System.lineSeparator());

        for (PreparedDocData.ServiceNode service : data.services()) {
            String serviceName = service.getServiceNode().getName();
            String serviceUUID = service.getServiceNode().getId().toString();
            String serviceAnchorId = toAnchorId(ExportConstants.ANCHOR_SERVICE_PREFIX + serviceUUID);

            sb.append("  - [")
                .append("Сервис: ")
                .append(serviceName)
                .append("](#")
                .append(serviceAnchorId)
                .append(")")
                .append(System.lineSeparator());

            if (anchorIds.containsKey(appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_HTTP))) {
                appendApplicationHeaderSection(
                    sb,
                    serviceName,
                    serviceAnchorId,
                    HTTP_METHODS_TITLE,
                    ExportConstants.SECTION_HTTP,
                    appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_HTTP),
                    anchorIds
                );
            }
            if (anchorIds.containsKey(appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_TOPICS))) {
                appendApplicationHeaderSection(
                    sb,
                    serviceName,
                    serviceAnchorId,
                    TOPICS_TITLE,
                    ExportConstants.SECTION_TOPICS,
                    appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_TOPICS),
                    anchorIds
                );
            }
            if (anchorIds.containsKey(appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_MODELS))) {
                appendApplicationHeaderSection(
                    sb,
                    serviceName,
                    serviceAnchorId,
                    MODELS_TITLE,
                    ExportConstants.SECTION_MODELS,
                    appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_MODELS),
                    anchorIds
                );
            }
        }
    }

    /**
     * Добавляет строку подраздела приложения (HTTP/Топики/Модели) в оглавление.
     *
     * @param sb          StringBuilder для накопления оглавления
     * @param serviceName название сервиса
     * @param title       заголовок подраздела
     * @param key         ключ для поиска якорной ссылки
     * @param anchorIds   карта якорных ссылок
     */
    private void appendApplicationHeaderSection(StringBuilder sb, String serviceName, String serviceId, String title, String sectionType, String key, Map<String, String> anchorIds) {
        String sectionAnchorId = resolveAnchorId(
            anchorIds,
            key,
            toAnchorId(serviceId + "_" + sectionType)
        );
        sb.append("    - [")
            .append(title)
            .append("](#")
            .append(sectionAnchorId)
            .append(")")
            .append(System.lineSeparator());
    }

    /**
     * Рекурсивно записывает контент страниц в BufferedWriter согласно дереву страниц.
     *
     * @param node       текущий узел дерева
     * @param writer     поток записи
     * @param path       текущий путь в дереве
     * @param outputRoot корневая директория для вывода ресурсов
     * @param anchorIds  карта якорных ссылок
     * @throws IOException в случае ошибок записи или чтения файлов страниц
     */
    private void appendNodeContent(PreparedDocData.PageTreeNode node, BufferedWriter writer, List<String> path, Path outputRoot, Map<String, String> anchorIds) throws IOException {
        List<String> newPath = new ArrayList<>(path);
        if (node.getParent() != null) {
            newPath.add(node.getName());
        }

        String anchorId = anchorIds.getOrDefault(pageAnchorKey(newPath), "");

        writer.newLine();
        writer.write("#".repeat(HEADER_LEVEL));
        writer.write(" ");
        writer.write(node.getName());

        if (!anchorId.isBlank()) {
            writer.write(" ");
            writer.write("<a id=\"");
            writer.write(anchorId);
            writer.write("\" name=\"");
            writer.write(anchorId);
            writer.write("\"></a>");
        }

        writer.newLine();
        writer.newLine();

        if (node.getData() != null && node.getData().getAbsolutePath() != null) {
            Path nodePath = Path.of(node.getData().getAbsolutePath());
            String docDirRel = getDocDirRelativePath(node);
            MarkdownHtmlEscaper escaper = new MarkdownHtmlEscaper();
            
            try (Stream<String> lines = Files.lines(nodePath, StandardCharsets.UTF_8)) {
                lines.forEachOrdered(line -> {
                    try {
                        String rewritten = rewriteRelativeLinks(line, docDirRel);
                        writer.write(escaper.escapeLine(rewritten));
                        writer.newLine();
                    } catch (IOException e) {
                        log.warn("Ошибка записи строки в файл: {}", e.getMessage());
                    }
                });
            } catch (IOException e) {
                log.warn("Не удалось прочитать файл {}: {}", node.getData().getAbsolutePath(), e.getMessage());
            }
            
            copySiblingFiles(node, outputRoot);
        }

        for (PreparedDocData.PageTreeNode child : node.getChildren()) {
            appendNodeContent(child, writer, newPath, outputRoot, anchorIds);
        }
    }

    /**
     * Создает карту якорных ссылок для всех разделов документации.
     *
     * @param data подготовленные данные документации
     * @return карта якорных ссылок (ключ -> ID якоря)
     */
    private Map<String, String> buildAnchorIdMap(PreparedDocData data) {
        Map<String, String> anchorIds = new HashMap<>();
        fillAnchorIdMap(data.pageTreeNode(), new ArrayList<>(), anchorIds);
        fillApplicationAnchorIdMap(data, anchorIds);
        return anchorIds;
    }

    /**
     * Рекурсивно заполняет карту якорных ссылок для страниц документации.
     *
     * @param node      текущий узел дерева страниц
     * @param path      текущий путь в дереве
     * @param anchorIds карта для заполнения
     */
    private void fillAnchorIdMap(PreparedDocData.PageTreeNode node, List<String> path, Map<String, String> anchorIds) {
        List<String> newPath = new ArrayList<>(path);
        if (node.getParent() != null) {
            newPath.add(node.getName());
        }

        String anchorId = stripAnchorPrefix(anchorFor(node, newPath));
        anchorIds.putIfAbsent(pageAnchorKey(newPath), anchorId);

        for (PreparedDocData.PageTreeNode child : node.getChildren()) {
            fillAnchorIdMap(child, newPath, anchorIds);
        }
    }

    /**
     * Заполняет карту якорных ссылок для разделов приложения (спецификации API).
     *
     * @param data      подготовленные данные документации
     * @param anchorIds карта для заполнения
     */
    private void fillApplicationAnchorIdMap(PreparedDocData data, Map<String, String> anchorIds) {
        anchorIds.putIfAbsent(appendixAnchorKey(), toAnchorId(APPENDIX_TITLE));

        for (PreparedDocData.ServiceNode service : data.services()) {
            String serviceName = service.getServiceNode().getName();
            String serviceUUID = service.getServiceNode().getId().toString();
            String serviceAnchorId = toAnchorId(ExportConstants.ANCHOR_SERVICE_PREFIX + serviceUUID);
            OpenAPI openAPI = data.openAPISpecs().get(serviceName);

            anchorIds.putIfAbsent(
                appendixServiceAnchorKey(serviceName),
                serviceAnchorId
            );
            if (hasHttpMethods(service, openAPI)) {
                anchorIds.putIfAbsent(
                    appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_HTTP),
                    toAnchorId(serviceAnchorId + "_" + ExportConstants.SECTION_HTTP)
                );
            }
            if (hasTopics(service)) {
                anchorIds.putIfAbsent(
                    appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_TOPICS),
                    toAnchorId(serviceAnchorId + "_" + ExportConstants.SECTION_TOPICS)
                );
            }
            if (hasDataModels(openAPI)) {
                anchorIds.putIfAbsent(
                    appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_MODELS),
                    toAnchorId(serviceAnchorId + "_" + ExportConstants.SECTION_MODELS)
                );
            }

            if (openAPI == null) {
                continue;
            }

            for (NodeDTO endpoint : service.getEndpoints()) {
                PathItem pathItem = openAPI.getPaths().get(endpoint.getNodeUrl());
                if (pathItem == null) continue;
                Operation op = getOperationByMethod(pathItem, endpoint.getMethodType());
                if (op == null) continue;

                anchorIds.putIfAbsent(endpointAnchorKey(endpoint, op), anchorForEndpoint(endpoint, op));
            }

            for (NodeDTO topic : service.getTopics()) {
                anchorIds.putIfAbsent(topicAnchorKey(topic), toAnchorId(ExportConstants.ANCHOR_TOPIC_PREFIX + topic.getId().toString()));

                for (EventDTO event : data.graphProjection().getEvents(topic.getId())) {
                    anchorIds.putIfAbsent(modelAnchorKey(event.getName()), toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + event.getId().toString()));
                }
            }

            if (openAPI.getComponents() != null && !CollectionUtils.isEmpty(openAPI.getComponents().getSchemas())) {
                for (var entry : openAPI.getComponents().getSchemas().entrySet()) {
                    Schema schema = entry.getValue();
                    String anchorId = null;
                    if (schema.getExtensions() != null && schema.getExtensions().containsKey(OpenApiHelper.EXT_X_AXENAPI_UUID)) {
                        anchorId = toAnchorId(schema.getExtensions().get(OpenApiHelper.EXT_X_AXENAPI_UUID).toString());
                    } else {
                        anchorId = toAnchorId(entry.getKey());
                    }
                    anchorIds.putIfAbsent(modelAnchorKey(entry.getKey()), toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + anchorId));
                }
            }
        }
    }

    /**
     * Формирует ключ для якорной ссылки страницы на основе сегментов пути.
     *
     * @param segments сегменты пути страницы
     * @return строковый ключ
     */
    private String pageAnchorKey(List<String> segments) {
        String key = segments.stream()
            .filter(s -> s != null && !s.isBlank())
            .collect(Collectors.joining("/"));
        return ExportConstants.KEY_PAGE_PREFIX + key;
    }

    /**
     * Формирует ключ для якорной ссылки эндпоинта.
     *
     * @param endpoint узел эндпоинта
     * @param op       OpenAPI операция
     * @return строковый ключ
     */
    private String endpointAnchorKey(NodeDTO endpoint, Operation op) {
        return ExportConstants.KEY_ENDPOINT_PREFIX + endpoint.getMethodType() + " " + renderFullUrl(endpoint, op);
    }

    /**
     * Формирует ключ для якорной ссылки топика.
     *
     * @param topic узел топика
     * @return строковый ключ
     */
    private String topicAnchorKey(NodeDTO topic) {
        return ExportConstants.KEY_TOPIC_PREFIX + topic.getName();
    }

    /**
     * Формирует ключ для якорной ссылки модели данных.
     *
     * @param modelName название модели
     * @return строковый ключ
     */
    private String modelAnchorKey(String modelName) {
        return ExportConstants.KEY_MODEL_PREFIX + modelName;
    }
    
    /**
     * Формирует ключ для якорной ссылки раздела приложения.
     *
     * @return строковый ключ
     */
    private String appendixAnchorKey() {
        return ExportConstants.KEY_APPENDIX_PREFIX;
    }

    /**
     * Формирует ключ для якорной ссылки сервиса в приложении.
     *
     * @param serviceName название сервиса
     * @return строковый ключ
     */
    private String appendixServiceAnchorKey(String serviceName) {
        return ExportConstants.KEY_SERVICE_PREFIX + serviceName;
    }

    /**
     * Формирует ключ для якорной ссылки подраздела сервиса (HTTP/topics/models).
     *
     * @param serviceName название сервиса
     * @param section     название подраздела
     * @return строковый ключ
     */
    private String appendixSectionAnchorKey(String serviceName, String section) {
        return ExportConstants.KEY_SERVICE_PREFIX + serviceName + ":" + section;
    }

    /**
     * Предварительно загружает информацию о страницах документации в кэш.
     *
     * @param data  подготовленные данные документации
     * @param cache карта-кэш для заполнения
     */
    private void primeDocInfoCache(PreparedDocData data, Map<String, DocumentationPageInfo> cache) {
        if (data == null || cache == null) {
            return;
        }
        for (PreparedDocData.ServiceNode service : data.services()) {
            collectDocInfoFromLinks(service.getServiceNode().getDocumentationFileLinks(), cache);
            for (NodeDTO endpoint : service.getEndpoints()) {
                collectDocInfoFromLinks(endpoint.getDocumentationFileLinks(), cache);
            }
            for (NodeDTO topic : service.getTopics()) {
                collectDocInfoFromLinks(topic.getDocumentationFileLinks(), cache);
            }
        }
        Collection<EventDTO> events = data.graphProjection().getGraphFacade().eventGraph().getEvents();
        if (!CollectionUtils.isEmpty(events)) {
            for (EventDTO event : events) {
                collectDocInfoFromLinks(event.getDocumentationFileLinks(), cache);
            }
        }
    }

    /**
     * Собирает информацию о страницах по списку ссылок и сохраняет в кэш.
     *
     * @param docLinks список ссылок на документацию
     * @param cache    карта-кэш
     */
    private void collectDocInfoFromLinks(Collection<String> docLinks, Map<String, DocumentationPageInfo> cache) {
        if (CollectionUtils.isEmpty(docLinks) || cache == null) {
            return;
        }
        for (String link : docLinks) {
            String normalized = normalizeDocLink(link);
            if (normalized.isBlank()) {
                continue;
            }
            if (cache.containsKey(normalized)) {
                continue;
            }
            resolveDocPageInfo(normalized, cache);
        }
    }

    /**
     * Строит карту ссылок на документацию для моделей данных.
     *
     * @param data      подготовленные данные документации
     * @param cache     кэш информации о страницах
     * @param anchorIds карта якорных ссылок
     * @return карта (название модели -> список Markdown-ссылок)
     */
    private Map<String, List<String>> buildModelDocLinks(PreparedDocData data, Map<String, DocumentationPageInfo> cache, Map<String, String> anchorIds) {
        Map<String, LinkedHashSet<String>> acc = new HashMap<>();
        Collection<EventDTO> events = data.graphProjection().getGraphFacade().eventGraph().getEvents();
        if (CollectionUtils.isEmpty(events)) {
            return Map.of();
        }

        for (EventDTO event : events) {
            if (StringUtils.isBlank(event.getName())) {
                continue;
            }
            Collection<String> docLinks = event.getDocumentationFileLinks();
            if (CollectionUtils.isEmpty(docLinks)) {
                continue;
            }
            List<String> markdownLinks = buildDocumentationLinks(docLinks, cache, anchorIds);
            if (!CollectionUtils.isEmpty(markdownLinks)) {
                acc.computeIfAbsent(event.getName(), k -> new LinkedHashSet<>()).addAll(markdownLinks);
            }
        }

        return acc.entrySet().stream()
            .collect(Collectors.toMap(
                Map.Entry::getKey,
                e -> new ArrayList<>(e.getValue())
            ));
    }

    /**
     * Получает информацию о странице документации по нормализованному пути.
     *
     * @param normalizedLink нормализованный путь к контенту
     * @param cache          кэш для сохранения результата
     * @return объект информации о странице или null, если не найдена
     */
    private DocumentationPageInfo resolveDocPageInfo(String normalizedLink, Map<String, DocumentationPageInfo> cache) {
        if (StringUtils.isBlank(normalizedLink)) {
            return null;
        }
        if (cache.containsKey(normalizedLink)) {
            return cache.get(normalizedLink);
        }
        try {
            DocumentationPageInfo info = documentationProvider.getPageInfoByContentPath(normalizedLink);
            cache.put(normalizedLink, info);
            return info;
        } catch (Exception ex) {
            cache.put(normalizedLink, null);
            log.warn("Не удалось получить страницу документации по пути {}: {}", normalizedLink, ex.getMessage());
            return null;
        }
    }

    /**
     * Нормализует путь к файлу документации (убирает лишние префиксы, заменяет разделители).
     *
     * @param path исходный путь
     * @return нормализованный путь
     */
    private String normalizeDocLink(String path) {
        if (path == null) {
            return "";
        }
        String p = path.trim().replace("\\", "/");
        while (p.startsWith("./")) {
            p = p.substring(2);
        }
        return p.replaceAll("^/+", "");
    }

    /**
     * Строит список Markdown-ссылок на страницы документации.
     *
     * @param docLinks  коллекция путей к документации
     * @param cache     кэш информации о страницах
     * @param anchorIds карта якорных ссылок
     * @return список отформатированных ссылок
     */
    private List<String> buildDocumentationLinks(Collection<String> docLinks, Map<String, DocumentationPageInfo> cache, Map<String, String> anchorIds) {
        if (CollectionUtils.isEmpty(docLinks)) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String link : docLinks) {
            String normalized = normalizeDocLink(link);
            if (normalized.isBlank()) {
                continue;
            }
            DocumentationPageInfo info = resolveDocPageInfo(normalized, cache);
            String title = info != null && StringUtils.isNotBlank(info.getTitle()) ? info.getTitle() : normalized;
            String anchorId = resolveDocAnchorId(info, anchorIds);
            if (StringUtils.isBlank(anchorId)) {
                continue;
            }
            result.add("[" + title + "](#" + anchorId + ")");
        }
        return result;
    }

    /**
     * Находит ID якоря для заданной страницы документации.
     *
     * @param info      информация о странице
     * @param anchorIds карта якорных ссылок
     * @return ID якоря или пустая строка
     */
    private String resolveDocAnchorId(DocumentationPageInfo info, Map<String, String> anchorIds) {
        if (info == null || StringUtils.isBlank(info.getPagePath()) || anchorIds == null) {
            return "";
        }
        String normalized = normalizePagePathForTree(info.getPagePath());
        List<String> segments = new ArrayList<>();
        if (normalized != null && !normalized.isBlank()) {
            segments.addAll(Arrays.asList(normalized.split("/")));
        }
        String key = pageAnchorKey(segments);
        return anchorIds.getOrDefault(key, "");
    }

    /**
     * Проверяет наличие HTTP-методов у сервиса.
     *
     * @param service сервис
     * @param openAPI спецификация OpenAPI
     * @return true, если методы есть
     */
    private boolean hasHttpMethods(PreparedDocData.ServiceNode service, OpenAPI openAPI) {
        if (service == null || openAPI == null || openAPI.getPaths() == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(service.getEndpoints());
    }

    /**
     * Проверяет наличие топиков у сервиса.
     *
     * @param service сервис
     * @return true, если топики есть
     */
    private boolean hasTopics(PreparedDocData.ServiceNode service) {
        if (service == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(service.getTopics());
    }

    /**
     * Проверяет наличие моделей данных в спецификации OpenAPI.
     *
     * @param openAPI спецификация OpenAPI
     * @return true, если модели есть
     */
    private boolean hasDataModels(OpenAPI openAPI) {
        if (openAPI == null || openAPI.getComponents() == null) {
            return false;
        }
        return !CollectionUtils.isEmpty(openAPI.getComponents().getSchemas());
    }

    /**
     * Убирает префикс '#' из строки якорной ссылки.
     *
     * @param anchor строка якоря
     * @return ID якоря без префикса
     */
    private String stripAnchorPrefix(String anchor) {
        if (anchor == null) {
            return "";
        }
        return anchor.startsWith("#") ? anchor.substring(1) : anchor;
    }

    /**
     * Возвращает ID якоря из карты или значение по умолчанию.
     *
     * @param anchorIds карта якорных ссылок
     * @param key       ключ
     * @param fallback  значение по умолчанию
     * @return ID якоря
     */
    private String resolveAnchorId(Map<String, String> anchorIds, String key, String fallback) {
        String anchorId = anchorIds == null ? null : anchorIds.get(key);
        return StringUtils.isBlank(anchorId) ? fallback : anchorId;
    }

    /**
     * Копирует сопутствующие файлы (изображения и др.) из директории страницы в выходную директорию.
     *
     * @param node       узел дерева страниц
     * @param outputRoot корневая директория вывода
     */
    private void copySiblingFiles(PreparedDocData.PageTreeNode node, Path outputRoot) {
        if (node.getData() == null || node.getData().getAbsolutePath() == null || outputRoot == null) {
            return;
        }

        Path mdPath = Path.of(node.getData().getAbsolutePath());
        Path srcDir = mdPath.getParent();
        if (srcDir == null) {
            return;
        }

        String mdFileName = mdPath.getFileName().toString();
        String relDir = getDocDirRelativePath(node);
        Path destDir = relDir.isBlank() ? outputRoot : outputRoot.resolve(relDir);

        try {
            try (var stream = Files.list(srcDir)) {
                stream
                    .filter(p -> !Files.isDirectory(p))
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return !INDEX_FILE.equals(name) && !name.equals(mdFileName);
                    })
                    .forEach(p -> {
                        try {
                            Path relativeName = p.getFileName();
                            Path target = destDir.resolve(relativeName);
                            Files.createDirectories(target.getParent());
                            Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                        } catch (IOException e) {
                            log.warn("Не удалось скопировать файл {}: {}", p, e.getMessage());
                        }
                    });
            }
        } catch (IOException e) {
            log.warn("Не удалось скопировать вложенные файлы из {}: {}", srcDir, e.getMessage());
        }
    }

    /**
     * Вычисляет относительный путь к директории ресурсов для узла.
     *
     * @param node узел дерева страниц
     * @return относительный путь
     */
    private String getDocDirRelativePath(PreparedDocData.PageTreeNode node) {
        if (node.getData() == null || node.getData().getPagePath() == null) {
            return "";
        }
        String pagePath = node.getData().getPagePath();
        String normalized = rewriteToResourcesDir(pagePath);

        int lastSlash = normalized.lastIndexOf('/');
        if (lastSlash <= 0) {
            return "";
        }

        return normalized.substring(0, lastSlash);
    }

    /**
     * Добавляет префикс директории ресурсов к пути страницы.
     *
     * @param pagePath путь страницы
     * @return путь с префиксом ресурсов
     */
    private String rewriteToResourcesDir(String pagePath) {
        return RESOURCES_DIR + pagePath;
    }
    
    // Markdown ссылка: ![alt](url) или [text](url)
    private final Pattern pattern = Pattern.compile("(!?\\[[^\\]]*]\\()([^\\s)]+)([^)]*\\))");

    /**
     * Переписывает относительные ссылки в строке Markdown для корректного отображения в общем документе.
     *
     * @param line       исходная строка
     * @param docDirRel  относительный путь директории документа
     * @return строка с переписанными ссылками
     */
    private String rewriteRelativeLinks(String line, String docDirRel) {
        if (line == null || line.isBlank())
            return line == null ? "" : line;

        Matcher m = pattern.matcher(line);
        StringBuilder sb = new StringBuilder();
        
        while (m.find()) {
            String url = m.group(2);
            if (isRelativeResource(url)) {
                String rewritten = buildTargetUrl(url, docDirRel);
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(1) + rewritten + m.group(3)));
            } else {
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
            }
        }
        
        m.appendTail(sb);
        
        return sb.toString();
    }

    /**
     * Проверяет, является ли URL относительным ресурсом (не внешней ссылкой и не якорем).
     *
     * @param url проверяемый URL
     * @return true, если ресурс относительный
     */
    private boolean isRelativeResource(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return !(lower.startsWith("http://")
            || lower.startsWith("https://")
            || lower.startsWith("mailto:")
            || lower.startsWith("tel:")
            || lower.startsWith("#")
            || lower.startsWith("//"));
    }

    /**
     * Строит целевой URL для ресурса с учетом относительного пути.
     *
     * @param url       исходный URL
     * @param docDirRel относительный путь директории документа
     * @return переписанный URL
     */
    private String buildTargetUrl(String url, String docDirRel) {
        String cleaned = url.replace("\\", "/");
        while (cleaned.startsWith("./")) {
            cleaned = cleaned.substring(2);
        }
        String prefix = docDirRel == null || docDirRel.isBlank() ? "." : "./" + docDirRel;
        return prefix + "/" + cleaned;
    }

    /**
     * Экранирует HTML в markdown-строке на основе машины состояний.
     * В обычном тексте HTML экранируется, в кодовых блоках и inline-коде — нет.
     */
    private static class MarkdownHtmlEscaper {
        private enum State {
            NORMAL,
            CODE_BLOCK,
            INLINE_CODE
        }

        private State state = State.NORMAL;

        /**
         * Экранирует HTML-символы в строке, учитывая контекст (код или обычный текст).
         *
         * @param line исходная строка
         * @return экранированная строка
         */
        public String escapeLine(String line) {
            if (line == null) {
                return "";
            }

            if (isFenceLine(line)) {
                toggleCodeBlock();
                return line;
            }

            if (state == State.CODE_BLOCK) {
                return line;
            }

            StringBuilder sb = new StringBuilder(line.length());
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '`') {
                    state = (state == State.INLINE_CODE) ? State.NORMAL : State.INLINE_CODE;
                    sb.append(c);
                    continue;
                }
                if (state == State.INLINE_CODE) {
                    sb.append(c);
                } else {
                    sb.append(escapeHtmlChar(c));
                }
            }
            return sb.toString();
        }

        /**
         * Проверяет, является ли строка началом или концом блока кода (```).
         *
         * @param line проверяемая строка
         * @return true, если это строка-разделитель блока кода
         */
        private boolean isFenceLine(String line) {
            int i = 0;
            while (i < line.length() && Character.isWhitespace(line.charAt(i))) {
                i++;
            }
            return line.startsWith("```", i);
        }

        /**
         * Переключает состояние между обычным текстом и блоком кода.
         */
        private void toggleCodeBlock() {
            state = (state == State.CODE_BLOCK) ? State.NORMAL : State.CODE_BLOCK;
        }

        private static final Map<Character, String> HTML_ESCAPE_MAP = Map.of(
            '<', "&lt;",
            '&', "&amp;",
            '"', "&quot;"
        );

        /**
         * Экранирует один HTML-символ.
         *
         * @param c символ
         * @return экранированная строка или сам символ в виде строки
         */
        private String escapeHtmlChar(char c) {
            return HTML_ESCAPE_MAP.getOrDefault(c, String.valueOf(c));
        }
    }

    /**
     * Генерирует якорную ссылку для узла дерева страниц.
     *
     * @param node     узел дерева
     * @param segments сегменты пути
     * @return строка якоря с префиксом '#'
     */
    private String anchorFor(PreparedDocData.PageTreeNode node, List<String> segments) {
        if (node.getData() != null && node.getData().getId() != null) {
            return "#" + toAnchorId(node.getData().getId().toString());
        }

        String slug = segments.stream()
            .map(this::slugify)
            .filter(s -> !s.isBlank())
            .collect(Collectors.joining("_"));

        if (slug.isBlank()) {
            slug = ExportConstants.SLUG_SECTION_PREFIX + Integer.toHexString(String.join("/", segments).hashCode());
        }

        return "#" + slug;
    }

    private String toAnchorId(String text) {
        return slugify(text);
    }

    /**
     * Преобразует текст в безопасный формат для якорных ссылок (латиница, цифры и подчеркивания).
     *
     * @param text исходный текст
     * @return безопасная строка идентификатора
     */
    private String slugify(String text) {
        if (text == null || text.isBlank()) {
            return "id_" + Integer.toHexString(System.identityHashCode(text));
        }

        // 1. Пробуем сделать простой slug (только латиница и цифры)
        // Удаляем дефисы полностью для экономии места (UUID 36 -> 32)
        String result = text.toLowerCase(Locale.ROOT)
            .replace("-", "")
            .replaceAll("\\s+", "_")
            .replaceAll("[^a-z0-9_]", "");
        result = result.replaceAll("_+", "_").replaceAll("^_+|_+$", "");

        // 2. Если результат слишком длинный для Word (40 симв), используем хэш.
        // Лимит 40 символов. Если префикс (например, "model_") + UUID (32) = 38 символов.
        if (result.isBlank() || result.length() > 40) {
            return "id_" + Integer.toHexString(text.hashCode());
        }

        // Гарантируем, что ID начинается с буквы (требование Word/XML)
        if (Character.isDigit(result.charAt(0))) {
            result = "id_" + result;
        }

        return result;
    }

    /**
     * Нормализует путь страницы для построения дерева (убирает расширение .md и лишние слэши).
     *
     * @param pagePath исходный путь страницы
     * @return нормализованный путь
     */
    private String normalizePagePathForTree(String pagePath) {
        if (pagePath == null) {
            return null;
        }
        String p = pagePath.replace("\\", "/").replaceAll("^/+", "");
        // Если путь заканчивается на .md, считаем, что файл относится к каталогу, и убираем имя файла.
        if (p.endsWith(MD_EXTENSION)) {
            int lastSlash = p.lastIndexOf('/');
            p = lastSlash >= 0 ? p.substring(0, lastSlash) : "";
        }
        return Arrays.stream(p.split("/"))
            .map(String::trim)
            .filter(seg -> !seg.isBlank())
            .collect(Collectors.joining("/"));
    }

    /**
     * Добавляет раздел приложения (спецификации API) в основной документ.
     *
     * @param data      подготовленные данные
     * @param writer    поток записи
     * @param anchorIds карта якорных ссылок
     * @throws IOException в случае ошибок записи
     */
    private void appendApplicationSection(PreparedDocData data, BufferedWriter writer, Map<String, String> anchorIds) throws IOException {
        writer.newLine();
        writer.write(PAGE_BREAK);
        writer.newLine();
        writer.newLine();
        String appendixAnchorId = resolveAnchorId(
            anchorIds,
            appendixAnchorKey(),
            toAnchorId(APPENDIX_TITLE)
        );
        writer.write("# " + APPENDIX_TITLE + " <a id=\"" + appendixAnchorId + "\" name=\"" + appendixAnchorId + "\"></a>");
        writer.newLine();

        // 1. Сбор информации об использовании моделей
        Map<String, Set<String>> modelUsages = new HashMap<>();
        Map<String, DocumentationPageInfo> docInfoCache = new HashMap<>();
        primeDocInfoCache(data, docInfoCache);
        Map<String, List<String>> modelDocLinks = buildModelDocLinks(data, docInfoCache, anchorIds);

        for (PreparedDocData.ServiceNode service : data.services()) {
            String serviceName = service.getServiceNode().getName();
            OpenAPI openAPI = data.openAPISpecs().get(serviceName);
            if (openAPI == null) continue;

            // Сбор из HTTP методов
            for (NodeDTO endpoint : service.getEndpoints()) {
                PathItem pathItem = openAPI.getPaths().get(endpoint.getNodeUrl());
                if (pathItem == null) continue;
                Operation op = getOperationByMethod(pathItem, endpoint.getMethodType());
                if (op == null) continue;

                String endpointAnchorId = resolveAnchorId(
                    anchorIds,
                    endpointAnchorKey(endpoint, op),
                    anchorForEndpoint(endpoint, op)
                );
                String usageLink = String.format("[%s %s](#%s)",
                    endpoint.getMethodType(),
                    renderFullUrl(endpoint, op),
                    endpointAnchorId);

                if (op.getRequestBody() != null && op.getRequestBody().getContent() != null) {
                    for (var content : op.getRequestBody().getContent().values()) {
                        collectModelUsages(content.getSchema(), usageLink, modelUsages);
                    }
                }
                if (op.getResponses() != null) {
                    for (var resp : op.getResponses().values()) {
                        if (resp.getContent() != null) {
                            for (var content : resp.getContent().values()) {
                                collectModelUsages(content.getSchema(), usageLink, modelUsages);
                            }
                        }
                    }
                }
            }

            // Сбор из топиков
            for (NodeDTO topic : service.getTopics()) {
                String topicAnchorId = resolveAnchorId(
                    anchorIds,
                    topicAnchorKey(topic),
                    ExportConstants.ANCHOR_TOPIC_PREFIX + toAnchorId(topic.getName())
                );
                String usageLink = String.format("[Топик: %s](#%s)",
                    topic.getName(),
                    topicAnchorId);

                for (EventDTO event : data.graphProjection().getEvents(topic.getId())) {
                    modelUsages.computeIfAbsent(event.getName(), k -> new HashSet<>()).add(usageLink);
                }
            }
        }

        // 2. Генерация разделов
        for (PreparedDocData.ServiceNode service : data.services()) {
            String serviceName = service.getServiceNode().getName();
            String serviceUUID = service.getServiceNode().getId().toString();
            String serviceAnchorId = toAnchorId(ExportConstants.ANCHOR_SERVICE_PREFIX + serviceUUID);
            OpenAPI openAPI = data.openAPISpecs().get(serviceName);

            writer.newLine();
            writer.write("## Сервис: " + serviceName + " <a id=\"" + serviceAnchorId + "\" name=\"" + serviceAnchorId + "\"></a>");
            writer.newLine();

            if (openAPI != null) {
                appendHttpMethodsSection(service, openAPI, writer, anchorIds, docInfoCache);
                appendTopicsSection(service, data.graphProjection(), writer, anchorIds, docInfoCache);
                appendDataModelsSection(serviceName, serviceUUID, openAPI, modelUsages, modelDocLinks, writer, anchorIds);
            } else {
                writer.write("> Спецификация OpenAPI для данного сервиса не найдена.");
                writer.newLine();
            }
        }
    }

    /**
     * Собирает информацию об использовании моделей данных в эндпоинтах и топиках.
     *
     * @param schema      схема OpenAPI
     * @param usageLink   Markdown-ссылка на место использования
     * @param modelUsages карта для накопления (название модели -> набор ссылок на использование)
     */
    private void collectModelUsages(Schema schema, String usageLink, Map<String, Set<String>> modelUsages) {
        if (schema == null) return;
        if (schema.get$ref() != null) {
            String modelName = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
            modelUsages.computeIfAbsent(modelName, k -> new HashSet<>()).add(usageLink);
        } else if ("array".equals(schema.getType()) && schema.getItems() != null) {
            collectModelUsages(schema.getItems(), usageLink, modelUsages);
        } else if (schema.getProperties() != null) {
            for (Object prop : schema.getProperties().values()) {
                if (prop instanceof Schema) {
                    collectModelUsages((Schema) prop, usageLink, modelUsages);
                }
            }
        }
    }

    /**
     * Генерирует идентификатор якоря для конкретного эндпоинта.
     *
     * @param endpoint узел эндпоинта
     * @param op       операция OpenAPI
     * @return идентификатор якоря
     */
    private String anchorForEndpoint(NodeDTO endpoint, Operation op) {
        return toAnchorId(ExportConstants.ANCHOR_ENDPOINT_PREFIX + endpoint.getId().toString());
    }

    /**
     * Добавляет раздел со списком HTTP-методов сервиса в документ.
     *
     * @param service      узел сервиса
     * @param openAPI      спецификация OpenAPI
     * @param writer       поток записи
     * @param anchorIds    карта якорных ссылок
     * @param docInfoCache кэш информации о страницах документации
     * @throws IOException в случае ошибок записи
     */
    private void appendHttpMethodsSection(PreparedDocData.ServiceNode service, OpenAPI openAPI, BufferedWriter writer, Map<String, String> anchorIds, Map<String, DocumentationPageInfo> docInfoCache) throws IOException {
        Collection<NodeDTO> endpoints = service.getEndpoints();
        if (CollectionUtils.isEmpty(endpoints) || openAPI.getPaths() == null) return;

        String serviceUUID = service.getServiceNode().getId().toString();
        String serviceAnchorId = toAnchorId(ExportConstants.ANCHOR_SERVICE_PREFIX + serviceUUID);
        writer.newLine();
        String httpAnchorId = resolveAnchorId(
            anchorIds,
            appendixSectionAnchorKey(service.getServiceNode().getName(), ExportConstants.SECTION_HTTP),
            toAnchorId(serviceAnchorId + "_" + ExportConstants.SECTION_HTTP)
        );
        writer.write("### " + HTTP_METHODS_TITLE + " <a id=\"" + httpAnchorId + "\" name=\"" + httpAnchorId + "\"></a>");
        writer.newLine();

        writer.write("| Метод | URL | Описание | Request Body | Responses |");
        writer.newLine();
        writer.write("|:---|:---|:---|:---|:---|");
        writer.newLine();

        for (NodeDTO endpoint : endpoints) {
            PathItem pathItem = openAPI.getPaths().get(endpoint.getNodeUrl());
            if (pathItem == null) continue;
            Operation op = getOperationByMethod(pathItem, endpoint.getMethodType());
            if (op == null) continue;

            writer.write("| " + endpoint.getMethodType() + " | " + renderFullUrl(endpoint, op) + " | " +
                    StringUtils.defaultString(op.getSummary(), op.getDescription()) + " | ");
            writer.write(renderRequestBodySummary(op.getRequestBody() != null ? op.getRequestBody().getContent() : null, anchorIds) + " | ");
            writer.write(renderResponsesSummary(op.getResponses(), anchorIds) + " | ");
            writer.newLine();
        }

        for (NodeDTO endpoint : endpoints) {
            PathItem pathItem = openAPI.getPaths().get(endpoint.getNodeUrl());
            if (pathItem == null) continue;
            Operation op = getOperationByMethod(pathItem, endpoint.getMethodType());
            if (op == null) continue;

            writer.newLine();
            String endpointAnchorId = resolveAnchorId(
                anchorIds,
                endpointAnchorKey(endpoint, op),
                anchorForEndpoint(endpoint, op)
            );

            writer.write("#### " + endpoint.getMethodType() + " " + renderFullUrl(endpoint, op) + " <a id=\"" + endpointAnchorId + "\" name=\"" + endpointAnchorId + "\"></a>");
            writer.newLine();
            writer.write("**Описание:** " + StringUtils.defaultString(op.getDescription(), op.getSummary()));
            writer.newLine();
            writer.newLine();
            
            List<String> docLinks = buildDocumentationLinks(endpoint.getDocumentationFileLinks(), docInfoCache, anchorIds);
            if (!CollectionUtils.isEmpty(docLinks)) {
                writer.write("**Ссылки на связанную документацию:**");
                writer.newLine();
                for (String link : docLinks) {
                    writer.write("- " + link);
                    writer.newLine();
                }
                writer.newLine();
            }

            List<Parameter> parameters = collectParameters(pathItem, op);
            writer.write("**Параметры запроса:**");
            writer.newLine();
            writeParametersSection(parameters, writer, anchorIds);
        }
    }

    /**
     * Собирает все параметры (пути и операции) для эндпоинта.
     *
     * @param pathItem объект пути OpenAPI
     * @param op       операция OpenAPI
     * @return список параметров
     */
    private List<Parameter> collectParameters(PathItem pathItem, Operation op) {
        Map<String, Parameter> acc = new LinkedHashMap<>();
        if (pathItem != null && !CollectionUtils.isEmpty(pathItem.getParameters())) {
            for (Parameter parameter : pathItem.getParameters()) {
                if (parameter == null) {
                    continue;
                }
                acc.put(parameterKey(parameter), parameter);
            }
        }
        if (op != null && !CollectionUtils.isEmpty(op.getParameters())) {
            for (Parameter parameter : op.getParameters()) {
                if (parameter == null) {
                    continue;
                }
                acc.put(parameterKey(parameter), parameter);
            }
        }
        return new ArrayList<>(acc.values());
    }

    /**
     * Генерирует уникальный ключ для параметра на основе его имени и расположения.
     *
     * @param parameter параметр
     * @return строковый ключ
     */
    private String parameterKey(Parameter parameter) {
        String name = parameter.getName() == null ? "" : parameter.getName();
        String location = parameter.getIn() == null ? "" : parameter.getIn();
        return location + ":" + name;
    }

    /**
     * Записывает раздел параметров запроса в документ, группируя их по расположению (header, query, path, cookie).
     *
     * @param parameters список параметров
     * @param writer     поток записи
     * @param anchorIds  карта якорных ссылок
     * @throws IOException в случае ошибок записи
     */
    private void writeParametersSection(List<Parameter> parameters, BufferedWriter writer, Map<String, String> anchorIds) throws IOException {
        if (CollectionUtils.isEmpty(parameters)) {
            writer.write(ExportConstants.EMPTY_VALUE);
            writer.newLine();
            return;
        }
        Map<String, List<Parameter>> grouped = parameters.stream()
            .filter(p -> p.getIn() != null)
            .collect(Collectors.groupingBy(
                Parameter::getIn,
                LinkedHashMap::new,
                Collectors.toList()
            ));
        List<String> order = List.of(ExportConstants.PARAM_HEADER, ExportConstants.PARAM_QUERY, ExportConstants.PARAM_PATH, ExportConstants.PARAM_COOKIE);
        for (String location : order) {
            List<Parameter> group = grouped.get(location);

            if (CollectionUtils.isEmpty(group)) {
                continue;
            }

            writer.newLine();
            writer.write("**" + location + ":**");
            writer.newLine();
            writer.newLine();
            writer.write("| Имя | Тип | Обязательный | Описание |");
            writer.newLine();
            writer.write("|:---|:---|:---|:---|");
            writer.newLine();

            for (Parameter parameter : group) {
                String required = isParameterRequired(parameter) ? ExportConstants.YES : ExportConstants.NO;
                String type = renderParameterType(parameter, anchorIds);
                writer.write("| " + parameter.getName() + " | " + type + " | " + required + " | " +
                    StringUtils.defaultString(parameter.getDescription(), ExportConstants.EMPTY_VALUE) + " |");
                writer.newLine();
            }
            writer.newLine();
        }
    }

    /**
     * Проверяет, является ли параметр обязательным.
     *
     * @param parameter параметр
     * @return true, если параметр обязателен
     */
    private boolean isParameterRequired(Parameter parameter) {
        if (parameter == null) {
            return false;
        }
        if (parameter.getRequired() != null) {
            return parameter.getRequired();
        }
        return "path".equals(parameter.getIn());
    }

    /**
     * Формирует строковое представление типа параметра со ссылкой на модель, если применимо.
     *
     * @param parameter параметр
     * @param anchorIds карта якорных ссылок
     * @return строковое представление типа
     */
    private String renderParameterType(Parameter parameter, Map<String, String> anchorIds) {
        if (parameter == null) {
            return ExportConstants.EMPTY_VALUE;
        }
        if (parameter.getSchema() != null) {
            return renderTypeWithLink(parameter.getSchema(), anchorIds);
        }
        if (parameter.getContent() != null && !parameter.getContent().isEmpty()) {
            return renderSchemaSummary(parameter.getContent(), anchorIds);
        }
        return ExportConstants.EMPTY_VALUE;
    }

    /**
     * Добавляет раздел со списком топиков сервиса в документ.
     *
     * @param service         узел сервиса
     * @param graphProjection проекция графа событий
     * @param writer          поток записи
     * @param anchorIds       карта якорных ссылок
     * @param docInfoCache    кэш информации о страницах документации
     * @throws IOException в случае ошибок записи
     */
    private void appendTopicsSection(PreparedDocData.ServiceNode service, PreparedDocData.EventGraphProjection graphProjection, BufferedWriter writer, Map<String, String> anchorIds, Map<String, DocumentationPageInfo> docInfoCache) throws IOException {
        Collection<NodeDTO> topics = service.getTopics();
        if (CollectionUtils.isEmpty(topics)) return;

        String serviceUUID = service.getServiceNode().getId().toString();
        String serviceAnchorId = toAnchorId(ExportConstants.ANCHOR_SERVICE_PREFIX + serviceUUID);
        writer.newLine();
        String topicsAnchorId = resolveAnchorId(
            anchorIds,
            appendixSectionAnchorKey(service.getServiceNode().getName(), ExportConstants.SECTION_TOPICS),
            toAnchorId(serviceAnchorId + "_" + ExportConstants.SECTION_TOPICS)
        );
        writer.write("### " + TOPICS_TITLE + " <a id=\"" + topicsAnchorId + "\" name=\"" + topicsAnchorId + "\"></a>");
        writer.newLine();

        writer.write("| Топик | Брокер | Направление | События | Описание |");
        writer.newLine();
        writer.write("|:---|:---|:---|:---|:---|");
        writer.newLine();

            for (NodeDTO topic : topics) {
                Collection<EventDTO> events = graphProjection.getEvents(topic.getId());
                String eventsList = events.stream()
                .map(e -> {
                    String modelAnchorId = resolveAnchorId(
                        anchorIds,
                        modelAnchorKey(e.getName()),
                        toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + e.getId().toString())
                    );
                    return String.format("[%s](#%s)", e.getName(), modelAnchorId);
                })
                    .collect(Collectors.joining(", "));

                String direction = graphProjection.getLinks(service.getServiceNode().getId()).stream()
                    .filter(l -> Objects.equals(l.getFromId(), topic.getId()) || Objects.equals(l.getToId(), topic.getId()))
                    .findFirst()
                    .map(l -> Objects.equals(l.getToId(), service.getServiceNode().getId()) ? ExportConstants.DIRECTION_IN : ExportConstants.DIRECTION_OUT)
                    .orElse(ExportConstants.EMPTY_VALUE);

            String topicAnchorId = resolveAnchorId(
                anchorIds,
                topicAnchorKey(topic),
                toAnchorId(ExportConstants.ANCHOR_TOPIC_PREFIX + topic.getId().toString())
            );
            writer.write("| [" + topic.getName() + "](#" + topicAnchorId + ") | " + topic.getBrokerType() + " | " + direction + " | " + eventsList + " | " + StringUtils.defaultString(topic.getNodeDescription(), ExportConstants.EMPTY_VALUE) + " |");
            writer.newLine();
        }

        for (NodeDTO topic : topics) {
            writer.newLine();
            String topicAnchorId = resolveAnchorId(
                anchorIds,
                topicAnchorKey(topic),
                toAnchorId(ExportConstants.ANCHOR_TOPIC_PREFIX + topic.getId().toString())
            );
            writer.write("#### Топик: " + topic.getName() + " <a id=\"" + topicAnchorId + "\" name=\"" + topicAnchorId + "\"></a>");
            writer.newLine();

                List<String> docLinks = buildDocumentationLinks(topic.getDocumentationFileLinks(), docInfoCache, anchorIds);
                if (!CollectionUtils.isEmpty(docLinks)) {
                    writer.write("**Ссылки на связанную документацию:**");
                    writer.newLine();
                    for (String link : docLinks) {
                        writer.write("- " + link);
                        writer.newLine();
                    }
                }

                Collection<EventDTO> events = graphProjection.getEvents(topic.getId());
                for (EventDTO event : events) {
                    writer.newLine();
                String modelAnchorId = resolveAnchorId(
                    anchorIds,
                    modelAnchorKey(event.getName()),
                    toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + event.getId().toString())
                );
                    writer.write("**Событие:** [" + event.getName() + "](#" + modelAnchorId + ")");
                    writer.newLine();
                }
            }
    }

    /**
     * Добавляет раздел с моделями данных сервиса в документ.
     *
     * @param serviceName название сервиса
     * @param openAPI     спецификация OpenAPI
     * @param modelUsages карта использования моделей
     * @param modelDocLinks карта ссылок на документацию моделей
     * @param writer      поток записи
     * @param anchorIds   карта якорных ссылок
     * @throws IOException в случае ошибок записи
     */
    private void appendDataModelsSection(String serviceName, String serviceUUID, OpenAPI openAPI, Map<String, Set<String>> modelUsages, Map<String, List<String>> modelDocLinks, BufferedWriter writer, Map<String, String> anchorIds) throws IOException {
        if (openAPI.getComponents() == null || CollectionUtils.isEmpty(openAPI.getComponents().getSchemas())) return;

        String serviceAnchorId = toAnchorId(ExportConstants.ANCHOR_SERVICE_PREFIX + serviceUUID);
        writer.newLine();
        String modelsAnchorId = resolveAnchorId(
            anchorIds,
            appendixSectionAnchorKey(serviceName, ExportConstants.SECTION_MODELS),
            toAnchorId(serviceAnchorId + "_" + ExportConstants.SECTION_MODELS)
        );
        writer.write("### " + MODELS_TITLE + " <a id=\"" + modelsAnchorId + "\" name=\"" + modelsAnchorId + "\"></a>");
        writer.newLine();

        writer.write("| Модель | Описание |");
        writer.newLine();
        writer.write("|:---|:---|");
        writer.newLine();

        for (var entry : openAPI.getComponents().getSchemas().entrySet()) {
            Schema schema = entry.getValue();
            String id = (schema.getExtensions() != null && schema.getExtensions().containsKey(OpenApiHelper.EXT_X_AXENAPI_UUID))
                ? schema.getExtensions().get(OpenApiHelper.EXT_X_AXENAPI_UUID).toString()
                : entry.getKey();

            String modelAnchorId = resolveAnchorId(
                anchorIds,
                modelAnchorKey(entry.getKey()),
                toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + id)
            );
            writer.write("| [" + entry.getKey() + "](#" + modelAnchorId + ") | " + StringUtils.defaultString(entry.getValue().getDescription()) + " |");
            writer.newLine();
        }

        for (var entry : openAPI.getComponents().getSchemas().entrySet()) {
            String modelName = entry.getKey();
            Schema schema = entry.getValue();
            String id = (schema.getExtensions() != null && schema.getExtensions().containsKey(OpenApiHelper.EXT_X_AXENAPI_UUID))
                ? schema.getExtensions().get(OpenApiHelper.EXT_X_AXENAPI_UUID).toString()
                : modelName;

            writer.newLine();
            String modelAnchorId = resolveAnchorId(
                anchorIds,
                modelAnchorKey(modelName),
                toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + id)
            );
            writer.write("#### Модель: " + modelName + " <a id=\"" + modelAnchorId + "\" name=\"" + modelAnchorId + "\"></a>");
            writer.newLine();

            if (entry.getValue().getDescription() != null) {
                writer.write(entry.getValue().getDescription());
                writer.newLine();
            }

            writeSchemaFieldsTable(entry.getValue(), writer, anchorIds);

            Set<String> usages = modelUsages.get(modelName);
            List<String> docLinks = modelDocLinks.get(modelName);

            if (!CollectionUtils.isEmpty(usages) || !CollectionUtils.isEmpty(docLinks)) {
                if (!CollectionUtils.isEmpty(usages)) {
                    writer.newLine();
                    writer.write("**Список мест использования:**");
                    writer.newLine();

                    for (String usage : usages) {
                        writer.write("- " + usage);
                        writer.newLine();
                    }
                }

                if (!CollectionUtils.isEmpty(docLinks)) {
                    writer.newLine();
                    writer.write("**Ссылки на связанную документацию:**");
                    writer.newLine();

                    for (String link : docLinks) {
                        writer.write("- " + link);
                        writer.newLine();
                    }
                }
            }

            writer.newLine();
            writer.write("**JSON Schema:**");
            writer.newLine();
            writer.write("```json\n" + toJson(getSchemaStructure(entry.getValue(), openAPI)) + "\n```");
            writer.newLine();

            writer.newLine();
            writer.write("**Пример данных:**");
            writer.newLine();
            writer.write("```json\n" + toJson(generateExample(entry.getValue(), openAPI)) + "\n```");
            writer.newLine();

        }
    }

    /**
     * Генерирует пример данных для схемы OpenAPI.
     *
     * @param schema  схема
     * @param openAPI спецификация OpenAPI
     * @return объект примера
     */
    private Object generateExample(Schema schema, OpenAPI openAPI) {
        return generateExample(schema, openAPI, new HashSet<>());
    }

    /**
     * Рекурсивно генерирует пример данных для схемы OpenAPI, предотвращая бесконечную рекурсию.
     *
     * @param schema   схема
     * @param openAPI  спецификация OpenAPI
     * @param seenRefs набор уже обработанных ссылок
     * @return объект примера
     */
    private Object generateExample(Schema schema, OpenAPI openAPI, Set<String> seenRefs) {
        if (schema == null) return null;

        if (schema.getExample() != null) return schema.getExample();

        if (schema.get$ref() != null) {
            String refName = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
            if (seenRefs.contains(refName)) return "...";
            if (openAPI != null && openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
                Schema resolved = openAPI.getComponents().getSchemas().get(refName);
                if (resolved != null) {
                    Set<String> newSeen = new HashSet<>(seenRefs);
                    newSeen.add(refName);
                    return generateExample(resolved, openAPI, newSeen);
                }
            }
        }

        String type = schema.getType();
        if (type == null) {
            if (schema.getProperties() != null) type = "object";
            else return "{}";
        }

        switch (type) {
            case "string":
                if ("date-time".equals(schema.getFormat())) return OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
                if ("date".equals(schema.getFormat())) return LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
                if ("uuid".equals(schema.getFormat())) return UUID.randomUUID().toString();
                if (schema.getEnum() != null && !schema.getEnum().isEmpty()) {
                    return schema.getEnum().get(RANDOM.nextInt(schema.getEnum().size()));
                }
                return "string_" + RANDOM.nextInt(1000);
            case "integer":
                return RANDOM.nextInt(100);
            case "number":
                return Math.round(RANDOM.nextDouble() * 100.0 * 100.0) / 100.0;
            case "boolean":
                return RANDOM.nextBoolean();
            case "array":
                if (schema.getItems() != null) {
                    return List.of(generateExample(schema.getItems(), openAPI, seenRefs));
                }
                return List.of();
            case "object":
            default:
                if (schema.getProperties() != null && !schema.getProperties().isEmpty()) {
                    Map<String, Object> example = new LinkedHashMap<>();
                    for (Map.Entry<String, Schema> entry : ((Map<String, Schema>) schema.getProperties()).entrySet()) {
                        example.put(entry.getKey(), generateExample(entry.getValue(), openAPI, seenRefs));
                    }
                    return example;
                }
                return new HashMap<>();
        }
    }

    /**
     * Записывает таблицу полей схемы в документ.
     *
     * @param schema    схема
     * @param writer    поток записи
     * @param anchorIds карта якорных ссылок
     * @throws IOException в случае ошибок записи
     */
    private void writeSchemaFieldsTable(Schema schema, BufferedWriter writer, Map<String, String> anchorIds) throws IOException {
        if (schema == null || schema.getProperties() == null) return;

        writer.newLine();
        writer.write("| Поле | Тип | Обязательность | Правила валидации | Описание |");
        writer.newLine();
        writer.write("|:---|:---|:---|:---|:---|");
        writer.newLine();

        Map<String, Schema> props = schema.getProperties();
        List<String> required = schema.getRequired() != null ? schema.getRequired() : List.of();

        for (var entry : props.entrySet()) {
            String name = entry.getKey();
            Schema prop = entry.getValue();
            String isRequired = required.contains(name) ? ExportConstants.REQUIRED : ExportConstants.OPTIONAL;

            writer.write("| " + name + " | " + renderTypeWithLink(prop, anchorIds) + " | " + isRequired + " | " + renderValidationRules(prop) + " | " + StringUtils.defaultString(prop.getDescription()) + " |");
            writer.newLine();
        }
    }

    /**
     * Формирует полный URL эндпоинта, включая query-параметры.
     *
     * @param endpoint узел эндпоинта
     * @param op       операция OpenAPI
     * @return полный URL
     */
    private String renderFullUrl(NodeDTO endpoint, Operation op) {
        String url = endpoint.getNodeUrl();
        if (op.getParameters() == null) return url;

        List<String> queryParams = op.getParameters().stream()
                .filter(p -> "query".equals(p.getIn()))
                .map(p -> p.getName() + "={" + p.getName() + "}")
                .toList();

        if (!queryParams.isEmpty()) {
            url += "?" + String.join("&", queryParams);
        }

        return url;
    }

    /**
     * Формирует краткое описание схем контента.
     *
     * @param content   контент OpenAPI
     * @param anchorIds карта якорных ссылок
     * @return строковое описание
     */
    private String renderSchemaSummary(Content content, Map<String, String> anchorIds) {
        if (content == null || content.isEmpty()) return ExportConstants.EMPTY_VALUE;
        return content.values().stream()
            .map(MediaType::getSchema)
            .filter(Objects::nonNull)
            .map(schema -> renderTypeWithLink(schema, anchorIds))
            .distinct()
            .collect(Collectors.joining(", "));
    }

    /**
     * Формирует краткое описание тела запроса.
     *
     * @param content   контент тела запроса
     * @param anchorIds карта якорных ссылок
     * @return строковое описание
     */
    private String renderRequestBodySummary(Content content, Map<String, String> anchorIds) {
        if (content == null || content.isEmpty()) {
            return ExportConstants.EMPTY_VALUE;
        }
        return content.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(entry -> entry.getKey() + ": " + renderTypeWithLink(
                entry.getValue() != null ? entry.getValue().getSchema() : null,
                anchorIds
            ))
            .collect(Collectors.joining("<br/>"));
    }

    /**
     * Формирует краткое описание ответов API.
     *
     * @param responses ответы API
     * @param anchorIds карта якорных ссылок
     * @return строковое описание
     */
    private String renderResponsesSummary(ApiResponses responses, Map<String, String> anchorIds) {
        if (responses == null || responses.isEmpty()) {
            return ExportConstants.EMPTY_VALUE;
        }
        return responses.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(entry -> {
                String details = renderResponseContentByMediaType(entry.getValue(), anchorIds);
                if (ExportConstants.EMPTY_VALUE.equals(details)) {
                    return entry.getKey() + ": " + ExportConstants.EMPTY_VALUE;
                }
                return entry.getKey() + ":<br/>&nbsp;&nbsp;" + details;
            })
            .collect(Collectors.joining("<br/>"));
    }

    /**
     * Формирует описание контента ответа по типам медиа.
     *
     * @param response  ответ API
     * @param anchorIds карта якорных ссылок
     * @return строковое описание
     */
    private String renderResponseContentByMediaType(ApiResponse response, Map<String, String> anchorIds) {
        if (response == null || response.getContent() == null || response.getContent().isEmpty()) {
            return ExportConstants.EMPTY_VALUE;
        }
        return response.getContent().entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(entry -> entry.getKey() + ": " + renderTypeWithLink(
                entry.getValue() != null ? entry.getValue().getSchema() : null,
                anchorIds
            ))
            .collect(Collectors.joining("<br/>&nbsp;&nbsp;"));
    }

    /**
     * Формирует строковое представление типа схемы со ссылкой на модель.
     *
     * @param schema    схема
     * @param anchorIds карта якорных ссылок
     * @return строковое представление типа
     */
    private String renderTypeWithLink(Schema schema, Map<String, String> anchorIds) {
        if (schema == null) return ExportConstants.EMPTY_VALUE;
        if (schema.get$ref() != null) {
            String modelName = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);

            // Пытаемся найти ID в самой схеме, если она доступна
            String id = null;
            if (schema.getExtensions() != null && schema.getExtensions().containsKey(OpenApiHelper.EXT_X_AXENAPI_UUID)) {
                id = schema.getExtensions().get(OpenApiHelper.EXT_X_AXENAPI_UUID).toString();
            } else {
                id = modelName;
            }

            String modelAnchorId = resolveAnchorId(
                anchorIds,
                modelAnchorKey(modelName),
                toAnchorId(ExportConstants.ANCHOR_MODEL_PREFIX + id)
            );
            return String.format("[%s](#%s)", modelName, modelAnchorId);
        }
        String type = schema.getType();
        if ("array".equals(type) && schema.getItems() != null) {
            return "array[" + renderTypeWithLink(schema.getItems(), anchorIds) + "]";
        }
        return type != null ? type : "object";
    }

    /**
     * Формирует строковое представление правил валидации для схемы.
     *
     * @param schema схема
     * @return строковое описание правил
     */
    private String renderValidationRules(Schema schema) {
        List<String> rules = new ArrayList<>();
        if (schema.getEnum() != null) rules.add("enum: " + schema.getEnum());
        if (schema.getMinimum() != null) rules.add("minimum: " + schema.getMinimum());
        if (schema.getMaximum() != null) rules.add("maximum: " + schema.getMaximum());
        if (schema.getMinLength() != null) rules.add("minLength: " + schema.getMinLength());
        if (schema.getMaxLength() != null) rules.add("maxLength: " + schema.getMaxLength());
        if (schema.getPattern() != null) rules.add("pattern: " + schema.getPattern());

        return rules.isEmpty() ? ExportConstants.EMPTY_VALUE : String.join("; ", rules);
    }

    /**
     * Проверяет, является ли структура схемы содержательной (не пустой).
     *
     * @param structure объект структуры
     * @return true, если структура содержательна
     */
    private boolean isMeaningfulStructure(Object structure) {
        if (structure == null) return false;
        if (structure instanceof Map<?, ?> map) {
            // Считаем структуру содержательной, если это либо набор свойств объекта,
            // либо массив (есть ключ items), либо есть вложенные свойства.
            return map.containsKey("items") || !map.isEmpty();
        }
        return false;
    }

    /**
     * Получает структуру схемы OpenAPI в виде вложенных карт.
     *
     * @param schema  схема
     * @param openAPI спецификация OpenAPI
     * @return объект структуры
     */
    private Object getSchemaStructure(Schema schema, OpenAPI openAPI) {
        return getSchemaStructure(schema, openAPI, new HashSet<>());
    }

    /**
     * Рекурсивно получает структуру схемы OpenAPI, предотвращая бесконечную рекурсию.
     *
     * @param schema   схема
     * @param openAPI  спецификация OpenAPI
     * @param seenRefs набор уже обработанных ссылок
     * @return объект структуры
     */
    private Object getSchemaStructure(Schema schema, OpenAPI openAPI, Set<String> seenRefs) {
        if (schema == null) return null;

        if (schema.get$ref() != null) {
            String refName = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
            if (seenRefs.contains(refName)) {
                return Map.of("$ref", schema.get$ref());
            }
            if (openAPI != null && openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
                Schema resolved = openAPI.getComponents().getSchemas().get(refName);
                if (resolved != null) {
                    Set<String> newSeen = new HashSet<>(seenRefs);
                    newSeen.add(refName);
                    return getSchemaStructure(resolved, openAPI, newSeen);
                }
            }
        }

        Map<String, Object> structure = new LinkedHashMap<>();
        if (schema.getType() != null) structure.put("type", schema.getType());
        if (schema.getFormat() != null) structure.put("format", schema.getFormat());
        if (schema.getDescription() != null) structure.put("description", schema.getDescription());

        if (schema.getProperties() != null && !schema.getProperties().isEmpty()) {
            Map<String, Object> properties = new LinkedHashMap<>();
            for (Map.Entry<String, Schema> entry : ((Map<String, Schema>) schema.getProperties()).entrySet()) {
                properties.put(entry.getKey(), getSchemaStructure(entry.getValue(), openAPI, seenRefs));
            }
            structure.put("properties", properties);
            // Если это объект, мы можем захотеть вывести только проперти,
            // но для вложенности лучше оставить структуру ясной
            return properties;
        }

        if (schema.getItems() != null) {
            structure.put("items", getSchemaStructure(schema.getItems(), openAPI, seenRefs));
        }

        // Добавляем правила валидации для полноты структуры
        if (schema.getEnum() != null) structure.put("enum", schema.getEnum());
        if (schema.getMinimum() != null) structure.put("minimum", schema.getMinimum());
        if (schema.getMaximum() != null) structure.put("maximum", schema.getMaximum());
        if (schema.getMinLength() != null) structure.put("minLength", schema.getMinLength());
        if (schema.getMaxLength() != null) structure.put("maxLength", schema.getMaxLength());
        if (schema.getPattern() != null) structure.put("pattern", schema.getPattern());
        if (schema.getMinItems() != null) structure.put("minItems", schema.getMinItems());
        if (schema.getMaxItems() != null) structure.put("maxItems", schema.getMaxItems());

        return structure;
    }

    /**
     * Сериализует объект в JSON-строку.
     *
     * @param obj объект
     * @return JSON-строка или сообщение об ошибке
     */
    private String toJson(Object obj) {
        try {
            if (obj == null) return "";
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{ \"error\": \"Could not serialize to JSON\" }";
        }
    }

    /**
     * Возвращает операцию OpenAPI по типу HTTP-метода.
     *
     * @param pathItem   объект пути OpenAPI
     * @param methodType тип метода
     * @return операция OpenAPI
     */
    private Operation getOperationByMethod(PathItem pathItem, NodeDTO.MethodTypeEnum methodType) {
        if (methodType == null) return null;
        return switch (methodType) {
            case GET -> pathItem.getGet();
            case POST -> pathItem.getPost();
            case PUT -> pathItem.getPut();
            case DELETE -> pathItem.getDelete();
            case PATCH -> pathItem.getPatch();
            case HEAD -> pathItem.getHead();
            case OPTIONS -> pathItem.getOptions();
            case TRACE -> pathItem.getTrace();
            default -> null;
        };
    }
}
