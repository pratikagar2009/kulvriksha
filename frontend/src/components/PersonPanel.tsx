import { Fragment, useMemo, useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { Gender, Person, PersonInput, Relation, Tree } from "../api/types";
import { fullName, years } from "../lib/layout";
import { childrenToShare, missingParents, spouseIds } from "../lib/parents";
import { Avatar } from "./Avatar";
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

export function PersonPanel({ person, tree, meId, onClose, onCenter, onSelect }: {
  person: Person; tree: Tree; meId: number | null;
  onClose: () => void; onCenter: (id: number) => void; onSelect: (id: number) => void;
}) {
  const qc = useQueryClient();
  const [tab, setTab] = useState<Tab>("about");
  const [editing, setEditing] = useState(false);
  const [adding, setAdding] = useState<AddOption | null>(null);
  // On phones the panel is a sheet over the lower part of the tree. Forms need the whole height.
  const [tall, setTall] = useState(false);
  const inForm = editing || (tab === "add" && adding != null);
  const full = tall || inForm;
  const touchY = useRef<number | null>(null);
  const swipe = (endY: number) => {
    const dy = touchY.current == null ? 0 : endY - touchY.current;
    touchY.current = null;
    if (dy < -40) setTall(true);
    else if (dy > 40 && !inForm) { if (tall) setTall(false); else onClose(); }
  };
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

  const refresh = () => { qc.invalidateQueries({ queryKey: ["tree"] }); qc.invalidateQueries({ queryKey: ["me"] }); qc.invalidateQueries({ queryKey: ["link-requests"] }); };

  // Set when the email or number typed into the form belongs to someone in another tree.
  const [elsewhere, setElsewhere] = useState<PersonInput | null>(null);
  const update = useMutation({
    mutationFn: (p: PersonInput) => api.updatePerson(person.id, p),
    onSuccess: () => { setEditing(false); setElsewhere(null); setMsg({ kind: "success", text: "Saved" }); refresh(); },
    onError: (e: ApiError, p) => {
      setElsewhere(e.code === "CONTACT_ELSEWHERE" ? p : null);
      setMsg({ kind: "error", text: e.message });
    },
  });
  const connect = useMutation({
    mutationFn: async (p: PersonInput) => {
      const r = await api.sameAs(person.id, {
        email: p.email !== person.email ? p.email : null, phone: p.phone !== person.phone ? p.phone : null,
      });
      await api.updatePerson(person.id, { ...p, email: person.email, phone: person.phone }); // keep the other edits
      return r;
    },
    onSuccess: (r) => { setEditing(false); setElsewhere(null); setMsg({ kind: "notice", text: r.message }); refresh(); },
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

  const addParent = useMutation({
    mutationFn: (parentId: number) => api.addRelative(person.id, { relation: "PARENT", existingPersonId: parentId }),
    onSuccess: refresh,
    onError: (e: ApiError) => setMsg({ kind: "error", text: e.message }),
  });
  const missing = person.canEdit ? missingParents(tree, person) : [];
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
                <button className="unlink" title="Remove this relationship" aria-label={`Remove the link to ${fullName(p)}`} onClick={() => confirm(`Remove the link between ${fullName(person)} and ${fullName(p)}? (Nobody is deleted.)`) && unlink.mutate(rid)}>✕</button>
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
    <aside className={`drawer ${full ? "full" : ""}`} aria-label={`Details for ${fullName(person)}`}>
      <div className={`dh ${g}`} onTouchStart={(e) => { touchY.current = e.touches[0].clientY; }} onTouchEnd={(e) => swipe(e.changedTouches[0].clientY)}>
        {!inForm && <button className="grab" onClick={() => setTall((t) => !t)} aria-label={tall ? "Show less" : "Show more"}><i /></button>}
        <button className="x" onClick={onClose} aria-label="Close">✕</button>
        <div className="dh-main">
          <Avatar person={person} />
          <div>
        <div className="big">{fullName(person)}</div>
        {years(person) && <div className="sub">{years(person)}</div>}
        {(person.claimed || person.email) && <div className="sub small">{person.claimed ? "✓ Has joined Kulvriksha" : "Can join with their Google email"}</div>}
          </div>
        </div>
      </div>
      <div className="tabs" role="tablist">
        <button className={tab === "about" ? "on" : ""} onClick={() => setTab("about")}>About</button>
        <button className={tab === "photos" ? "on" : ""} onClick={() => setTab("photos")}>Photos</button>
        {person.canEdit && <button className={tab === "add" ? "on" : ""} onClick={() => { setTab("add"); setAdding(null); }}>Add family</button>}
      </div>
      {msg && <div className="sec" style={{ paddingBottom: 0 }}><div className={msg.kind}>
        {msg.text}
        {elsewhere && editing && (
          <div className="actions" style={{ marginTop: 10 }}>
            <button className="btn small" disabled={connect.isPending} onClick={() => connect.mutate(elsewhere)}>It's the same person, ask to connect</button>
          </div>
        )}
      </div></div>}

      <div className="drawer-body">
      {tab === "about" && (editing ? (
        <div className="sec">
          <PersonForm initial={person} phoneLocked={person.phoneLocked} emailLocked={person.emailLocked} onSubmit={(p) => update.mutate(p)} onCancel={() => { setEditing(false); setElsewhere(null); setMsg(null); }} busy={update.isPending || connect.isPending} />
        </div>
      ) : (
        <>
          <div className="sec">
            <h4>About</h4>
            {info.some(([, v]) => v) ? (
              <dl className="kv">{info.filter(([, v]) => v).map(([k, v]) => <Fragment key={k}><dt>{k}</dt><dd>{v}</dd></Fragment>)}</dl>
            ) : <p className="muted small">No details yet.{person.canEdit && " Use Edit to add profession, hobbies, school and more."}</p>}
            {person.bio && <p style={{ whiteSpace: "pre-wrap", marginBottom: 0 }}>{person.bio}</p>}
          </div>
          <div className="sec">
            <h4>Family</h4>
            <RelList title="Parents" items={rels.parents} />
            {missing.length > 0 && (
              <div className="notice">
                Only one parent is recorded, so {person.firstName} has a separate line in the tree.
                <div className="actions" style={{ marginTop: 10 }}>
                  {missing.map((m) => (
                    <button key={m.id} className="btn small" disabled={addParent.isPending} onClick={() => addParent.mutate(m.id)}>Add {fullName(m)} as a parent</button>
                  ))}
                </div>
              </div>
            )}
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
        <AddRelative person={person} tree={tree} option={adding} setOption={(o) => { setAdding(o); setMsg(null); }} spouses={rels.spouses.map(([id]) => byId.get(id)!).filter(Boolean)}
          onDone={(text, kind) => { setMsg({ kind, text }); setAdding(null); refresh(); }} />
      )}
      </div>
    </aside>
  );
}

function AddRelative({ person, tree, option, setOption, spouses, onDone }: {
  person: Person; tree: Tree; option: AddOption | null; setOption: (o: AddOption | null) => void; spouses: Person[];
  onDone: (text: string, kind: "success" | "notice") => void;
}) {
  // null = not touched yet, so the suggestion below applies and stays right when a spouse has just been added.
  const [otherParentPick, setOtherParent] = useState<number | "" | null>(null);
  const otherParent = otherParentPick ?? (spouses.length === 1 ? spouses[0].id : "");
  const shareable = option ? childrenToShare(tree, person, option.relation) : [];
  const [sharedPick, setShared] = useState<number[] | null>(null);
  // A second marriage is less likely to mean "also the parent of the earlier children".
  const firstPartner = option?.relation === "PARENT" || spouseIds(tree, person.id).length === 0;
  const shared = shareable.map((c) => c.id).filter((id) => (sharedPick ? sharedPick.includes(id) : firstPartner));
  const [existing, setExisting] = useState<number | "">("");
  const [mode, setMode] = useState<"new" | "existing">("new");
  const [err, setErr] = useState("");
  const add = useMutation({
    mutationFn: (p?: PersonInput) => api.addRelative(person.id, {
      relation: option!.relation, person: mode === "new" ? p : undefined,
      existingPersonId: mode === "existing" && existing ? Number(existing) : undefined,
      otherParentId: option!.relation === "CHILD" && otherParent ? Number(otherParent) : null,
      alsoParentOf: shared,
    }),
    onSuccess: (r) => onDone(r.message, r.status === "LINK_REQUESTED" ? "notice" : "success"),
    onError: (e: ApiError) => setErr(e.message),
  });

  if (!option) {
    return (
      <div className="sec">
        <h4>Add to {person.firstName}'s family</h4>
        <div className="chips">
          {ADD_OPTIONS.map((o) => <button key={o.key} className={`chip ${o.gender.toLowerCase()}`} onClick={() => { setOption(o); setErr(""); setOtherParent(null); setShared(null); }}>+ {o.label}</button>)}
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

  const sharePicker = shareable.length > 0 && (
    <div className="field">
      <label>Also a parent of</label>
      <div className="checklist">
        {shareable.map((c) => (
          <label key={c.id}>
            <input type="checkbox" checked={shared.includes(c.id)}
              onChange={(e) => setShared(e.target.checked ? [...shared, c.id] : shared.filter((x) => x !== c.id))} />
            {fullName(c)}
          </label>
        ))}
      </div>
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
          {sharePicker}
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
          {sharePicker}
          <div className="actions">
            <button className="btn" disabled={!existing || add.isPending} onClick={() => add.mutate(undefined)}>Link as {option.label.toLowerCase()}</button>
            <button className="btn ghost" onClick={() => setOption(null)}>Cancel</button>
          </div>
        </>
      )}
    </div>
  );
}
