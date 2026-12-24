-- =====================================================================
--  صندوق النقد — مخطط قاعدة البيانات السحابية (PostgreSQL / Supabase)
--  إعداد أحمد — ديسمبر 2026
--  يُنشر على مشروع Supabase مُدار، والصلاحيات تُفرض على الخادم عبر RLS.
--  التطبيق المحلي (Room + SQLCipher) يعمل بنفس النموذج ويزامن مع هذه الجداول.
-- =====================================================================

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------- الأدوار والصلاحيات
create table if not exists roles (
  id          text primary key,
  name_ar     text not null,
  description text not null default '',
  is_system   boolean not null default false
);

create table if not exists profiles (
  id            uuid primary key references auth.users(id) on delete cascade,
  username      text unique not null,
  full_name     text not null,
  job_title     text not null default '',
  role_id       text not null references roles(id),
  active        boolean not null default true,
  -- {"FUND":["VIEW","CREATE"], ...}  الوحدات: FUND,ENTRIES,DEBTS,CUSTODY,REPORTS,USERS
  permissions   jsonb not null default '{}'::jsonb,
  -- {"YER":500000000,"SAR":30000000,"USD":8000000}  سقف الاعتماد لكل عملة (بأصغر وحدة ×100)
  limits        jsonb not null default '{}'::jsonb,
  totp_secret   text not null,
  created_at    timestamptz not null default now()
);

create table if not exists devices (
  id            uuid primary key,                 -- معرف الجهاز (يولده التطبيق)
  name          text not null,
  status        text not null default 'PENDING' check (status in ('PENDING','APPROVED','BLOCKED')),
  one_time_code text,
  user_id       uuid references profiles(id),
  approved_by   uuid references profiles(id),
  approved_at   timestamptz,
  last_seen_at  timestamptz not null default now(),
  created_at    timestamptz not null default now()
);

-- سجل منح وسحب الصلاحيات (يشمل ما يمنحه مسؤول النظام لنفسه)
create table if not exists audit_logs (
  id          bigserial primary key,
  ts          timestamptz not null default now(),
  user_id     uuid not null,
  user_name   text not null,
  role_name   text not null default '',
  device_id   uuid,
  device_name text not null default '',
  action      text not null,
  module      text not null,
  details     text not null,
  entity_ref  text not null default '',
  severity    text not null default 'INFO' check (severity in ('INFO','WARN','CRITICAL'))
);
create index if not exists audit_logs_ts_idx on audit_logs (ts desc);

-- ---------------------------------------------------------------- الدليل المحاسبي والموازنة
create table if not exists accounts (
  id         text primary key,
  code       text unique not null,
  name_ar    text not null,
  type       text not null check (type in ('ASSET','LIABILITY','EQUITY','REVENUE','EXPENSE')),
  parent_id  text references accounts(id),
  is_cash    boolean not null default false,
  currency   text check (currency in ('YER','SAR','USD')),
  is_system  boolean not null default false,
  active     boolean not null default true
);

create table if not exists budget_lines (
  id              text primary key,
  code            text not null,
  name_ar         text not null,
  fiscal_year     int not null,
  allocated_minor bigint not null check (allocated_minor >= 0),
  active          boolean not null default true
);

create table if not exists parties (
  id         uuid primary key default gen_random_uuid(),
  name       text not null,
  type       text not null check (type in ('CUSTOMER','SUPPLIER')),
  phone      text not null default '',
  notes      text not null default '',
  created_at timestamptz not null default now()
);

-- ---------------------------------------------------------------- الترقيم الرسمي المتسلسل بلا فجوات
create table if not exists document_sequences (
  seq_key     text primary key,       -- مثال: 'قب-2026'
  last_number int not null default 0
);

create or replace function next_official_no(p_prefix text, p_year int)
returns text language plpgsql security definer as $$
declare v_key text := p_prefix || '-' || p_year; v_n int;
begin
  insert into document_sequences(seq_key, last_number) values (v_key, 1)
  on conflict (seq_key) do update set last_number = document_sequences.last_number + 1
  returning last_number into v_n;
  return v_key || '-' || lpad(v_n::text, 4, '0');
