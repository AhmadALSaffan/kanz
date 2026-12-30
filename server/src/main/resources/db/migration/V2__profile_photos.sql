-- One small signed JPEG per person. Goes away with the person.
create table profile_photos (
    user_id    text primary key references users (id) on delete cascade,
    version    text not null,
    image      bytea not null check (length(image) < 1000000),
    signature  text not null,
    updated_at timestamptz not null default now()
);
grant select, insert, update, delete on profile_photos to ${appRole};
