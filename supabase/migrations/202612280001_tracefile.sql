begin;
create schema if not exists tracefile_private;
revoke all on schema tracefile_private from public,anon,authenticated;
create table if not exists tracefile_private.config(
 singleton boolean primary key default true check(singleton),
 admin_email text not null, worker_email text not null
);
create table if not exists tracefile_private.waitlist(
 user_id uuid primary key references auth.users(id) on delete cascade,
 full_name text not null check(length(full_name) between 2 and 100),
 email text not null,
 reason text not null check(length(reason) between 5 and 600),
 dob date not null, attested boolean not null check(attested),
 status text not null default 'pending' check(status in ('pending','approved','rejected')),
 created_at timestamptz not null default now(), decided_at timestamptz
);
create table if not exists tracefile_private.requests(
 user_id uuid references auth.users(id) on delete cascade,
 hour_start timestamptz, count int not null, primary key(user_id,hour_start)
);
alter table tracefile_private.waitlist enable row level security;
alter table tracefile_private.config enable row level security;
alter table tracefile_private.requests enable row level security;
revoke all on all tables in schema tracefile_private from public,anon,authenticated;

create or replace function tracefile_private.verified_email() returns text
language sql stable security definer set search_path=''
as $$
 select lower(email) from auth.users
 where id=auth.uid() and email_confirmed_at is not null and email is not null
 and (banned_until is null or banned_until<now()) and deleted_at is null;
$$;
create or replace function public.tf_access() returns jsonb
language plpgsql stable security definer set search_path=''
as $$
declare
 mail text:=tracefile_private.verified_email();
 cfg tracefile_private.config%rowtype;
 result text;
begin
 select * into cfg from tracefile_private.config where singleton;
 if mail is null then result:='unverified';
 elsif cfg.admin_email is null then result:='unconfigured';
 elsif lower(cfg.admin_email)=mail then result:='admin';
 else
  select status into result from tracefile_private.waitlist where user_id=auth.uid() and email=mail;
  result:=coalesce(result,'apply');
 end if;
 return jsonb_build_object('role',result,'email',mail,'worker',case when result in ('admin','approved') then cfg.worker_email end);
end;
$$;
create or replace function public.tf_apply(full_name text,reason text,dob date,attested boolean) returns void
language plpgsql security definer set search_path=''
as $$
declare mail text:=tracefile_private.verified_email();
begin
 if (public.tf_access()->>'role') is distinct from 'apply' or mail is null then raise exception 'Not eligible'; end if;
 if not (attested is true) or dob is null or dob>(current_date-interval '18 years')::date or dob<date '1900-01-01' then raise exception 'Age and attestation required';end if;
 insert into tracefile_private.waitlist as w(user_id,full_name,email,reason,dob,attested)
 values(auth.uid(),trim(full_name),mail,trim(reason),dob,true)
 on conflict(user_id) do update set full_name=excluded.full_name,email=excluded.email,reason=excluded.reason,dob=excluded.dob,attested=true,status='pending',created_at=now(),decided_at=null where w.email<>excluded.email;
end;
$$;
create or replace function public.tf_applicants() returns jsonb
language plpgsql stable security definer set search_path=''
as $$
begin
 if (public.tf_access()->>'role') is distinct from 'admin' then raise exception 'Admin required'; end if;
 return (select coalesce(jsonb_agg(to_jsonb(a) order by a.created_at),'[]'::jsonb)
 from (select user_id,full_name,email,reason,dob,attested,status,created_at from tracefile_private.waitlist where status='pending' order by created_at limit 100) a);
end;
$$;
create or replace function public.tf_decide(applicant uuid,decision text) returns void
language plpgsql security definer set search_path=''
as $$
begin
 if (public.tf_access()->>'role') is distinct from 'admin' then raise exception 'Admin required'; end if;
 if decision not in ('approved','rejected') or decision is null then raise exception 'Invalid decision';end if;
 update tracefile_private.waitlist w set status=decision,decided_at=now()
 where w.user_id=applicant and w.status='pending' and w.attested and w.dob<=(current_date-interval '18 years')::date
 and exists(select 1 from auth.users u where u.id=w.user_id and lower(u.email)=w.email and u.email_confirmed_at is not null);
 if not found then raise exception 'Applicant no longer pending';end if;
end;
$$;
create or replace function public.tf_budget() returns jsonb
language plpgsql security definer set search_path=''
as $$
declare info jsonb:=public.tf_access(); n integer;
begin
 if coalesce(info->>'role','') not in ('admin','approved') then raise exception 'Approval required';end if;
 insert into tracefile_private.requests as r values(auth.uid(),date_trunc('hour',now()),1)
 on conflict (user_id,hour_start) do update set count=r.count+1 returning count into n;
 if n>30 then raise exception 'Hourly limit';end if;
 delete from tracefile_private.requests where user_id=auth.uid() and hour_start<now()-interval '24 hours';
 return info;
end;
$$;
revoke all on function tracefile_private.verified_email() from public,anon,authenticated;
revoke all on function public.tf_access(),public.tf_apply(text,text,date,boolean),public.tf_applicants(),public.tf_decide(uuid,text),public.tf_budget() from public,anon,authenticated;
grant execute on function public.tf_access(),public.tf_apply(text,text,date,boolean),public.tf_applicants(),public.tf_decide(uuid,text),public.tf_budget() to authenticated;
notify pgrst, 'reload schema';
commit;
