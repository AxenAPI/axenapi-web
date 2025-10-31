-- Cache table for mapping documentation page UUID to file path
CREATE TABLE IF NOT EXISTS doc_page_index (
    page_uuid         VARCHAR(36)    NOT NULL PRIMARY KEY,
    file_path         VARCHAR(1024)  NOT NULL,
    updated_at        TIMESTAMP      DEFAULT CURRENT_TIMESTAMP
);

-- Mapping table between documentation pages and graph elements
CREATE TABLE IF NOT EXISTS doc_page_graph_link (
    page_uuid    VARCHAR(36)   NOT NULL,
    object_uuid  VARCHAR(36)   NOT NULL,
    object_type  VARCHAR(64)   NOT NULL,
    PRIMARY KEY (page_uuid, object_uuid, object_type)
);

-- Helpful indexes
CREATE INDEX IF NOT EXISTS idx_doc_page_index_file_path ON doc_page_index(file_path);
CREATE INDEX IF NOT EXISTS idx_doc_page_graph_link_page ON doc_page_graph_link(page_uuid);
CREATE INDEX IF NOT EXISTS idx_doc_page_graph_link_object ON doc_page_graph_link(object_uuid, object_type);
