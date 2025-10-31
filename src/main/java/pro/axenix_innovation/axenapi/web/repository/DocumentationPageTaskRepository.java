package pro.axenix_innovation.axenapi.web.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import pro.axenix_innovation.axenapi.web.entity.DocumentationPageTask;
import pro.axenix_innovation.axenapi.web.entity.DocumentationPageTaskId;

import java.util.List;
import java.util.UUID;

public interface DocumentationPageTaskRepository extends JpaRepository<DocumentationPageTask, DocumentationPageTaskId> {

    @Query("SELECT d.id.taskId FROM DocumentationPageTask d WHERE d.id.pageId = :pageId")
    List<UUID> findTaskIdsByPageId(UUID pageId);

    @Modifying
    @Query("DELETE FROM DocumentationPageTask d WHERE d.id.pageId = :pageId AND d.id.taskId = :taskId")
    void deleteByPageIdAndTaskId(UUID pageId, UUID taskId);

    @Query("SELECT COUNT(d) > 0 FROM DocumentationPageTask d WHERE d.id.pageId = :pageId AND d.id.taskId = :taskId")
    boolean existsByPageIdAndTaskId(UUID pageId, UUID taskId);

    @Query("SELECT d.id.pageId FROM DocumentationPageTask d WHERE d.id.taskId = :taskId")
    List<UUID> findPageIdsByTaskId(UUID taskId);
}