package pro.axenix_innovation.axenapi.web.entity;

import lombok.*;

import java.sql.Blob;
import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PdfSpecification {

    private String id;

    private String graphName;

    private Blob pdfFile;

    private Instant createdAt;
}
