package pro.axenix_innovation.axenapi.web.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import pro.axenix_innovation.axenapi.web.entity.GitRepo;
import pro.axenix_innovation.axenapi.web.entity.GitRepoAuthType;
import pro.axenix_innovation.axenapi.web.entity.GitRepoType;
import pro.axenix_innovation.axenapi.web.model.GitRepoDto;

@Mapper(componentModel = "spring")
public interface GitRepoMapper {

    GitRepoType toGitRepoType(GitRepoDto.TypeEnum type);

    GitRepoAuthType toGitRepoAuthType(GitRepoDto.AuthTypeEnum authType);

    @Mapping(target = "type", source = "type")
    GitRepoDto toGitRepoDto(GitRepo entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(source = "enabled", target = "enabled", qualifiedByName = "setDefaultIfNull")
    GitRepo toGitRepo(GitRepoDto dto);

    @Mapping(target = "id", ignore = true)
    @Mapping(source = "enabled", target = "enabled", qualifiedByName = "setDefaultIfNull")
    void fillEntity(GitRepoDto dto, @MappingTarget GitRepo entity);

    @Named("setDefaultIfNull")
    default Boolean setDefaultIfNull(Boolean flg) {
        if (flg == null) {
            return false;
        }
        
        return flg;
    }
}
