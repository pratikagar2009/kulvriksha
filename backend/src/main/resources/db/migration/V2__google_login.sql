-- Google sign-in: members are identified by Google account; relatives are matched to people by email.
alter table person add column email varchar(254) unique;

alter table app_user alter column phone drop not null;
alter table app_user add column email varchar(254) unique;
-- Google's permanent account id. Emails can change hands; this cannot.
alter table app_user add column google_sub varchar(255) unique;
alter table app_user add constraint ck_user_login check (phone is not null or google_sub is not null);
