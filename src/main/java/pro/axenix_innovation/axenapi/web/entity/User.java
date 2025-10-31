package pro.axenix_innovation.axenapi.web.entity;

import lombok.*;
import lombok.experimental.FieldNameConstants;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldNameConstants
public class User {

    private String id;

    private String email;
}
