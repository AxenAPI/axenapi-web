package pro.axenix_innovation.axenapi.web.service.http;

import org.springframework.stereotype.Service;
import pro.axenix_innovation.axenapi.web.model.HttpContentTypeEnum;
import pro.axenix_innovation.axenapi.web.model.HttpContentTypeItem;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class HttpNodeServiceImpl implements HttpNodeService {
    /**
     * Список поддерживаемых http типов (content-type)
     */
    public static final Collection<HttpContentTypeEnum> SUPPORTED_CONTENT_TYPES = List.of(
        HttpContentTypeEnum.APPLICATION_JSON,
        HttpContentTypeEnum.MULTIPART_FORM_DATA
    );
    
    @Override
    public List<HttpContentTypeItem> getAvailableContentTypes() {
        return Stream.of(HttpContentTypeEnum.values())
            .map(t -> new HttpContentTypeItem(t, SUPPORTED_CONTENT_TYPES.contains(t)))
            .collect(Collectors.toList());
    }
}
