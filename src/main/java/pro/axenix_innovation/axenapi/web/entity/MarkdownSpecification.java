package pro.axenix_innovation.axenapi.web.entity;

import lombok.*;

import java.sql.Clob;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarkdownSpecification {

    private String id;

    private String graphName;

    private Clob markdownFile;

    private Instant createdAt;
}
