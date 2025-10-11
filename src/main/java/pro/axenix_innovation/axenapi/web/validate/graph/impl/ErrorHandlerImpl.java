package pro.axenix_innovation.axenapi.web.validate.graph.impl;

import lombok.Getter;
import lombok.Setter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;
import pro.axenix_innovation.axenapi.web.validate.graph.ErrorHandler;

import java.util.UUID;

@Getter
@Setter
public class ErrorHandlerImpl implements ErrorHandler {

    private AppCodeMessage error;

    @Override
    public void handleError(AppCodeMessage errorCode, UUID nodeId, UUID eventId, UUID linkId) {
        if (this.error == null) {
            this.error = errorCode;
        }
    }

}
