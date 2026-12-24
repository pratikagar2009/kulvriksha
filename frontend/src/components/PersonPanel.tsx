import { Fragment, useMemo, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { Gender, Person, PersonInput, Relation, Tree } from "../api/types";
import type { Kin } from "../lib/kinship";
import { fullName, years } from "../lib/layout";
import { PersonForm } from "./PersonForm";
import { PhotosTab } from "./PhotosTab";

type Tab = "about" | "photos" | "add";
interface AddOption { key: string; label: string; relation: Relation; gender: Gender }
const ADD_OPTIONS: AddOption[] = [
  { key: "father", label: "Father", relation: "PARENT", gender: "MALE" },
  { key: "mother", label: "Mother", relation: "PARENT", gender: "FEMALE" },
  { key: "spouse", label: "Spouse", relation: "SPOUSE", gender: "FEMALE" },
  { key: "son", label: "Son", relation: "CHILD", gender: "MALE" },
  { key: "daughter", label: "Daughter", relation: "CHILD", gender: "FEMALE" },
  { key: "brother", label: "Brother", relation: "SIBLING", gender: "MALE" },
  { key: "sister", label: "Sister", relation: "SIBLING", gender: "FEMALE" },
];

export function PersonPanel({ person, tree, kin, meId, onClose, onCenter, onSelect }: {
  person: Person; tree: Tree; kin?: Kin; meId: number | null;
  onClose: () => void; onCenter: (id: number) => void; onSelect: (id: number) => void;
}) {
  const qc = useQueryClient();
  const [tab, setTab] = useState<Tab>("about");
  const [editing, setEditing] = useState(false);
  const [adding, setAdding] = useState<AddOption | null>(null);
  const [msg, setMsg] = useState<{ kind: "success" | "notice" | "error"; text: string } | null>(null);
  const g = person.gender.toLowerCase();
  const byId = useMemo(() => new Map(tree.persons.map((p) => [p.id, p])), [tree]);

  const rels = useMemo(() => {
    const parents: Array<[number, number]> = [], children: Array<[number, number]> = [], spouses: Array<[number, number]> = [];
    for (const r of tree.relationships) {
      if (r.type === "PARENT" && r.toId === person.id) parents.push([r.fromId, r.id]);
      if (r.type === "PARENT" && r.fromId === person.id) children.push([r.toId, r.id]);
      if (r.type === "SPOUSE" && (r.fromId === person.id || r.toId === person.id)) spouses.push([r.fromId === person.id ? r.toId : r.fromId, r.id]);
    }
    return { parents, children, spouses };
  }, [tree, person.id]);

  const refresh = () => { qc.invalidateQueries({ queryKey: ["tree"] }); qc.invalidateQueries({ queryKey: ["me"] }); };

  const update = useMutation({
    mutationFn: (p: PersonInput) => api.updatePerson(person.id, p),
    onSuccess: () => { setEditing(false); setMsg({ kind: "success", text: "Saved" }); refresh(); },
    onError: (e: ApiError) => setMsg({ kind: "error", text: e.message }),
  });
  const del = useMutation({
    mutationFn: () => api.deletePerson(person.id),
    onSuccess: () => { refresh(); onClose(); },
    onError: (e: ApiError) => setMsg({ kind: "error", text: e.message }),
  });
  const unlink = useMutation({
    mutationFn: (relId: number) => api.deleteRelationship(relId),
    onSuccess: refresh,
    onError: (e: ApiError) => setMsg({ kind: "error", text: e.message }),
  });

  const status = person.living === false ? "In loving memory 🪔" : person.living ? "Living" : "";
  const RelList = ({ title, items }: { title: string; items: Array<[number, number]> }) => items.length ? (
    <div style={{ marginBottom: 10 }}>
      <div className="muted small" style={{ marginBottom: 4 }}>{title}</div>
      <div className="chips">
        {items.map(([pid, rid]) => {
          const p = byId.get(pid);
          if (!p) return null;
          return (
            <span key={rid} className={`chip ${p.gender.toLowerCase()}`} style={{ borderStyle: "solid" }}>
              <a href="#" onClick={(e) => { e.preventDefault(); onSelect(pid); }} style={{ color: "inherit", textDecoration: "none" }}>{fullName(p)}</a>
              {person.canEdit && p.canEdit && (
                <button title="Remove this relationship" onClick={() => confirm(`Remove the link between ${fullName(person)} and ${fullName(p)}? (Nobody is deleted.)`) && unlink.mutate(rid)}
                  style={{ border: 0, background: "none", cursor: "pointer", color: "var(--muted)", marginLeft: 4 }}>✕</button>
              )}
            </span>
          );
        })}
      </div>
    </div>
  ) : null;

  const info: Array<[string, string | null]> = [
    ["Profession", person.profession], ["School / college", person.education], ["Hobbies", person.hobbies],
    ["City", person.city], ["Born", person.birthDate], ["Passed away", person.deathDate],
    ...Object.entries(person.details ?? {}),
  ];

  return (
    <aside className="drawer" aria-label={`Details for ${fullName(person)}`}>
      <div className={`dh ${g}`}>
        <button className="x" onClick={onClose} aria-label="Close">✕</button>
        <div className="big">{person.living === false && <span lang="hi">स्व. </span>}{fullName(person)}</div>
        <div className="sub">
          {person.id === meId ? "You" : kin ? `${kin.hi ? kin.hi + " · " : ""}${kin.en}` : ""}
          {years(person) && ` · ${years(person)}`}{status && ` · ${status}`}
        </div>
        <div className="sub small" style={{ opacity: .8 }}>{person.claimed ? "✓ Has joined Kulvriksha" : person.email ? "Can join with their Google email" : ""}</div>
      </div>
      <div className="tabs" role="tablist">
        <button className={tab === "about" ? "on" : ""} onClick={() => setTab("about")}>About</button>
        <button className={tab === "photos" ? "on" : ""} onClick={() => setTab("photos")}>Photos</button>
        {person.canEdit && <button className={tab === "add" ? "on" : ""} onClick={() => { setTab("add"); setAdding(null); }}>Add family</button>}
      </div>
      {msg && <div className="sec" style={{ paddingBottom: 0 }}><div className={msg.kind}>{msg.text}</div></div>}

      {tab === "about" && (editing ? (
        <div className="sec">
          <PersonForm initial={person} phoneLocked={person.phoneLocked} emailLocked={person.emailLocked} onSubmit={(p) => update.mutate(p)} onCancel={() => setEditing(false)} busy={update.isPending} />
        </div>
      ) : (
        <>
          <div className="sec">
            <h4>About</h4>
            {info.some(([, v]) => v) ? (
              <dl className="kv">{info.filter(([, v]) => v).map(([k, v]) => <Fragment key={k}><dt>{k}</dt><dd>{v}</dd></Fragment>)}</dl>
            ) : <p className="muted small">No details yet.{person.canEdit && " Click Edit to add profession, hobbies, school and more."}</p>}
            {person.bio && <p style={{ whiteSpace: "pre-wrap", marginBottom: 0 }}>{person.bio}</p>}
          </div>
          <div className="sec">
            <h4>Family</h4>
            <RelList title="Parents" items={rels.parents} />
            <RelList title="Spouse" items={rels.spouses} />
            <RelList title="Children" items={rels.children} />
            {!rels.parents.length && !rels.spouses.length && !rels.children.length && <p className="muted small">No relatives linked yet.</p>}
          </div>
          <div className="sec actions">
            <button className="btn" onClick={() => onCenter(person.id)}>View as centre</button>
            {person.canEdit && <button className="btn ghost" onClick={() => setEditing(true)}>Edit</button>}
            {person.canDelete && <button className="btn danger" onClick={() => confirm(`Delete ${fullName(person)} from the tree? Their photos are deleted too. This can't be undone.`) && del.mutate()}>Delete</button>}
          </div>
          {!person.canEdit && (
            <div className="sec muted small">
              {person.claimed ? `${person.firstName} manages their own profile.` : "Only the person who added them, an editor, or an admin can edit this profile."}
            </div>
          )}
        </>
      ))}

      {tab === "photos" && <PhotosTab person={person} tree={tree} meId={meId} canUpload={person.id === meId || person.canEdit} />}

      {tab === "add" && person.canEdit && (
        <AddRelative person={person} tree={tree} option={adding} setOption={setAdding} spouses={rels.spouses.map(([id]) => byId.get(id)!).filter(Boolean)}
          onDone={(text, kind) => { setMsg({ kind, text }); setAdding(null); refresh(); }} />
      )}
    </aside>
  );
}

function AddRelative({ person, tree, option, setOption, spouses, onDone }: {
  person: Person; tree: Tree; option: AddOption | null; setOption: (o: AddOption | null) => void; spouses: Person[];
  onDone: (text: string, kind: "success" | "notice") => void;
}) {
  const [otherParent, setOtherParent] = useState<number | "">(spouses.length === 1 ? spouses[0].id : "");
  const [existing, setExisting] = useState<number | "">("");
  const [mode, setMode] = useState<"new" | "existing">("new");
  const [err, setErr] = useState("");
  const add = useMutation({
    mutationFn: (p?: PersonInput) => api.addRelative(person.id, {
      relation: option!.relation, person: mode === "new" ? p : undefined,
      existingPersonId: mode === "existing" && existing ? Number(existing) : undefined,
      otherParentId: option!.relation === "CHILD" && otherParent ? Number(otherParent) : null,
    }),
    onSuccess: (r) => onDone(r.message, r.status === "LINK_REQUESTED" ? "notice" : "success"),
    onError: (e: ApiError) => setErr(e.message),
  });

  if (!option) {
    return (
      <div className="sec">
        <h4>Add to {person.firstName}'s family</h4>
        <div className="chips">
          {ADD_OPTIONS.map((o) => <button key={o.key} className={`chip ${o.gender.toLowerCase()}`} onClick={() => { setOption(o); setErr(""); }}>+ {o.label}</button>)}
        </div>
        <p className="muted small" style={{ marginTop: 14 }}>
          Tip: if you add their Google email, they can log in and see this tree with themselves at the centre. If that email or number already belongs to
          someone in another family tree, we send them a request to connect the two trees.
        </p>
      </div>
    );
  }

  const sameSurname = ["father", "brother", "sister", "son", "daughter"].includes(option.key);
  const otherParentPicker = option.relation === "CHILD" && spouses.length > 0 && (
    <div className="field">
      <label>Other parent</label>
      <select className="input" value={otherParent} onChange={(e) => setOtherParent(e.target.value ? Number(e.target.value) : "")}>
        <option value="">— not recorded —</option>
        {spouses.map((s) => <option key={s.id} value={s.id}>{fullName(s)}</option>)}
      </select>
    </div>
  );

  return (
    <div className="sec">
      <h4>Add {option.label.toLowerCase()} of {person.firstName}</h4>
      <div className="seg" style={{ marginBottom: 14 }}>
        <button type="button" className={mode === "new" ? "on" : ""} onClick={() => setMode("new")}>New person</button>
        <button type="button" className={mode === "existing" ? "on" : ""} onClick={() => setMode("existing")}>Already in tree</button>
      </div>
      {mode === "new" ? (
        <PersonForm key={option.key} submitLabel={`Add ${option.label.toLowerCase()}`} busy={add.isPending} error={err}
          initial={{ gender: option.key === "spouse" ? (person.gender === "FEMALE" ? "MALE" : "FEMALE") : option.gender, lastName: sameSurname ? person.lastName : "", living: true }}
          onSubmit={(p) => add.mutate(p)} onCancel={() => setOption(null)}>
          {otherParentPicker}
        </PersonForm>
      ) : (
        <>
          {err && <div className="error">{err}</div>}
          <div className="field">
            <label>Person</label>
            <select className="input" value={existing} onChange={(e) => setExisting(e.target.value ? Number(e.target.value) : "")}>
              <option value="">Choose…</option>
              {tree.persons.filter((p) => p.id !== person.id).sort((a, b) => a.firstName.localeCompare(b.firstName))
                .map((p) => <option key={p.id} value={p.id}>{fullName(p)}</option>)}
            </select>
          </div>
          {otherParentPicker}
          <div className="actions">
            <button className="btn" disabled={!existing || add.isPending} onClick={() => add.mutate(undefined)}>Link as {option.label.toLowerCase()}</button>
            <button className="btn ghost" onClick={() => setOption(null)}>Cancel</button>
          </div>
        </>
      )}
    </div>
  );
}
