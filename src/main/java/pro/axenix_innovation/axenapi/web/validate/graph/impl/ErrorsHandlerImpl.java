package pro.axenix_innovation.axenapi.web.validate.graph.impl;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import pro.axenix_innovation.axenapi.web.entity.AppCodeMessage;
import pro.axenix_innovation.axenapi.web.model.ErrorDTO;
import pro.axenix_innovation.axenapi.web.service.MessageHelper;
import pro.axenix_innovation.axenapi.web.validate.graph.ErrorHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@RequiredArgsConstructor
public class ErrorsHandlerImpl implements ErrorHandler {

    private List<ErrorDTO> errors = new ArrayList<>();

    @Override
    public void handleError(AppCodeMessage codeMessage, UUID nodeId, UUID eventId, UUID linkId) {
        this.errors.add(ErrorDTO.builder()
                .errorMessage(
                        MessageHelper.getStaticMessage(codeMessage.getEnumItem().getMessageKey(), codeMessage.getArgs())
                )
                .nodeId(nodeId)
                .linkId(linkId)
                .eventId(eventId)
                .build());
    }

}
