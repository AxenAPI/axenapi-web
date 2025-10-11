package pro.axenix_innovation.axenapi.web.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;
import pro.axenix_innovation.axenapi.web.model.HttpContentTypeItem;
import pro.axenix_innovation.axenapi.web.service.http.HttpNodeService;

import java.util.List;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
public class AxenAPIHttpController implements HttpApi{

    private final HttpNodeService httpNodeService;

    @Override
    public ResponseEntity<List<HttpContentTypeItem>> availableHttpContentTypesGet() {
        return ResponseEntity.status(HttpStatus.OK)
                .body(httpNodeService.getAvailableContentTypes());
    }
}
