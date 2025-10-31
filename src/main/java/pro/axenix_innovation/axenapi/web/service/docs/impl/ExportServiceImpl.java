package pro.axenix_innovation.axenapi.web.service.docs.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.springframework.core.io.FileUrlResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.config.ExportConfig;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessageKey;
import pro.axenix_innovation.axenapi.web.exception.AxenApiException;
import pro.axenix_innovation.axenapi.web.graph.EventGraphFacade;
import pro.axenix_innovation.axenapi.web.model.GenerateDocxPost200Response;
import pro.axenix_innovation.axenapi.web.model.GenerateMarkdownPost200Response;
import pro.axenix_innovation.axenapi.web.model.GeneratePdfPost200Response;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.service.docs.ExportConstants;
import pro.axenix_innovation.axenapi.web.service.docs.ExportService;
import pro.axenix_innovation.axenapi.web.service.docs.docx.DOCXExportGenerator;
import pro.axenix_innovation.axenapi.web.service.docs.md.MDExportGenerator;
import pro.axenix_innovation.axenapi.web.service.docs.pdf.PDFExportGenerator;
import pro.axenix_innovation.axenapi.web.service.git.GitCommandService;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExportServiceImpl implements ExportService {

    public static final String DOWNLOAD_LINK_TEMPLATE = "/download/%s/%s";

    private final ExportConfig exportConfig;
    private final PDFExportGenerator pdfExportGenerator;
    private final DOCXExportGenerator docxExportGenerator;
    private final MDExportGenerator mdExportGenerator;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final GitCommandService gitCommandService;
    private final MessageHelper messageHelper;

    @Override
    public GenerateMarkdownPost200Response generateMd(EventGraphFacade eventGraph, Collection<UUID> serviceIds) {
        logInit(ExportType.markdown);

        try {
            commitIfNeed();
            var taskId = generateTaskId(eventGraph, serviceIds);

            mdExportGenerator.generate(taskId, eventGraph, serviceIds);

            return GenerateMarkdownPost200Response
                .builder()
                .code(0)
                .downloadLinks(
                    Map.of(ExportConstants.DOC_MD, String.format(DOWNLOAD_LINK_TEMPLATE, ExportType.markdown, taskId))
                )
                .build();
        } catch (Exception e) {
            logError(e.getMessage(), e, ExportType.markdown);

            if (e instanceof AxenApiException ex) {
                return GenerateMarkdownPost200Response
                    .builder()
                    .code(ex.getAppCodeMessageKey().getCode())
                    .message(ex.getMessage())
                    .build();
            }

            return GenerateMarkdownPost200Response
                .builder()
                .code(-1)
                .message(messageHelper.getMessage(AppCodeMessageKey.RESP_ERROR_REQUEST))
                .build();
        }
    }

    private static void logError(String msg, Exception e1, ExportType exportType) {
        log.error(
            "При попытке сгенерировать сводную документацию в формате %s, возникла ошибка: %s".formatted(exportType, msg),
            e1
        );
    }

    private static void logInit(ExportType exportType) {
        log.info("Запрос на генерацию сводной документации в {} формате", exportType);
    }

    @Override
    public GenerateDocxPost200Response generateDocx(EventGraphFacade eventGraph, Collection<UUID> serviceIds) {
        logInit(ExportType.docx);

        try {
            commitIfNeed();
            var taskId = generateTaskId(eventGraph, serviceIds);

            docxExportGenerator.generate(taskId, eventGraph, serviceIds);

            return GenerateDocxPost200Response
                .builder()
                .code(0)
                .downloadLinks(
                    Map.of(ExportConstants.DOC_DOCX, String.format(DOWNLOAD_LINK_TEMPLATE, ExportType.docx, taskId))
                )
                .build();
        } catch (Exception e) {
            logError(e.getMessage(), e, ExportType.docx);

            if (e instanceof AxenApiException ex) {
                return GenerateDocxPost200Response
                    .builder()
                    .code(ex.getAppCodeMessageKey().getCode())
                    .message(ex.getMessage())
                    .build();
            }

            return GenerateDocxPost200Response
                .builder()
                .code(-1)
                .message(messageHelper.getMessage(AppCodeMessageKey.RESP_ERROR_REQUEST))
                .build();
        }
    }

    @Override
    public GeneratePdfPost200Response generatePdf(EventGraphFacade eventGraph, Collection<UUID> serviceIds) {
        logInit(ExportType.pdf);

        try {
            commitIfNeed();
            var taskId = generateTaskId(eventGraph, serviceIds);

            pdfExportGenerator.generate(taskId, eventGraph, serviceIds);

            return GeneratePdfPost200Response
                .builder()
                .code(0)
                .downloadLinks(
                    Map.of(ExportConstants.DOC_PDF, String.format(DOWNLOAD_LINK_TEMPLATE, ExportType.pdf, taskId))
                )
                .build();
        } catch (Exception e) {
            logError(e.getMessage(), e, ExportType.pdf);

            if (e instanceof AxenApiException ex) {
                return GeneratePdfPost200Response
                    .builder()
                    .code(ex.getAppCodeMessageKey().getCode())
                    .message(ex.getMessage())
                    .build();
            }

            return GeneratePdfPost200Response
                .builder()
                .code(-1)
                .message(messageHelper.getMessage(AppCodeMessageKey.RESP_ERROR_REQUEST))
                .build();
        }
    }

    @Override
    public Resource export(ExportType exportType, String taskId) {
        if (exportType == null) {
            throw new IllegalArgumentException(messageHelper.getMessage(AppCodeMessageKey.ERROR_EXPORT_TYPE_IS_NULL));
        }

        log.info("Запрос на экспорт сводной документации в формате {}, по задаче {}", exportType, taskId);

        var fileNName = "";

        if (ExportType.docx.equals(exportType)) {
            fileNName = ExportConstants.DOC_DOCX;
        } else if (ExportType.pdf.equals(exportType)) {
            fileNName = ExportConstants.DOC_PDF;
        } else {
            fileNName = ExportConstants.DOC_MD;
        }

        var path = Path.of(exportConfig.getBasePath() + taskId + "/" + fileNName);
        if (!Files.exists(path)) {
            throw new IllegalArgumentException();
        }

        try {
            return new FileUrlResource(path.toUri().toURL());
        } catch (MalformedURLException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Генерирует уникальный детерминированный идентификатор задачи на основе параметров репозитория,
     * выбранных сервисов и состояния графа.
     * Идентификатор остается неизменным при одинаковых входных данных.
     *
     * <p>Пример:
     * <ul>
     *     <li>Вход: фасад графа, список UUID [550e8400-e29b-41d4-a716-446655440000], репозиторий "my-group_my-project", ветка "main", коммит "abc12345"</li>
     *     <li>Результат: "my-group_my-project-abc12345-f3e2d1c0"</li>
     * </ul>
     *
     * @param eventGraph фасад графа событий
     * @param serviceIds коллекция идентификаторов сервисов
     * @return строковый идентификатор задачи (taskId)
     */
    private String generateTaskId(EventGraphFacade eventGraph, Collection<UUID> serviceIds) {
        var joinedServiceIds = serviceIds.stream()
            .map(UUID::toString)
            .sorted()
            .collect(Collectors.joining(","));

        String repoName = getRepositoryName();
        String branch = getCurrentBranch();
        String commitHash = getCommitHash();
        
        // Хешируем состояние графа (объекта eventGraph) через его строковое представление
        String graphState = eventGraph.eventGraph().toString();

        // Собираем все параметры в одну строку для хеширования
        String input = String.format("repo:%s|branch:%s|commit:%s|services:[%s]|graph:%s",
            repoName, branch, commitHash, joinedServiceIds, graphState);

        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            var sb = new StringBuilder();
            for (byte b : hashBytes) {
                sb.append(String.format("%02x", b));
            }
            // Возвращаем формат: repoName-commitHash-shortSha
            // Например: my-repo-a1b2c3d4-e3b0c442
            return repoName + "-" + commitHash + "-" + sb.substring(0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 алгоритм не найден", e);
        }
    }

    /**
     * Извлекает название репозитория из URL удаленного репозитория (origin).
     * Использует путь внутри URL, заменяя разделители на подчеркивания.
     *
     * <p>Пример:
     * <ul>
     *     <li>Вход URL: "https://git.example.com/projects/core-api.git"</li>
     *     <li>Результат: "projects_core-api"</li>
     * </ul>
     *
     * @return название репозитория в формате group_project или имя папки репозитория в качестве фолбэка
     */
    private String getRepositoryName() {
        try {
            var repository = localGitRepositoryService.getClonedLocalGit().getRepository();
            var config = repository.getConfig();
            String url = config.getString("remote", "origin", "url");

            if (url != null) {
                String path;
                try {
                    var uri = new java.net.URI(url);
                    path = uri.getPath();
                    if (path.startsWith("/")) {
                        path = path.substring(1);
                    }
                } catch (Exception e) {
                    log.warn("Failed to parse repository URL: {}", url);
                    path = url;
                }

                if (path.endsWith(".git")) {
                    path = path.substring(0, path.length() - 4);
                }

                // Заменяем слеши на подчеркивания, чтобы получить формат group_project
                return path.replace("/", "_");
            }

            // Фолбэк на имя папки, если URL не найден
            return repository.getDirectory().getParentFile().getName();
        } catch (Exception e) {
            log.error("Ошибка при получении названия репозитория", e);

            throw new RuntimeException("Ошибка при получении названия репозитория", e);
        }
    }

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
            log.error("Ошибка при получении последнего ветки", e);

            throw new RuntimeException("Ошибка при получении последнего ветки", e);
        }
    }

    /**
     * Получает сокращенный хэш последнего коммита текущей ветки.
     *
     * <p>Пример:
     * <ul>
     *     <li>Результат: "7d2b4f1a"</li>
     * </ul>
     *
     * @return 8-символьный хэш коммита
     * @throws RuntimeException если не удалось получить хэш коммита
     */
    private String getCommitHash() {
        try {
            var git = localGitRepositoryService.getClonedLocalGit().getRepository();
            var currBranch = git.getFullBranch();
            Ref ref = git.findRef(currBranch);

            try (RevWalk walk = new RevWalk(git)) {
                RevCommit commit = walk.parseCommit(ref.getObjectId());
                return commit.abbreviate(8).name();
            } catch (Exception e) {
                var msg = "Ошибка при получении последнего коммита ветки '%s'".formatted(currBranch);
                log.error(msg, e);

                throw new RuntimeException(msg, e);
            }

        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Создает коммит, если есть незафиксированные изменения
     */
    private void commitIfNeed() {
        if (gitCommandService.hasChanged()) {
            log.info("Имеются незафиксированные изменения, создаем коммит");
            gitCommandService.createCommit();
        }
    }
}
