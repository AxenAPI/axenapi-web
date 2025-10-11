create table if not exists specifications
(
    id          varchar(255) default RANDOM_UUID() primary key,
    graph_name  varchar(255),
    spec_file   clob,
    format      varchar(10) default 'json',
    created_at  timestamp default CURRENT_TIMESTAMP
);

create table if not exists markdown_specifications
(
    id            varchar(255) default RANDOM_UUID() primary key,
    graph_name    varchar(255),
    markdown_file clob,
    created_at    timestamp default CURRENT_TIMESTAMP
);

create table if not exists pdf_specifications
(
    id         varchar(255) default RANDOM_UUID() primary key,
    graph_name varchar(255),
    pdf_file   blob,
    created_at timestamp default CURRENT_TIMESTAMP
);

create table if not exists docx_specifications
(
    id         varchar(255) default RANDOM_UUID() primary key,
    graph_name varchar(255),
    docx_file  blob,
    created_at timestamp default CURRENT_TIMESTAMP
);

create table if not exists service_code
(
    id                 varchar(255) default RANDOM_UUID() primary key,
    service_code_file  blob,
    created_at         timestamp default CURRENT_TIMESTAMP
);




