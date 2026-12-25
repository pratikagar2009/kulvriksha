import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { api, ApiError } from "../api/client";
import type { Role } from "../api/types";
import { useMe } from "../App";
import { LinkRequestList } from "./RequestsPage";

type Tab = "users" | "grants" | "people" | "links" | "audit";
const ROLES: Role[] = ["ADMIN", "EDITOR", "MEMBER", "VIEWER"];
const ROLE_HELP: Record<Role, string> = {
  ADMIN: "Full read, write, update and delete on everything, plus this console",
  EDITOR: "Can edit anyone in their family who hasn't claimed their own profile",
  MEMBER: "Can edit themselves, people they added, and people they've been granted",
  VIEWER: "Read-only",
};

export default function AdminPage() {
  const [tab, setTab] = useState<Tab>("users");
  return (
    <div className="page">
      <div className="page-inner">
        <h1>Admin console</h1>
        <div className="subnav">
          {([["users", "Users & roles"], ["grants", "Edit permissions"], ["people", "People"], ["links", "Link requests"], ["audit", "Audit log"]] as const)
            .map(([k, l]) => <button key={k} className={tab === k ? "on" : ""} onClick={() => setTab(k)}>{l}</button>)}
        </div>
        {tab === "users" && <Users />}
        {tab === "grants" && <Grants />}
        {tab === "people" && <People />}
        {tab === "links" && <Links />}
        {tab === "audit" && <Audit />}
      </div>
    </div>
  );
}

const fmt = (d: string | null) => (d ? new Date(d).toLocaleString() : "—");

