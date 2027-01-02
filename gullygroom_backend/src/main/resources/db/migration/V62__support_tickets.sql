create table support_tickets (
    id uuid primary key,
    requester bigint not null references users(id),
    requester_role text not null check (requester_role in ('CUSTOMER','OWNER','STAFF')),
    shop_id bigint references shops(id),
    visit_id uuid references gg_visits(id),
    client_request_id uuid not null,
    category text not null check (category in ('ACCOUNT','BOOKING','PAYMENT','SHOP','SAFETY','OTHER')),
    subject varchar(120) not null,
    status text not null check (status in ('OPEN','IN_PROGRESS','WAITING_CUSTOMER','RESOLVED','CLOSED')),
    created_at timestamptz not null default clock_timestamp(),
    updated_at timestamptz not null default clock_timestamp(),
    version bigint not null default 1 check (version > 0),
    unique(requester,client_request_id)
);

create index support_tickets_requester_page_idx on support_tickets(requester,created_at desc,id desc);
create index support_tickets_status_page_idx on support_tickets(status,updated_at desc,id desc);
create index support_tickets_shop_idx on support_tickets(shop_id,created_at desc) where shop_id is not null;

create table support_ticket_messages (
    id bigint generated always as identity primary key,
    ticket uuid not null references support_tickets(id),
    actor bigint not null references users(id),
    actor_role text not null check (actor_role in ('CUSTOMER','OWNER','STAFF','ADMIN')),
    body varchar(5000) not null,
    created_at timestamptz not null default clock_timestamp()
);

create index support_ticket_messages_page_idx on support_ticket_messages(ticket,id);

create table support_ticket_attachments (
    id uuid primary key,
    ticket uuid not null references support_tickets(id),
    uploader bigint not null references users(id),
    storage_provider text not null,
    storage_key text not null unique,
    storage_version bigint not null check (storage_version > 0),
    mime_type text not null check (mime_type in ('application/pdf','image/jpeg')),
    byte_count integer not null check (byte_count between 1 and 5000000),
    scan_state text not null check (scan_state='CLEAN'),
    created_at timestamptz not null default clock_timestamp()
);

create index support_ticket_attachments_ticket_idx on support_ticket_attachments(ticket,created_at,id);

create table support_ticket_events (
    id bigint generated always as identity primary key,
    ticket uuid not null references support_tickets(id),
    actor bigint references users(id),
    action text not null check (action in ('CREATED','STATUS_CHANGED','MESSAGE_ADDED','ATTACHMENT_ADDED')),
    status text not null check (status in ('OPEN','IN_PROGRESS','WAITING_CUSTOMER','RESOLVED','CLOSED')),
    created_at timestamptz not null default clock_timestamp()
);

create index support_ticket_events_page_idx on support_ticket_events(ticket,id);
