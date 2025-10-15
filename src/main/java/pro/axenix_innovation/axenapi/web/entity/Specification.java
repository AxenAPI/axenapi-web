package pro.axenix_innovation.axenapi.web.entity;

import lombok.*;

import java.sql.Clob;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Specification {

    private String id;

    private String graphName;

    private Clob specFile;

    private String format;

    private Instant createdAt;
}
