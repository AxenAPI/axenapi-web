package pro.axenix_innovation.axenapi.web.entity;

import lombok.*;
import lombok.experimental.FieldNameConstants;

@Getter
@Setter
@Builder
@NoArgsConstructor
@FieldNameConstants
@AllArgsConstructor
public class GitRepo {

    private String id;

    private String service;

    private String url;

    private GitRepoAuthType authType;

    private String token;

    private String login;

    private String password;

    private String status;

    private Boolean enabled;

    private GitRepoType type;

    private String localPath;

    private String userId;
}
