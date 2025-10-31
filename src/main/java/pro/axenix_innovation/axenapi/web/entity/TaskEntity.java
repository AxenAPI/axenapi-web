package pro.axenix_innovation.axenapi.web.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "tasks")
@Getter
@Setter
public class TaskEntity {
    @Id
    private UUID id;

    @Column(nullable = false)
    private String externalTaskId;

    @Column(nullable = false)
    private String externalProjectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TrackerType trackerType;

    @Column(nullable = false)
    private String title;

    @Column(name = "repository_uuid", nullable = false)
    private String repositoryUuid;

}