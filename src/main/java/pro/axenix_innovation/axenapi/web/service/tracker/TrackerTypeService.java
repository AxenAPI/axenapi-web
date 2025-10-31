package pro.axenix_innovation.axenapi.web.service.tracker;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.entity.TrackerType;
import pro.axenix_innovation.axenapi.web.mapper.TrackerTypeMapper;
import pro.axenix_innovation.axenapi.web.model.TrackerTypeInfo;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrackerTypeService {

    private final TrackerTypeMapper trackerTypeMapper;

    public List<TrackerTypeInfo> getTrackerTypes() {
        return Arrays.stream(TrackerType.values())
                .map(trackerTypeMapper::toModel)
                .collect(Collectors.toList());
    }
}
