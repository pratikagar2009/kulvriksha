import { useEffect, useMemo, useRef, useState } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useLocation, useSearchParams } from "react-router-dom";
import { api } from "../api/client";
import { useMe } from "../App";
import { TreeCanvas } from "../components/TreeCanvas";
import { PersonPanel } from "../components/PersonPanel";
import { fullName } from "../lib/layout";

export default function TreePage() {
  const { data: me } = useMe();
  const [params, setParams] = useSearchParams();
  const rootParam = params.get("root") ? Number(params.get("root")) : null;
  const focusParam = params.get("focus") ? Number(params.get("focus")) : null;
  const { data: tree, isLoading, error } = useQuery({ queryKey: ["tree", rootParam], queryFn: () => api.tree(rootParam) });

  const meId = me?.person?.id ?? null;
  const centerId = rootParam ?? meId;
  const [selected, setSelected] = useState<number | null>(focusParam);
  const [hit, setHit] = useState<number | null>(null);
  const [nonce, setNonce] = useState(0);
  const [q, setQ] = useState("");

  // Runs on every navigation, so "My profile" and "Centre tree on me" work even when the address stays the same.
  const { key } = useLocation();
  useEffect(() => { setSelected(focusParam); setNonce((n) => n + 1); }, [key, focusParam]);

  const person = tree?.persons.find((p) => p.id === selected) ?? null;
  const centerPerson = tree?.persons.find((p) => p.id === centerId);

  const results = useMemo(() => {
    const n = q.trim().toLowerCase();
    if (!n || !tree) return [];
    return tree.persons.filter((p) => fullName(p).toLowerCase().includes(n)).slice(0, 8);
  }, [q, tree]);

  // Requests that connect trees: easy to miss on their own page, so show them here too.
  const qc = useQueryClient();
  const { data: requests } = useQuery({ queryKey: ["link-requests"], queryFn: api.linkRequests, refetchInterval: 30_000 });
  const incoming = (requests ?? []).filter((r) => r.canResolve && !r.outgoing);
  const waiting = (requests ?? []).filter((r) => r.outgoing && r.status === "PENDING").length;
  const lastWaiting = useRef(waiting);
  useEffect(() => {
    if (waiting < lastWaiting.current) qc.invalidateQueries({ queryKey: ["tree"] }); // someone answered
    lastWaiting.current = waiting;
  }, [waiting, qc]);

  const focus = (id: number) => { setSelected(id); setHit(id); setQ(""); setNonce((n) => n + 1); setTimeout(() => setHit(null), 3600); };
  const center = (id: number) => {
    const next = new URLSearchParams();
    if (id !== meId) next.set("root", String(id));
    setParams(next);
    setSelected(null);
    setNonce((n) => n + 1);
  };

  if (isLoading) return <div className="center">Growing your tree…</div>;
  if (error || !tree) return <div className="center">{(error as Error)?.message ?? "Could not load the tree"}</div>;

  return (
    <div className="tree-wrap">
      <TreeCanvas tree={tree} meId={meId} centerId={centerId} selectedId={selected} hitId={hit}
        focusNonce={nonce} onSelect={(id) => setSelected(id)} />

      <div className="tree-tools">
        <div className="searchbox">
          <span className="ico">⌕</span>
          <input className="input" placeholder={`Search ${tree.persons.length} family members…`} value={q}
            onChange={(e) => setQ(e.target.value)} onKeyDown={(e) => { if (e.key === "Enter" && results[0]) focus(results[0].id); }} />
          {results.length > 0 && (
            <div className="results">
              {results.map((p) => (
                <button key={p.id} onClick={() => focus(p.id)}>
                  <span className="chip-dot" style={{ background: p.gender === "MALE" ? "var(--male)" : p.gender === "FEMALE" ? "var(--female)" : "var(--other)" }} />
                  {fullName(p)}
                </button>
              ))}
            </div>
          )}
        </div>
        {centerId !== meId && centerPerson && (
          <div className="viewing">
            <span>Viewing as <b>{fullName(centerPerson)}</b></span>
            <button className="btn small" onClick={() => center(meId!)}>Back to me</button>
          </div>
        )}
        {centerId === meId && (
          <button className="btn small ghost centre-me" aria-label="Centre on me" onClick={() => { setSelected(null); setNonce((n) => n + 1); }}>◎<span>Centre on me</span></button>
        )}
        {(incoming.length > 0 || waiting > 0) && (
          <div className="viewing">
            <span>{incoming.length === 1 ? <><b>{incoming[0].requesterName}</b> wants to connect a family tree with yours</>
              : incoming.length > 1 ? `${incoming.length} families want to connect with your tree`
              : `Waiting for another family to approve ${waiting === 1 ? "your request" : `${waiting} requests`}`}</span>
            <Link className="btn small" to="/requests">{incoming.length ? "Review" : "View"}</Link>
          </div>
        )}
      </div>

      <div className="legend">
        <span><i className="sw" style={{ background: "var(--male)" }} />Male</span>
        <span><i className="sw" style={{ background: "var(--female)" }} />Female</span>
        <span className="muted">❤ couple</span>
      </div>

      {tree.persons.length === 1 && !selected && (
        <div className="notice first-steps">
          Your tree has just you so far. Tap your card to add parents, siblings, a spouse or children.
        </div>
      )}

      {person && (
        <PersonPanel key={person.id} person={person} tree={tree} meId={meId}
          onClose={() => setSelected(null)} onCenter={center} onSelect={focus} />
      )}
    </div>
  );
}