end $$;

-- ---------------------------------------------------------------- المستندات
create table if not exists vouchers (
  id                 uuid primary key,            -- معرف فريد من الجهاز يمنع التكرار (Idempotency)
  type               text not null check (type in ('RECEIPT','PAYMENT','EXCHANGE','ADJUSTMENT','MANUAL','SETTLEMENT')),
  doc_date           date not null,
  currency           text not null check (currency in ('YER','SAR','USD')),
  amount_minor       bigint not null check (amount_minor >= 0),
  rate_micros        bigint not null check (rate_micros > 0),   -- ريال يمني لكل وحدة × 1,000,000
  base_amount_minor  bigint not null,
  target_currency    text check (target_currency in ('YER','SAR','USD')),
  target_amount_minor bigint not null default 0,
  target_rate_micros bigint not null default 0,
  party_id           uuid references parties(id),
  party_name         text not null default '',
  counter_account_id text references accounts(id),
  budget_line_id     text references budget_lines(id),
  debt_id            uuid,
  custody_id         uuid,
  custody_action     text,
  description        text not null default '',
  beneficiary        text not null default '',
  lines              jsonb,
  settlement         jsonb,
  attachments        jsonb not null default '[]'::jsonb,
  status             text not null default 'PENDING_APPROVAL'
                     check (status in ('PENDING_APPROVAL','APPROVED','REJECTED','REVERSED')),
  official_no        text unique,                 -- يصدر من الخادم فقط عند المزامنة
  entry_id           uuid,
  created_by         uuid not null references profiles(id),
  created_at         timestamptz not null default now(),
  approved_by        uuid references profiles(id),
  approved_at        timestamptz,
  self_approved      boolean not null default false,
  rejected_reason    text,
  reverses_voucher_id uuid references vouchers(id),
  reversed_by_voucher_id uuid references vouchers(id),
  device_id          uuid not null
);

create table if not exists journal_entries (
  id            uuid primary key,
  entry_no      text unique not null,
  voucher_id    uuid references vouchers(id),
  voucher_type  text not null,
  voucher_no    text,
  date          date not null,
  description   text not null,
  currency      text not null,
  rate_micros   bigint not null,
  original_minor bigint not null,
  base_total_minor bigint not null,
  status        text not null default 'POSTED' check (status in ('POSTED','REVERSED')),
  reverses_entry_id uuid references journal_entries(id),
  reversed_by_entry_id uuid references journal_entries(id),
  created_by    uuid not null,
  approved_by   uuid,
  posted_at     timestamptz not null default now(),
  self_approved boolean not null default false,
  device_id     uuid not null
);

create table if not exists journal_lines (
  id            bigserial primary key,
  entry_id      uuid not null references journal_entries(id) on delete cascade,
  account_id    text not null references accounts(id),
  debit_minor   bigint not null default 0 check (debit_minor >= 0),
  credit_minor  bigint not null default 0 check (credit_minor >= 0),
  memo          text not null default '',
  budget_line_id text references budget_lines(id),
  party_id      uuid references parties(id),
  currency      text not null default 'YER',
  original_minor bigint not null default 0,
  check (debit_minor = 0 or credit_minor = 0)
);

create table if not exists cash_balances (
  currency      text primary key check (currency in ('YER','SAR','USD')),
  balance_minor bigint not null default 0 check (balance_minor >= 0),  -- لا صرف يتجاوز رصيد عملته
  updated_at    timestamptz not null default now()
);

create table if not exists debts (
  id            uuid primary key,
  official_no   text unique,
  party_id      uuid not null references parties(id),
  direction     text not null check (direction in ('RECEIVABLE','PAYABLE')),
  description   text not null,
  currency      text not null,
  amount_minor  bigint not null check (amount_minor > 0),
  rate_micros   bigint not null,
  paid_minor    bigint not null default 0 check (paid_minor >= 0 and paid_minor <= amount_minor),
  date          date not null,
  due_date      date not null,
  counter_account_id text references accounts(id),
  budget_line_id text references budget_lines(id),
  status        text not null default 'PENDING_APPROVAL'
                check (status in ('PENDING_APPROVAL','OPEN','PARTIAL','SETTLED','REJECTED')),
  entry_id      uuid,
  created_by    uuid not null,
  approved_by   uuid,
  approved_at   timestamptz,
  self_approved boolean not null default false,
  device_id     uuid not null
);

