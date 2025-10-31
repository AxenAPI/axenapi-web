package pro.axenix_innovation.axenapi.web.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocPageIndex {
    private UUID pageUuid;
    private String filePath;
    private Instant updatedAt;
}
