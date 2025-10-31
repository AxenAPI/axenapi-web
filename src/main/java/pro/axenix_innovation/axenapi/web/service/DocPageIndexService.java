package pro.axenix_innovation.axenapi.web.service;

import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.model.LinkedObject;
import pro.axenix_innovation.axenapi.web.repository.DocPageGraphLinkRepository;
import pro.axenix_innovation.axenapi.web.repository.DocPageIndexRepository;
import pro.axenix_innovation.axenapi.web.service.git.LocalGitRepositoryService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocPageIndexService {

    private final DocPageIndexRepository indexRepository;
    private final DocPageGraphLinkRepository linkRepository;
    private final IndexJsonService indexJsonService;
    private final LocalGitRepositoryService localGitRepositoryService;
    private final ApplicationEventPublisher publisher;

    public Optional<Record> resolveByUuid(UUID pageUuid) {
        return indexRepository.findByUuid(pageUuid)
                .map(r -> new Record(r.getPageUuid(), r.getFilePath(), r.getUpdatedAt()));
    }

    public void refreshIndexForPageDir(Path pageDir) {
        String repoPath = localGitRepositoryService.getRepositoryLocalPath();
        if (repoPath == null || repoPath.isBlank()) {
            log.warn("Репозиторий не доступен, пропуск обновления индекса для: {}", pageDir);
            return;
        }
        Path baseDir = Paths.get(repoPath).toAbsolutePath().normalize();
        ObjectNode idx;
        try {
            idx = indexJsonService.read(pageDir);
        } catch (IOException e) {
            log.error("Не удалось прочитать индекс для {}", pageDir, e);
            return;
        }
    }

    public void removeFromIndexByUuid(UUID pageUuid) {
        indexRepository.deleteByUuid(pageUuid);
        linkRepository.deleteByPage(pageUuid);
    }

    public void updateGraphLinks(UUID pageUuid, Collection<LinkedObject> linked) {
        // naive approach: replace all
        linkRepository.deleteByPage(pageUuid);
        if (linked == null) return;
        for (LinkedObject lo : linked) {
            if (lo == null || lo.getId() == null || lo.getType() == null) continue;
            linkRepository.upsert(pageUuid, lo.getId(), lo.getType().getValue());
        }
    }

    public void upsertGraphLink(UUID pageUuid, UUID objectUuid, String type) {
        linkRepository.upsert(pageUuid, objectUuid, type);
    }

    private String resolveContentPath(Path pageDir, String title) {
        String repoPath = localGitRepositoryService.getRepositoryLocalPath();
        if (repoPath == null || repoPath.isBlank()) return null;
        Path baseDir = Paths.get(repoPath).toAbsolutePath().normalize();

        String safeName = sanitizeName(title);
        Path preferred = pageDir.resolve(safeName + ".md");
        try {
            if (Files.exists(preferred)) {
                return baseDir.relativize(preferred).toString().replace("\\", "/");
            }
        } catch (Exception ignored) {}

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
        } catch (Exception ignored) {}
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
            return baseDir.relativize(mds.get(0)).toString().replace("\\", "/");
        }
        return null;
    }

    private String sanitizeName(String name) {
        String s = name == null ? "" : name.trim();
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    // Events
    @EventListener
    public void onPageMoved(PageMovedEvent evt) {
        refreshIndexForPageDir(evt.newPageDir());
    }

    @EventListener
    public void onPageRenamed(PageRenamedEvent evt) {
        refreshIndexForPageDir(evt.newPageDir());
    }

    @EventListener
    public void onPageDeleted(PageDeletedEvent evt) {
        removeFromIndexByUuid(evt.pageUuid());
    }

    // DTO for repository exposure
    public record Record(UUID pageUuid, String filePath, Instant updatedAt) {}

    // Events model
    public record PageMovedEvent(UUID pageUuid, Path oldPageDir, Path newPageDir) {}
    public record PageRenamedEvent(UUID pageUuid, Path oldPageDir, Path newPageDir) {}
    public record PageDeletedEvent(UUID pageUuid, Path pageDir) {}
}