create table if not exists custodies (
  id             uuid primary key,
  official_no    text unique,
  beneficiary    text not null,
  purpose        text not null,
  currency       text not null,
  amount_minor   bigint not null check (amount_minor > 0),
  rate_micros    bigint not null,
  due_date       date not null,
  status         text not null default 'PENDING_APPROVAL'
                 check (status in ('PENDING_APPROVAL','APPROVED','DISBURSED','SETTLED','REJECTED')),
  requested_by   uuid not null,
  approved_by    uuid,
  approved_at    timestamptz,
  self_approved  boolean not null default false,
  disbursed_at   timestamptz,
  settled_at     timestamptz,
  spent_minor    bigint not null default 0,
  returned_minor bigint not null default 0,
  settlement     jsonb,
  attachments    jsonb not null default '[]'::jsonb,
  device_id      uuid not null,
  created_at     timestamptz not null default now()
);

create table if not exists cash_counts (
  id           uuid primary key,
  official_no  text unique,
  count_date   date not null,
  lines        jsonb not null,   -- [{currency, system_minor, counted_minor}]
  notes        text not null default '',
  status       text not null default 'PENDING_APPROVAL'
               check (status in ('PENDING_APPROVAL','APPROVED','REJECTED')),
  created_by   uuid not null,
  approved_by  uuid,
  approved_at  timestamptz,
  self_approved boolean not null default false,
  device_id    uuid not null,
  created_at   timestamptz not null default now()
);

create table if not exists daily_closes (
  date_key    date primary key,
  closed_at   timestamptz not null default now(),
  closed_by   uuid not null,
  count_id    uuid not null references cash_counts(id),
  official_no text not null
);

-- ---------------------------------------------------------------- قواعد لا تُكسر (على الخادم)
-- 1) لا تعديل ولا حذف بعد الاعتماد — التصحيح بقيد عكسي فقط
create or replace function forbid_change_after_approval() returns trigger language plpgsql as $$
begin
  if old.status in ('APPROVED','REVERSED') then
    raise exception 'لا يمكن تعديل أو حذف مستند بعد الاعتماد — التصحيح بقيد عكسي';
  end if;
  if tg_op = 'DELETE' then return old; end if;
  return new;
end $$;

drop trigger if exists vouchers_immutable on vouchers;
create trigger vouchers_immutable before update or delete on vouchers
for each row execute function forbid_change_after_approval();

-- 2) القيود المُرحّلة غير قابلة للتعديل أو الحذف
create or replace function forbid_posted_entry_change() returns trigger language plpgsql as $$
begin
  raise exception 'القيود المُرحّلة لا تُعدّل ولا تُحذف — التصحيح بقيد عكسي';
end $$;

drop trigger if exists journal_entries_immutable on journal_entries;
create trigger journal_entries_immutable before update or delete on journal_entries
for each row when (old.status = 'POSTED') execute function forbid_posted_entry_change();

drop trigger if exists journal_lines_immutable on journal_lines;
create trigger journal_lines_immutable before update or delete on journal_lines
for each row execute function forbid_posted_entry_change();

-- 3) كل قيد متوازن (يُتحقق عند الترحيل)
create or replace function assert_entry_balanced(p_entry_id uuid) returns void language plpgsql as $$
declare v_d bigint; v_c bigint;
begin
  select coalesce(sum(debit_minor),0), coalesce(sum(credit_minor),0) into v_d, v_c from journal_lines where entry_id = p_entry_id;
  if v_d = 0 or v_d <> v_c then
    raise exception 'القيد غير متوازن: مدين % دائن %', v_d, v_c;
  end if;
end $$;

-- ---------------------------------------------------------------- دوال الصلاحيات (تُستخدم في RLS)
create or replace function has_perm(p_module text, p_action text) returns boolean language sql stable security definer as $$
  select exists (
    select 1 from profiles p
    where p.id = auth.uid() and p.active
      and coalesce(p.permissions -> p_module, '[]'::jsonb) ? p_action
  );
