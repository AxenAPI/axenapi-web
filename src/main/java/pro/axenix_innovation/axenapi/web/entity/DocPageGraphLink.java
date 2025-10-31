package pro.axenix_innovation.axenapi.web.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocPageGraphLink {
    private UUID pageUuid;
    private UUID objectUuid;
    private String objectType;
}
