package pro.axenix_innovation.axenapi.web.api;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.NativeWebRequest;

import java.util.Optional;

@Slf4j
@Validated
@RestController
@RequiredArgsConstructor
public class AxenAPIBrokerController implements BrokersApi{
    @Override
    public Optional<NativeWebRequest> getRequest() {
        return Optional.empty();
    }
}