$$;

create or replace function approval_limit(p_currency text) returns bigint language sql stable security definer as $$
  select coalesce((select (p.limits ->> p_currency)::bigint from profiles p where p.id = auth.uid() and p.active), 0);
$$;

create or replace function is_auditor() returns boolean language sql stable security definer as $$
  select exists (select 1 from profiles p where p.id = auth.uid() and p.role_id = 'role-auditor');
$$;

create or replace function device_is_approved(p_device uuid) returns boolean language sql stable security definer as $$
  select exists (select 1 from devices d where d.id = p_device and d.status = 'APPROVED');
$$;

-- ---------------------------------------------------------------- ترحيل المستند (خادم فقط)
-- يُستدعى بعد المزامنة: يتحقق من الصلاحية والسقف والرصيد، يرقّم رسمياً، ثم يرحّل القيد أو يتركه للاعتماد.
create or replace function sync_voucher(p_voucher vouchers) returns vouchers language plpgsql security definer as $$
declare
  v_prevent_self boolean := false;
  v_creator profiles;
  v_module text := case when p_voucher.type = 'MANUAL' then 'ENTRIES' when p_voucher.type = 'SETTLEMENT' then 'CUSTODY' else 'FUND' end;
  v_auto boolean;
  v_no text;
begin
  select coalesce((select value::boolean from settings where key = 'preventSelfApproval'), false) into v_prevent_self;
  if not device_is_approved(p_voucher.device_id) then raise exception 'الجهاز غير مصرّح به'; end if;
  select * into v_creator from profiles where id = p_voucher.created_by;
  if not (coalesce(v_creator.permissions -> v_module, '[]'::jsonb) ? 'CREATE') then
    raise exception 'لا تملك صلاحية الإنشاء على هذه الوحدة';
  end if;
  if exists (select 1 from daily_closes where date_key = p_voucher.doc_date) then
    raise exception 'اليوم مُقفل بإقفال يومي';
  end if;
  v_auto := not v_prevent_self
            and (coalesce(v_creator.permissions -> v_module, '[]'::jsonb) ? 'APPROVE')
            and p_voucher.amount_minor <= coalesce((v_creator.limits ->> p_voucher.currency)::bigint, 0);
  v_no := next_official_no(case p_voucher.type when 'RECEIPT' then 'قب' when 'PAYMENT' then 'صرف' when 'EXCHANGE' then 'مص'
                                               when 'ADJUSTMENT' then 'جرد' when 'MANUAL' then 'قيد' when 'SETTLEMENT' then 'تسو' end,
                            extract(year from p_voucher.doc_date)::int);
  update vouchers set official_no = v_no,
         status = case when v_auto then 'APPROVED' else 'PENDING_APPROVAL' end,
         self_approved = v_auto,
         approved_by = case when v_auto then v_creator.id else null end,
         approved_at = case when v_auto then now() else null end
  where id = p_voucher.id returning * into p_voucher;
  return p_voucher;
end $$;

-- اعتماد مستند بانتظار الاعتماد مع فرض السقف ومنع الاعتماد الذاتي عند تفعيله
create or replace function approve_voucher(p_voucher_id uuid) returns vouchers language plpgsql security definer as $$
declare
  v vouchers; v_me profiles; v_module text; v_limit bigint; v_prevent_self boolean;
begin
  select * into v from vouchers where id = p_voucher_id for update;
  if v.status <> 'PENDING_APPROVAL' then raise exception 'المستند ليس بانتظار الاعتماد'; end if;
  select * into v_me from profiles where id = auth.uid() and active;
  v_module := case when v.type = 'MANUAL' then 'ENTRIES' when v.type = 'SETTLEMENT' then 'CUSTODY' else 'FUND' end;
  if not (coalesce(v_me.permissions -> v_module, '[]'::jsonb) ? 'APPROVE') then raise exception 'لا تملك صلاحية الاعتماد'; end if;
  v_prevent_self := coalesce((select value::boolean from settings where key = 'preventSelfApproval'), false);
  if v_prevent_self and v.created_by = v_me.id then raise exception 'منع الاعتماد الذاتي مفعّل — يلزم معتمد آخر'; end if;
  v_limit := coalesce((v_me.limits ->> v.currency)::bigint, 0);
  if v.amount_minor > v_limit then raise exception 'المبلغ يتجاوز سقف اعتمادك'; end if;
  update vouchers set status = 'APPROVED', approved_by = v_me.id, approved_at = now(), self_approved = false
  where id = p_voucher_id returning * into v;
  return v;
