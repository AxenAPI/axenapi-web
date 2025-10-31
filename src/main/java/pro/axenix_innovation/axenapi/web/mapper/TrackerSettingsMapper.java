package pro.axenix_innovation.axenapi.web.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import pro.axenix_innovation.axenapi.web.dto.TrackerSettingsDto;

@Mapper(componentModel = "spring")
public interface TrackerSettingsMapper {

    pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto toModel(TrackerSettingsDto dto);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "repositoryId", ignore = true)
    @Mapping(target = "isActive", ignore = true)
    TrackerSettingsDto toDto(pro.axenix_innovation.axenapi.web.model.TrackerSettingsDto model);
}
