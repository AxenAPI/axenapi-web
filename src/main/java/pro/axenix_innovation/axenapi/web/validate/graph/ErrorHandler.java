package pro.axenix_innovation.axenapi.web.validate.graph;

import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;

import java.util.UUID;

public interface ErrorHandler {

    void handleError(AppCodeMessage errorCode, UUID nodeId, UUID eventId, UUID linkId);

}