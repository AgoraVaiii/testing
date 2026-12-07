create table if not exists clinic_state (
    id smallint primary key check (id = 1),
    payload jsonb not null,
    updated_at timestamptz not null default now()
);
insert into clinic_state (id, payload)
values (1, '{"requests":[],"queue":[],"consultations":[],"medicalRecords":[],"nextRecordId":1,"students":[],"audit":[]}'::jsonb)
on conflict (id) do nothing;