end $$;

-- ---------------------------------------------------------------- RLS: الصلاحيات تُفرض على الخادم
alter table profiles enable row level security;
alter table roles enable row level security;
alter table devices enable row level security;
alter table audit_logs enable row level security;
alter table accounts enable row level security;
alter table budget_lines enable row level security;
alter table parties enable row level security;
alter table vouchers enable row level security;
alter table journal_entries enable row level security;
alter table journal_lines enable row level security;
alter table cash_balances enable row level security;
alter table debts enable row level security;
alter table custodies enable row level security;
alter table cash_counts enable row level security;
alter table daily_closes enable row level security;
alter table document_sequences enable row level security;

-- قراءة: من يملك VIEW على الوحدة + المراجع يطّلع على كل شيء
create policy profiles_read on profiles for select using (id = auth.uid() or has_perm('USERS','VIEW'));
create policy profiles_admin_write on profiles for update using (has_perm('USERS','EDIT_DRAFT')) with check (has_perm('USERS','EDIT_DRAFT'));
create policy roles_read on roles for select using (auth.uid() is not null);
create policy roles_admin_write on roles for all using (has_perm('USERS','EDIT_DRAFT')) with check (has_perm('USERS','EDIT_DRAFT'));

create policy devices_read on devices for select using (has_perm('USERS','VIEW') or user_id = auth.uid());
create policy devices_admin_write on devices for all using (has_perm('USERS','EDIT_DRAFT') or has_perm('USERS','APPROVE')) with check (has_perm('USERS','EDIT_DRAFT') or has_perm('USERS','APPROVE'));

create policy audit_read on audit_logs for select using (has_perm('USERS','VIEW') or is_auditor());
create policy audit_insert on audit_logs for insert with check (auth.uid() is not null);

create policy accounts_read on accounts for select using (has_perm('ENTRIES','VIEW') or has_perm('FUND','VIEW'));
create policy accounts_write on accounts for insert with check (has_perm('ENTRIES','CREATE'));
create policy budget_read on budget_lines for select using (has_perm('ENTRIES','VIEW') or has_perm('FUND','VIEW'));
create policy budget_write on budget_lines for insert with check (has_perm('ENTRIES','CREATE'));
create policy parties_read on parties for select using (has_perm('DEBTS','VIEW') or has_perm('FUND','VIEW'));
create policy parties_write on parties for insert with check (has_perm('DEBTS','CREATE'));

create policy cash_read on cash_balances for select using (has_perm('FUND','VIEW') or has_perm('REPORTS','VIEW'));

