package pro.axenix_innovation.axenapi.web.service.docs.data;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.swagger.v3.oas.models.OpenAPI;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import pro.axenix_innovation.axenapi.web.exception.PageNotFoundException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.DocumentationPageInfo;
import pro.axenix_innovation.axenapi.web.model.NodeDTO;
import pro.axenix_innovation.axenapi.web.service.DocumentationProvider;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.util.openapi.generator.OpenApiGeneratorFacade;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
class DocumentationDataServiceImpl implements DocumentationDataService {

    private final DocumentationProvider documentationProvider;
    private final MessageHelper messageHelper;
    private final OpenApiGeneratorFacade openApiGeneratorFacade;

    private static final String MD_EXTENSION = ".md";

    @Override
    public PreparedDocData prepare(EventGraphFacade eventGraph, Collection<UUID> serviceIds) {
        if (!CollectionUtils.isEmpty(serviceIds)) {
            eventGraph = eventGraph.filterByServices(serviceIds);
        }

        var graphProj = new PreparedDocData.EventGraphProjection(eventGraph);
        var spec = specPrepare(eventGraph);

        // отбираем список сервисов, для каждого из которых заданы связанные http/topic узлы
        var services = eventGraph.getNodes()
            .stream()
            .filter(n -> NodeDTO.TypeEnum.SERVICE.equals(n.getType()))
            .map(n -> new PreparedDocData.ServiceNode(n.getId(), graphProj))
            .toList();

        // собираем данные по документам с отображением по id
        var docsById = services
            .stream()
            .flatMap(s ->
                Stream.concat(
                    Stream.concat(
                        org.apache.commons.collections4.CollectionUtils.emptyIfNull(
                            s.getServiceNode().getDocumentationFileLinks()
                        ).stream(),
                        graphProj.getEvents(s.getServiceNode().getId())
                            .stream()
                            .flatMap(e -> e.getDocumentationFileLinks().stream())
                    ),
                    Stream.concat(
                        s.getEndpoints()
                            .stream()
                            .flatMap(n ->
                                org.apache.commons.collections4.CollectionUtils.emptyIfNull(
                                    n.getDocumentationFileLinks()
                                ).stream()
                            ),
                        s.getTopics()
                            .stream()
                            .flatMap(n ->
                                org.apache.commons.collections4.CollectionUtils.emptyIfNull(
                                    n.getDocumentationFileLinks()
                                ).stream()
                            )
                    )
                )
            )
            .map(path -> {
                try {
                    return buildDocsPathTree(path);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            })
            .flatMap(map -> map.entrySet().stream())
            .collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey,
                Map.Entry::getValue,
                (o, n) -> n
            ));

        // подготавливаем отображение по относительному пути до документа, с ведущим `/`
        var pageMapping = docsById.values().stream()
            .collect(Collectors.toMap(
                p -> "/" + normalizePagePathForTree(p.getPagePath()),
                Function.identity(),
                (o, n) -> o
            ));
        // собираем дерево, повторяя иерархию привязанной документации
        var pathTree = buildPageTree(pageMapping);

        return new PreparedDocData(
            graphProj,
            spec,
            services,
            docsById,
            pageMapping,
            pathTree
        );
    }

    /**
     * Подготавливает спецификации OpenAPI для графа событий.
     *
     * @param eventGraph граф событий
     * @return карта спецификаций OpenAPI по названиям сервисов
     * @throws RuntimeException если возникла ошибка при генерации JSON
     */
    private Map<String, OpenAPI> specPrepare(EventGraphFacade eventGraph) {
        try {
            return openApiGeneratorFacade.getOpenAPISpecifications(eventGraph);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Рекурсивно строит карту страниц документации, начиная с заданного пути.
     *
     * @param path путь к контенту страницы
     * @return карта страниц по их идентификаторам
     * @throws IOException в случае ошибок получения информации о страницах
     */
    private Map<UUID, DocumentationPageInfo> buildDocsPathTree(String path) throws IOException {
        Map<UUID, DocumentationPageInfo> result = new HashMap<>();

        try {
            var page = documentationProvider.getPageInfoByContentPath(path);

            result.put(page.getId(), page);

            if (page.getHasChildren()) {
                var level = documentationProvider.getLevel(toPath(path));

                for (DocumentationPageInfo p : level.getPages()) {
                    result.putAll(buildDocsPathTree(p.getPagePath()));
                }
            }
        } catch (PageNotFoundException pnf) {
            log.warn("Не найдена страница документации: {}", messageHelper.getMessage(pnf));
        }

        return result;
    }

    /**
     * Строит дерево на основе путей страниц. Каждый узел — сегмент пути; лист
     * или промежуточный узел (если страница привязана к каталогу) может содержать данные страницы.
     *
     * @param pageMapping карта страниц по путям
     * @return корневой узел дерева страниц
     */
    private PreparedDocData.PageTreeNode buildPageTree(Map<String, DocumentationPageInfo> pageMapping) {
        if (CollectionUtils.isEmpty(pageMapping)) {
            return new PreparedDocData.PageTreeNode(getRootPathName(), null);
        }

        var rootData = pageMapping.get("/");
        var root = rootData == null
            ? new PreparedDocData.PageTreeNode(getRootPathName(), null)
            : new PreparedDocData.PageTreeNode(rootData.getTitle(), rootData);

        pageMapping.entrySet()
            .stream()
            .filter(e -> !Objects.equals("/", e.getKey()))
            .forEach(e -> {
                String[] segments = e.getKey().split("/");
                PreparedDocData.PageTreeNode curr = root;
                StringBuilder builder = new StringBuilder();

                for (String segment : segments) {
                    if (segment.isBlank()) {
                        continue;
                    }

                    builder.append("/").append(segment);

                    var data = pageMapping.get(builder.toString());
                    curr = curr.getOrCreateChild(segment, data);
                }
            });

        return root;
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
     * Преобразует путь к контенту в путь для иерархии (убирает расширение .md и пустые сегменты).
     *
     * @param path исходный путь
     * @return нормализованный путь
     */
    private String toPath(String path) {
        if (path == null) return null;

        return Arrays.stream(path.split("/"))
            .filter(s -> !StringUtils.isBlank(s))
            .filter(s -> !s.endsWith(MD_EXTENSION))
            .collect(Collectors.joining("/"));
    }

    private String getRootPathName() {
        return documentationProvider.getBaseDir().getFileName().toString();
    }
}
