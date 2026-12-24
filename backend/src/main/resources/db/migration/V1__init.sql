-- Kulvriksha initial schema

create table person (
    id           bigserial primary key,
    first_name   varchar(80)  not null,
    last_name    varchar(80),
    gender       varchar(10)  not null,
    living       boolean,
    birth_date   date,
    death_date   date,
    phone        varchar(20) unique,
    profession   varchar(120),
    education    varchar(200),
    hobbies      varchar(300),
    city         varchar(120),
    bio          text,
    details      jsonb        not null default '{}'::jsonb,
    placeholder  boolean      not null default false,
    created_by   bigint,
    created_at   timestamptz  not null default now(),
    updated_at   timestamptz  not null default now(),
    version      bigint       not null default 0
);
create index idx_person_name on person (lower(first_name), lower(last_name));

create table app_user (
    id            bigserial primary key,
    phone         varchar(20) not null unique,
    role          varchar(20) not null default 'MEMBER',
    person_id     bigint unique references person (id) on delete set null,
    active        boolean     not null default true,
    created_at    timestamptz not null default now(),
    last_login_at timestamptz
);

alter table person add constraint fk_person_created_by foreign key (created_by) references app_user (id) on delete set null;

create table relationship (
    id          bigserial primary key,
    type        varchar(10) not null,
    from_id     bigint      not null references person (id) on delete cascade,
    to_id       bigint      not null references person (id) on delete cascade,
    created_by  bigint references app_user (id) on delete set null,
    created_at  timestamptz not null default now(),
    constraint uq_relationship unique (type, from_id, to_id),
    constraint ck_relationship_self check (from_id <> to_id),
    constraint ck_relationship_type check (type in ('PARENT', 'SPOUSE'))
);
create index idx_rel_from on relationship (from_id);
create index idx_rel_to on relationship (to_id);

create table person_grant (
    id          bigserial primary key,
    person_id   bigint not null references person (id) on delete cascade,
    user_id     bigint not null references app_user (id) on delete cascade,
    granted_by  bigint references app_user (id) on delete set null,
    created_at  timestamptz not null default now(),
    constraint uq_grant unique (person_id, user_id)
);

create table otp_code (
    id          bigserial primary key,
    phone       varchar(20) not null,
    code_hash   varchar(128) not null,
    expires_at  timestamptz not null,
    attempts    int not null default 0,
    consumed    boolean not null default false,
    ip          varchar(64),
    created_at  timestamptz not null default now()
);
create index idx_otp_phone on otp_code (phone, created_at desc);

create table photo (
    id            bigserial primary key,
    person_id     bigint not null references person (id) on delete cascade,
    uploader_id   bigint references app_user (id) on delete set null,
    storage_key   varchar(300) not null,
    content_type  varchar(60)  not null,
    size_bytes    bigint not null,
    caption       varchar(500),
    visibility    varchar(20) not null default 'FAMILY',
    created_at    timestamptz not null default now()
);
create index idx_photo_person on photo (person_id);

create table photo_access (
    photo_id  bigint not null references photo (id) on delete cascade,
    person_id bigint not null references person (id) on delete cascade,
    primary key (photo_id, person_id)
);

create table link_request (
    id                bigserial primary key,
    requester_id      bigint not null references app_user (id) on delete cascade,
    anchor_person_id  bigint not null references person (id) on delete cascade,
    target_person_id  bigint not null references person (id) on delete cascade,
    relation          varchar(10) not null,
    other_parent_id   bigint references person (id) on delete set null,
    status            varchar(10) not null default 'PENDING',
    message           varchar(500),
    created_at        timestamptz not null default now(),
    resolved_by       bigint references app_user (id) on delete set null,
    resolved_at       timestamptz
);
create index idx_link_status on link_request (status);

create table audit_log (
    id           bigserial primary key,
    actor_id     bigint,
    action       varchar(60) not null,
    entity_type  varchar(30),
    entity_id    bigint,
    details      varchar(1000),
    created_at   timestamptz not null default now()
);
create index idx_audit_created on audit_log (created_at desc);
