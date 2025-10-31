package pro.axenix_innovation.axenapi.web.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import pro.axenix_innovation.axenapi.web.model.DocumentationSearchResult;

import java.util.List;

@Data
@AllArgsConstructor
public class SearchResultWithTotal {
    private List<DocumentationSearchResult> content;
    private long totalElements;
}
