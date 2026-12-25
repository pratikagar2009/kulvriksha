import { useState } from "react";
import type { Gender, PersonInput } from "../api/types";

export function GenderPicker({ value, onChange }: { value: Gender; onChange: (g: Gender) => void }) {
  return (
    <div className="seg" role="radiogroup" aria-label="Gender">
      {(["MALE", "FEMALE", "OTHER"] as Gender[]).map((g) => (
        <button type="button" key={g} role="radio" aria-checked={value === g}
          className={`${value === g ? "on" : ""} ${g.toLowerCase()}`} onClick={() => onChange(g)}>
          {g === "MALE" ? "Male" : g === "FEMALE" ? "Female" : "Other"}
        </button>
      ))}
    </div>
  );
}

const empty: PersonInput = { firstName: "", lastName: "", gender: "MALE", living: true, details: {} };

export function PersonForm({
  initial, onSubmit, onCancel, submitLabel = "Save", busy, error, phoneLocked, emailLocked, children,
}: {
  initial?: Partial<PersonInput>;
  onSubmit: (p: PersonInput) => void;
  onCancel?: () => void;
  submitLabel?: string;
  busy?: boolean;
  error?: string;
  phoneLocked?: boolean;
  emailLocked?: boolean;
  children?: React.ReactNode;
}) {
  const [p, setP] = useState<PersonInput>({ ...empty, ...initial, details: { ...(initial?.details ?? {}) } });
  const [details, setDetails] = useState<Array<[string, string]>>(Object.entries(initial?.details ?? {}));
  const set = <K extends keyof PersonInput>(k: K, v: PersonInput[K]) => setP((o) => ({ ...o, [k]: v }));
  const [more, setMore] = useState(Boolean(initial?.profession || initial?.education || initial?.hobbies || initial?.city || initial?.bio || details.length));

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const d: Record<string, string> = {};
    details.forEach(([k, v]) => { if (k.trim() && v.trim()) d[k.trim()] = v.trim(); });
    const clean = (s?: string | null) => (s && s.trim() ? s.trim() : null);
    onSubmit({
      ...p, lastName: clean(p.lastName), phone: clean(p.phone), email: clean(p.email), profession: clean(p.profession), education: clean(p.education),
      hobbies: clean(p.hobbies), city: clean(p.city), bio: clean(p.bio), birthDate: p.birthDate || null,
      deathDate: p.living === false ? p.deathDate || null : null, details: d,
    });
  };

  return (
    <form onSubmit={submit}>
      <div className="row">
        <div className="field"><label>First name</label><input className="input" value={p.firstName} onChange={(e) => set("firstName", e.target.value)} required maxLength={80} /></div>
        <div className="field"><label>Last name</label><input className="input" value={p.lastName ?? ""} onChange={(e) => set("lastName", e.target.value)} maxLength={80} /></div>
      </div>
      <div className="field"><label>Gender</label><GenderPicker value={p.gender} onChange={(g) => set("gender", g)} /></div>
      <div className="field">
        <label>Status</label>
        <div className="seg">
          {([[true, "Living"], [false, "Deceased (स्व.)"], [null, "Unknown"]] as const).map(([v, l]) => (
            <button type="button" key={String(v)} className={p.living === v ? "on" : ""} onClick={() => set("living", v)}>{l}</button>
          ))}
        </div>
      </div>
      <div className="row">
        <div className="field"><label>Born</label><input type="date" className="input" value={p.birthDate ?? ""} onChange={(e) => set("birthDate", e.target.value)} /></div>
        {p.living === false && <div className="field"><label>Passed away</label><input type="date" className="input" value={p.deathDate ?? ""} onChange={(e) => set("deathDate", e.target.value)} /></div>}
      </div>
      <div className="field">
        <label>Google email {emailLocked ? "(their login, can't be changed)" : "(optional; lets them log in)"}</label>
        <input className="input" type="email" placeholder="name@gmail.com" value={p.email ?? ""} disabled={emailLocked} maxLength={254}
          onChange={(e) => set("email", e.target.value)} />
      </div>
      <div className="field">
        <label>Mobile number {phoneLocked ? "(their login, can't be changed)" : "(optional)"}</label>
        <input className="input" inputMode="tel" placeholder="+91 98765 43210" value={p.phone ?? ""} disabled={phoneLocked}
          onChange={(e) => set("phone", e.target.value)} />
      </div>
      {children}
      {!more ? (
        <button type="button" className="btn ghost small" style={{ marginBottom: 14 }} onClick={() => setMore(true)}>+ Profession, hobbies, school…</button>
      ) : (
        <>
          <div className="row">
            <div className="field"><label>Profession</label><input className="input" value={p.profession ?? ""} onChange={(e) => set("profession", e.target.value)} /></div>
            <div className="field"><label>City</label><input className="input" value={p.city ?? ""} onChange={(e) => set("city", e.target.value)} /></div>
          </div>
          <div className="field"><label>School / college</label><input className="input" value={p.education ?? ""} onChange={(e) => set("education", e.target.value)} /></div>
          <div className="field"><label>Hobbies</label><input className="input" value={p.hobbies ?? ""} onChange={(e) => set("hobbies", e.target.value)} /></div>
          <div className="field"><label>About</label><textarea className="input" rows={3} value={p.bio ?? ""} onChange={(e) => set("bio", e.target.value)} /></div>
          <div className="field">
            <label>More details</label>
            {details.map(([k, v], i) => (
              <div className="details-row" key={i}>
                <input className="input" placeholder="e.g. Gotra" value={k} onChange={(e) => setDetails((d) => d.map((x, j) => (j === i ? [e.target.value, x[1]] : x)))} />
                <input className="input" placeholder="value" value={v} onChange={(e) => setDetails((d) => d.map((x, j) => (j === i ? [x[0], e.target.value] : x)))} />
                <button type="button" className="btn ghost small" onClick={() => setDetails((d) => d.filter((_, j) => j !== i))} aria-label="Remove">✕</button>
              </div>
            ))}
            <button type="button" className="btn ghost small" onClick={() => setDetails((d) => [...d, ["", ""]])}>+ Add detail</button>
          </div>
        </>
      )}
      {error && <div className="error">{error}</div>}
      <div className="actions">
        <button className="btn" disabled={busy || !p.firstName.trim()}>{busy ? "Saving…" : submitLabel}</button>
        {onCancel && <button type="button" className="btn ghost" onClick={onCancel}>Cancel</button>}
      </div>
    </form>
  );
}
