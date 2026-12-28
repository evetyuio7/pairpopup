import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { PGlite } from "@electric-sql/pglite";
const db = new PGlite();
const id = (n) => "00000000-0000-4000-8000-00000000000" + n;
const exec = (sql) => db.exec(sql);
const get = async (sql) => (await db.query(sql)).rows[0].r;
const assume = async (n) =>
  exec(
    "reset role;set request.jwt.claim.sub='" + id(n) +
      "';set role authenticated;",
  );
const status = async () => get("select public.tf_access()->>'role' as r");
await exec(
  "create role authenticated;create role anon;create schema auth;create table auth.users(id uuid primary key,email text,email_confirmed_at timestamptz,deleted_at timestamptz,banned_until timestamptz,is_anonymous boolean default false);create table auth.sessions(id uuid primary key,user_id uuid, not_after timestamptz);create function auth.uid() returns uuid language sql as $$select current_setting('request.jwt.claim.sub',true)::uuid$$;",
);
for (let n = 1; n <= 4; n++) {
  await db.query(
    "insert into auth.users(id,email,email_confirmed_at) values ($1,$2,$3)",
    [
      id(n),
      n === 1 ? "owner@example.org" : "user" + n + "@example.org",
      n === 4 ? null : new Date(),
    ],
  );
}
await exec(
  "create function auth.jwt() returns jsonb language sql as $$select jsonb_build_object('session_id',auth.uid())$$;insert into auth.sessions(id,user_id) select id,id from auth.users",
);
const sql = readFileSync(
  new URL("../migrations/202612280001_tracefile.sql", import.meta.url),
  "utf8",
);
await exec(sql);
await exec(sql);
assert.equal(
  await get(
    "select count(*)::int as r from pg_proc where pronamespace='public'::regnamespace and proname like 'tf_%' and prosecdef",
  ),
  0,
);
await exec(
  "insert into tracefile_private.config(admin_email,worker_email) values('owner@example.org','worker@example.org')",
);
await exec("set role anon");
await assert.rejects(exec("select public.tf_access()"));
await assume(4);
assert.equal(await status(), "unverified");
await assume(2);
assert.equal(await status(), "apply");
await assert.rejects(exec("select public.tf_verify_age('1980-02-01',true)"));
await assert.rejects(exec("select * from tracefile_private.waitlist"));
await assert.rejects(exec("select public.tf_applicants()"));
await assert.rejects(
  exec("select public.tf_decide('" + id(2) + "','approved')"),
);
await assert.rejects(
  exec(
    "select public.tf_apply('Sample User','Company review',current_date-1,true)",
  ),
);
await assert.rejects(
  exec(
    "select public.tf_apply('Sample User','Company review','1980-02-01',false)",
  ),
);
await exec(
  "select public.tf_apply('Sample User','Company review','1980-02-01',true)",
);
assert.equal(await status(), "pending");
await assert.rejects(exec("select public.tf_budget()"));
await assume(1);
assert.equal(await status(), "verify_age");
await assert.rejects(exec("select public.tf_applicants()"));
await assert.rejects(exec("select public.tf_budget()"));
await assert.rejects(exec("select public.tf_verify_age(current_date-1,true)"));
await assert.rejects(exec("select public.tf_verify_age('1980-02-01',false)"));
await assert.rejects(exec("select public.tf_verify_age(null,true)"));
await exec(
  "select public.tf_verify_age((current_date-interval '18 years')::date,true)",
);
assert.equal(await status(), "admin");
assert.equal((await get("select public.tf_applicants() as r")).length, 1);
await exec("select public.tf_decide('" + id(2) + "','approved')");
await assume(2);
assert.equal(await status(), "approved");
await exec("select public.tf_budget()");
await assert.rejects(exec("select public.tf_applicants()"));
await assume(3);
await exec(
  "select public.tf_apply('Another User','Corporate filings','1980-02-02',true)",
);
await assume(1);
await exec("select public.tf_decide('" + id(3) + "','rejected')");
await assume(3);
assert.equal(await status(), "rejected");
await assert.rejects(exec("select public.tf_budget()"));
await exec(
  "reset role;update auth.users set email='changed@example.org' where id='" +
    id(2) + "'",
);
await assume(2);
assert.equal(await status(), "apply");
await assume(1);
for (let i = 0; i < 30; ++i) await exec("select public.tf_budget()");
await assert.rejects(exec("select public.tf_budget()"));
await exec(
  "reset role;delete from auth.sessions where user_id='" + id(1) + "'",
);
await assume(1);
assert.equal(await status(), "unverified");
await assert.rejects(exec("select public.tf_applicants()"));
await assert.rejects(exec("select * from tracefile_private.config"));
await db.close();
console.log("Tracefile access tests passed.");
