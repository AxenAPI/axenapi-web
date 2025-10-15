package pro.axenix_innovation.axenapi.web.service;

import pro.axenix_innovation.axenapi.web.entity.ServiceCode;
import pro.axenix_innovation.axenapi.web.model.EventGraphDTO;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface CodeService {

    byte[] generateCode(EventGraphDTO eventGraph,
                        List<UUID> serviceIds,
                        Map<String, String> brokerUrls);

    ServiceCode save(byte[] zip);

    void clear();

}
