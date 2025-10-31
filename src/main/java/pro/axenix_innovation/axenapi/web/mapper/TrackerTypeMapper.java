package pro.axenix_innovation.axenapi.web.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import pro.axenix_innovation.axenapi.web.model.TrackerTypeInfo;

@Mapper(componentModel = "spring")
public interface TrackerTypeMapper {

    @Mapping(target = "displayName", expression = "java(type.name())")
    @Mapping(target = "description", expression = "java(\"Трекер задач: \" + type.name())")
    TrackerTypeInfo toModel(pro.axenix_innovation.axenapi.web.entity.TrackerType type);
}
