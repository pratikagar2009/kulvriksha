import { useState } from "react";
import { createPortal } from "react-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { Person, Photo, Tree, Visibility } from "../api/types";
import { fullName } from "../lib/layout";
import { toAvatar } from "../lib/picture";
import { Avatar } from "./Avatar";

/** Per member, on each person's card. The server enforces it. */
const MAX_PHOTOS = 5;
const VIS_LABEL: Record<Visibility, string> = { FAMILY: "Family", SELECTED: "Selected", ONLY_ME: "Only me" };

function AudiencePicker({ tree, value, onChange, vis, setVis, excludeId }: {
  tree: Tree; value: number[]; onChange: (v: number[]) => void; vis: Visibility; setVis: (v: Visibility) => void; excludeId: number | null;
}) {
  return (
    <>
      <div className="field">
        <label>Who can see it</label>
        <div className="seg">
          {(Object.keys(VIS_LABEL) as Visibility[]).map((v) => (
            <button type="button" key={v} className={vis === v ? "on" : ""} onClick={() => setVis(v)}>{VIS_LABEL[v]}</button>
          ))}
        </div>
      </div>
      {vis === "SELECTED" && (
        <div className="field">
          <label>Choose relatives</label>
          <div className="checklist">
            {tree.persons.filter((p) => p.id !== excludeId && !p.placeholder).sort((a, b) => a.firstName.localeCompare(b.firstName)).map((p) => (
              <label key={p.id}>
                <input type="checkbox" checked={value.includes(p.id)}
                  onChange={(e) => onChange(e.target.checked ? [...value, p.id] : value.filter((x) => x !== p.id))} />
                {fullName(p)} {!p.claimed && <span className="muted small">(not joined yet)</span>}
              </label>
            ))}
          </div>
        </div>
      )}
    </>
  );
}

export function PhotosTab({ person, tree, meId, canUpload }: { person: Person; tree: Tree; meId: number | null; canUpload: boolean }) {
  const qc = useQueryClient();
  const { data: photos, isLoading } = useQuery({ queryKey: ["photos", person.id], queryFn: () => api.photos(person.id) });
  const [file, setFile] = useState<File | null>(null);
  const [caption, setCaption] = useState("");
  const [vis, setVis] = useState<Visibility>("FAMILY");
  const [allowed, setAllowed] = useState<number[]>([]);
  const [open, setOpen] = useState<Photo | null>(null);
  const [err, setErr] = useState("");

  const mine = photos?.filter((p) => p.mine).length ?? 0;
  const atLimit = mine >= MAX_PHOTOS;

  const upload = useMutation({
    mutationFn: () => api.uploadPhoto(person.id, file!, caption, vis, allowed),
    onSuccess: () => { setFile(null); setCaption(""); setAllowed([]); setErr(""); qc.invalidateQueries({ queryKey: ["photos", person.id] }); },
    onError: (e: ApiError) => setErr(e.message),
  });

  return (
    <>
      {canUpload && <ProfilePicture person={person} />}
      <div className="sec">
        <h4>Photos you can see</h4>
        {isLoading ? <p className="muted">Loading…</p> : !photos?.length ? <p className="muted small">No photos yet.</p> : (
          <div className="photos">
            {photos.map((ph) => (
              <button className="ph" key={ph.id} onClick={() => setOpen(ph)} title={ph.caption ?? ""}>
                <img src={ph.url} alt={ph.caption ?? "Family photo"} loading="lazy" />
                {ph.mine && <span className="vis">{VIS_LABEL[ph.visibility]}</span>}
              </button>
            ))}
          </div>
        )}
        <p className="muted small" style={{ marginTop: 10 }}>Whoever uploads a photo decides who can see it: the whole family, selected relatives, or only themselves.</p>
      </div>
      {canUpload && (
        <div className="sec">
          <h4>Upload a photo <span className="count">{mine} of {MAX_PHOTOS}</span></h4>
          {atLimit ? <div className="notice">You've added {MAX_PHOTOS} photos here, which is the most you can keep. To add another, open one of your older photos above and delete it.</div> : <>
          {err && <div className="error">{err}</div>}
          <div className="field">
            <label className="btn ghost file">
              {file ? file.name : "Choose a photo"}
              <input type="file" accept="image/jpeg,image/png,image/webp,image/gif,image/heic" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </label>
          </div>
          <div className="field"><label>Caption</label><input className="input" value={caption} onChange={(e) => setCaption(e.target.value)} maxLength={500} /></div>
          <AudiencePicker tree={tree} value={allowed} onChange={setAllowed} vis={vis} setVis={setVis} excludeId={meId} />
          <button className="btn teal" disabled={!file || upload.isPending} onClick={() => upload.mutate()}>{upload.isPending ? "Uploading…" : "Upload"}</button>
          </>}
        </div>
      )}
      {open && <Lightbox photo={open} tree={tree} meId={meId} onClose={() => setOpen(null)} personId={person.id} />}
    </>
  );
}