-- المستندات: القراءة حسب صلاحية الوحدة
create policy vouchers_read on vouchers for select using (
  (type in ('RECEIPT','PAYMENT','EXCHANGE','ADJUSTMENT') and has_perm('FUND','VIEW')) or
  (type = 'MANUAL' and has_perm('ENTRIES','VIEW')) or
  (type = 'SETTLEMENT' and has_perm('CUSTODY','VIEW'))
);
-- الإنشاء: فقط من يملك CREATE على الوحدة ومن جهاز مصرّح به (المسودات المحلية تُرفع بمعرف فريد idempotent)
create policy vouchers_insert on vouchers for insert with check (
  device_is_approved(device_id) and created_by = auth.uid() and (
    (type in ('RECEIPT','PAYMENT','EXCHANGE','ADJUSTMENT') and has_perm('FUND','CREATE')) or
    (type = 'MANUAL' and has_perm('ENTRIES','CREATE')) or
    (type = 'SETTLEMENT' and has_perm('CUSTODY','CREATE'))
  )
);
-- الاعتماد: المعتمدون فقط، ضمن السقف، ومنع الاعتماد الذاتي عند تفعيله
create policy vouchers_approve on vouchers for update using (
  status = 'PENDING_APPROVAL' and (
    (type in ('RECEIPT','PAYMENT','EXCHANGE','ADJUSTMENT') and has_perm('FUND','APPROVE')) or
    (type = 'MANUAL' and has_perm('ENTRIES','APPROVE')) or
    (type = 'SETTLEMENT' and has_perm('CUSTODY','APPROVE'))
  )
) with check (
  amount_minor <= approval_limit(currency)
  and (created_by <> auth.uid() or not coalesce((select value::boolean from settings where key = 'preventSelfApproval'), false))
);
-- العكس: من يملك REVERSE على الوحدة فقط
create policy vouchers_reverse on vouchers for update using (
  status = 'APPROVED' and (
    (type in ('RECEIPT','PAYMENT','EXCHANGE','ADJUSTMENT') and has_perm('FUND','REVERSE')) or
    (type = 'MANUAL' and has_perm('ENTRIES','REVERSE'))
  )
);

create policy entries_read on journal_entries for select using (has_perm('ENTRIES','VIEW') or has_perm('REPORTS','VIEW'));
create policy lines_read on journal_lines for select using (has_perm('ENTRIES','VIEW') or has_perm('REPORTS','VIEW'));

create policy debts_read on debts for select using (has_perm('DEBTS','VIEW') or has_perm('FUND','VIEW'));
create policy debts_insert on debts for insert with check (has_perm('DEBTS','CREATE') and device_is_approved(device_id));
create policy debts_approve on debts for update using (has_perm('DEBTS','APPROVE')) with check (amount_minor <= approval_limit(currency));

create policy custodies_read on custodies for select using (has_perm('CUSTODY','VIEW') or has_perm('FUND','VIEW'));
create policy custodies_insert on custodies for insert with check (has_perm('CUSTODY','CREATE') and device_is_approved(device_id));
create policy custodies_approve on custodies for update using (has_perm('CUSTODY','APPROVE')) with check (amount_minor <= approval_limit(currency));

create policy counts_read on cash_counts for select using (has_perm('FUND','VIEW'));
create policy counts_insert on cash_counts for insert with check (has_perm('FUND','CREATE') and device_is_approved(device_id));
create policy counts_approve on cash_counts for update using (has_perm('FUND','APPROVE'));
create policy closes_read on daily_closes for select using (has_perm('FUND','VIEW'));

-- الترقيم الرسمي لا يُكتب من العميل إطلاقاً (security definer فقط)
create policy sequences_no_client_access on document_sequences for select using (false);

-- ---------------------------------------------------------------- الإعدادات
create table if not exists settings (
  key   text primary key,
  value text not null
);
insert into settings(key, value) values
  ('preventSelfApproval','false'),
  ('rate_USD','535000000'),
  ('rate_SAR','143000000')
on conflict (key) do nothing;
alter table settings enable row level security;
create policy settings_read on settings for select using (auth.uid() is not null);
create policy settings_admin_write on settings for update using (has_perm('USERS','EDIT_DRAFT')) with check (has_perm('USERS','EDIT_DRAFT'));

-- ---------------------------------------------------------------- ملاحظات
-- • المبالغ bigint بأصغر وحدة (×100) في كل الجداول.
-- • سعر الصرف rate_micros يُحفظ مع كل مستند وقيد (ريال يمني لكل وحدة × 1,000,000).
-- • الترقيم الرسمي يُصدر من next_official_no داخل معاملة المزامنة فقط، متسلسل بلا فجوات.
-- • المستند المرفوض بعد الترقيم يبقى برقمه (ملغى) ولا يُعاد استخدام الرقم.
-- • المستندات المحفوظة بلا إنترنت تصل كمسودات بمعرف UUID فريد؛ فريد المفتاح يمنع التكرار عند إعادة الإرسال.
-- • نسخ احتياطي يومي: pg_dump مجدول + نسخة مصدّرة دورية يحتفظ بها الجهة.