function Users() {
  const qc = useQueryClient();
  const { data: me } = useMe();
  const { data } = useQuery({ queryKey: ["admin-users"], queryFn: api.admin.users });
  const m = useMutation({
    mutationFn: ({ id, ...b }: { id: number; role?: Role; active?: boolean }) => api.admin.updateUser(id, b),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["admin-users"] }),
    onError: (e: ApiError) => alert(e.message),
  });
  return (
    <div className="card">
      <table className="t">
        <thead><tr><th>Member</th><th>Signs in with</th><th>Role</th><th>Status</th><th>Last login</th></tr></thead>
        <tbody>
          {data?.map((u) => (
            <tr key={u.id}>
              <td className="lead-cell">{u.personName}{u.id === me?.userId && <span className="pill" style={{ marginLeft: 6 }}>you</span>}</td>
              <td data-label="Signs in with">{u.login}</td>
              <td data-label="Role">
                <select className="input role" value={u.role} onChange={(e) => m.mutate({ id: u.id, role: e.target.value as Role })} title={ROLE_HELP[u.role]}>
                  {ROLES.map((r) => <option key={r} value={r}>{r.toLowerCase()}</option>)}
                </select>
              </td>
              <td data-label="Status">
                <button className={`btn small ${u.active ? "ghost" : "danger"}`} onClick={() => m.mutate({ id: u.id, active: !u.active })}>
                  {u.active ? "Active" : "Deactivated"}
                </button>
              </td>
              <td data-label="Last login" className="muted small">{fmt(u.lastLoginAt)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="muted small" style={{ marginTop: 14 }}>
        {ROLES.map((r) => <div key={r}><b>{r.toLowerCase()}</b>: {ROLE_HELP[r]}</div>)}
      </div>
    </div>
  );
}

function Grants() {
  const qc = useQueryClient();
  const { data: grants } = useQuery({ queryKey: ["admin-grants"], queryFn: api.admin.grants });
  const { data: users } = useQuery({ queryKey: ["admin-users"], queryFn: api.admin.users });
  const { data: people } = useQuery({ queryKey: ["admin-people", ""], queryFn: () => api.admin.persons("") });
  const [personId, setPersonId] = useState("");
  const [userId, setUserId] = useState("");
  const inv = () => qc.invalidateQueries({ queryKey: ["admin-grants"] });
  const add = useMutation({ mutationFn: () => api.admin.addGrant(Number(personId), Number(userId)), onSuccess: () => { inv(); setPersonId(""); }, onError: (e: ApiError) => alert(e.message) });
  const rm = useMutation({ mutationFn: ({ p, u }: { p: number; u: number }) => api.admin.removeGrant(p, u), onSuccess: inv });
  return (
    <>
      <div className="card">
        <h3 style={{ marginTop: 0 }}>Give a member write access to a person</h3>
        <p className="muted small">For example, let Priya edit your late father's profile and upload his photos.</p>
        <div className="row pick">
          <div className="field"><label>Member</label>
            <select className="input" value={userId} onChange={(e) => setUserId(e.target.value)}>
              <option value="">Choose…</option>{users?.map((u) => <option key={u.id} value={u.id}>{u.personName} ({u.login})</option>)}
            </select></div>
          <div className="field"><label>Can edit</label>
            <select className="input" value={personId} onChange={(e) => setPersonId(e.target.value)}>
              <option value="">Choose…</option>{people?.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
            </select></div>
          <div className="field go"><button className="btn" disabled={!personId || !userId} onClick={() => add.mutate()}>Grant</button></div>
        </div>
      </div>
      <div className="card">
        <table className="t">
          <thead><tr><th>Member</th><th>Can edit</th><th>Since</th><th /></tr></thead>
          <tbody>
            {grants?.length === 0 && <tr><td colSpan={4} className="muted">No explicit grants yet.</td></tr>}
            {grants?.map((g) => (
              <tr key={`${g.personId}-${g.userId}`}>
                <td className="lead-cell">{g.userName} <span className="muted small">{g.userLogin}</span></td><td data-label="Can edit">{g.personName}</td>
                <td data-label="Since" className="muted small">{fmt(g.createdAt)}</td>
                <td><button className="btn small danger" onClick={() => rm.mutate({ p: g.personId, u: g.userId })}>Revoke</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}

function People() {
  const qc = useQueryClient();
  const nav = useNavigate();
  const [q, setQ] = useState("");
  const { data } = useQuery({ queryKey: ["admin-people", q], queryFn: () => api.admin.persons(q) });
  const [keep, setKeep] = useState("");
  const [dup, setDup] = useState("");
  const inv = () => { qc.invalidateQueries({ queryKey: ["admin-people"] }); qc.invalidateQueries({ queryKey: ["tree"] }); };
  const del = useMutation({ mutationFn: (id: number) => api.admin.deletePerson(id), onSuccess: inv, onError: (e: ApiError) => alert(e.message) });
  const merge = useMutation({ mutationFn: () => api.admin.merge(Number(keep), Number(dup)), onSuccess: () => { inv(); setKeep(""); setDup(""); alert("Merged"); }, onError: (e: ApiError) => alert(e.message) });
  return (
    <>
      <div className="card">
        <h3 style={{ marginTop: 0 }}>Merge duplicates</h3>
        <p className="muted small">When two trees joined and the same grandparent now appears twice, merge them. Relationships, photos and permissions move to the record you keep.</p>
        <div className="row pick">
          <div className="field"><label>Keep</label><select className="input" value={keep} onChange={(e) => setKeep(e.target.value)}>
            <option value="">Choose…</option>{data?.map((p) => <option key={p.id} value={p.id}>#{p.id} {p.name}</option>)}</select></div>
          <div className="field"><label>Merge into it (deleted)</label><select className="input" value={dup} onChange={(e) => setDup(e.target.value)}>
            <option value="">Choose…</option>{data?.map((p) => <option key={p.id} value={p.id}>#{p.id} {p.name}</option>)}</select></div>
          <div className="field go">
            <button className="btn" disabled={!keep || !dup || keep === dup} onClick={() => confirm("Merge these two records? This can't be undone.") && merge.mutate()}>Merge</button>
          </div>
        </div>
      </div>
      <div className="card">
        <input className="input" placeholder="Search everyone…" value={q} onChange={(e) => setQ(e.target.value)} style={{ marginBottom: 12 }} />
        <table className="t">
          <thead><tr><th>#</th><th>Name</th><th>Contact</th><th>Status</th><th /></tr></thead>
          <tbody>
            {data?.map((p) => (
              <tr key={p.id}>
                <td className="muted wide-only">{p.id}</td>
                <td className="lead-cell"><span className="chip-dot" style={{ marginRight: 8, background: p.gender === "MALE" ? "var(--male)" : p.gender === "FEMALE" ? "var(--female)" : "var(--other)" }} />{p.living === false ? "स्व. " : ""}{p.name}</td>
                <td data-label="Contact" className="small">{p.email ?? p.phone ?? "—"}</td>
                <td data-label="Status">{p.claimed ? <span className="pill ok">joined</span> : p.placeholder ? <span className="pill warn">placeholder</span> : <span className="pill">added</span>}</td>
                <td className="actions">
                  <button className="btn small ghost" onClick={() => nav(`/?root=${p.id}`)}>View tree</button>
                  <button className="btn small danger" onClick={() => confirm(`Delete ${p.name}? Their relationships and photos are removed too.`) && del.mutate(p.id)}>Delete</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}

function Links() {
  const { data } = useQuery({ queryKey: ["link-requests"], queryFn: api.linkRequests });
  return <LinkRequestList items={data ?? []} />;
}

function Audit() {
  const { data } = useQuery({ queryKey: ["admin-audit"], queryFn: api.admin.audit });
  return (
    <div className="card">
      <table className="t">
        <thead><tr><th>When</th><th>Who</th><th>Action</th><th>Details</th></tr></thead>
        <tbody>
          {data?.map((a) => (
            <tr key={a.id}>
              <td data-label="When" className="muted small">{fmt(a.createdAt)}</td><td data-label="Who">{a.actor}</td>
              <td data-label="Action"><span className="pill">{a.action.toLowerCase().replace(/_/g, " ")}</span></td>
              <td data-label="Details" className="small">{a.entityType} #{a.entityId} {a.details}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