function ProfilePicture({ person }: { person: Person }) {
  const qc = useQueryClient();
  const refresh = () => { qc.invalidateQueries({ queryKey: ["tree"] }); qc.invalidateQueries({ queryKey: ["me"] }); };
  const save = useMutation({ mutationFn: async (f: File) => api.setAvatar(person.id, await toAvatar(f)), onSuccess: refresh });
  const remove = useMutation({ mutationFn: () => api.removeAvatar(person.id), onSuccess: refresh });
  const busy = save.isPending || remove.isPending;
  const error = save.error ?? remove.error;
  return (
    <div className="sec">
      <h4>Profile picture</h4>
      {error && <div className="error">{error.message}</div>}
      <div className="pic-row">
        <Avatar person={person} />
        <div className="actions">
          <label className={`btn ghost file ${busy ? "busy" : ""}`}>
            {save.isPending ? "Saving…" : person.avatarUrl ? "Change picture" : "Add picture"}
            <input type="file" accept="image/*" disabled={busy}
              onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ""; remove.reset(); if (f) save.mutate(f); }} />
          </label>
          {person.avatarUrl && <button className="btn ghost" disabled={busy} onClick={() => { save.reset(); remove.mutate(); }}>Remove</button>}
        </div>
      </div>
      <p className="muted small" style={{ margin: "10px 0 0" }}>Shown on the tree to everyone in the family. It doesn't count towards the {MAX_PHOTOS} photos.</p>
    </div>
  );
}

function Lightbox({ photo, tree, meId, onClose, personId }: { photo: Photo; tree: Tree; meId: number | null; onClose: () => void; personId: number }) {
  const qc = useQueryClient();
  const [edit, setEdit] = useState(false);
  const [vis, setVis] = useState<Visibility>(photo.visibility);
  const [allowed, setAllowed] = useState<number[]>(photo.allowedPersonIds);
  const refresh = () => qc.invalidateQueries({ queryKey: ["photos", personId] });
  const save = useMutation({ mutationFn: () => api.updatePhoto(photo.id, { visibility: vis, allowedPersonIds: allowed }), onSuccess: () => { refresh(); onClose(); } });
  const del = useMutation({ mutationFn: () => api.deletePhoto(photo.id), onSuccess: () => { refresh(); onClose(); } });
  // Outside the panel, so nothing on the page can sit on top of it.
  return createPortal(
    <div className="lightbox" onClick={onClose}>
      <img src={photo.url} alt={photo.caption ?? ""} onClick={(e) => e.stopPropagation()} />
      {photo.caption && <div className="cap">{photo.caption}</div>}
      <div className="bar" onClick={(e) => e.stopPropagation()}>
        <span>Uploaded by {photo.uploaderName} · {new Date(photo.createdAt).toLocaleDateString()}</span>
        {photo.mine && <button className="btn small ghost" style={{ color: "#fff" }} onClick={() => setEdit((x) => !x)}>Who can see · {VIS_LABEL[photo.visibility]}</button>}
        {photo.canDelete && <button className="btn small danger" onClick={() => confirm("Delete this photo?") && del.mutate()}>Delete</button>}
        <button className="btn small ghost" style={{ color: "#fff" }} onClick={onClose}>Close</button>
      </div>
      {edit && (
        <div className="card audience" onClick={(e) => e.stopPropagation()}>
          <AudiencePicker tree={tree} value={allowed} onChange={setAllowed} vis={vis} setVis={setVis} excludeId={meId} />
          <button className="btn" onClick={() => save.mutate()} disabled={save.isPending}>Save</button>
        </div>
      )}
    </div>,
    document.body,
  );
}
