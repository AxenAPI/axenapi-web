package pro.axenix_innovation.axenapi.web.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
public class ServiceCode {

    private String id;

    private byte[] serviceCodeFile;

    private Instant createdAt;
}
