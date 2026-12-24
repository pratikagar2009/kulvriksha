import { useEffect, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { useSearchParams } from "react-router-dom";
import { api } from "../api/client";
import { useMe } from "../App";
import { TreeCanvas } from "../components/TreeCanvas";
import { PersonPanel } from "../components/PersonPanel";
import { computeKinship } from "../lib/kinship";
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

  useEffect(() => { if (focusParam) { setSelected(focusParam); setNonce((n) => n + 1); } }, [focusParam]);

  const kin = useMemo(() => (tree ? computeKinship(tree, centerId) : new Map()), [tree, centerId]);
  const person = tree?.persons.find((p) => p.id === selected) ?? null;
  const centerPerson = tree?.persons.find((p) => p.id === centerId);

  const results = useMemo(() => {
    const n = q.trim().toLowerCase();
    if (!n || !tree) return [];
    return tree.persons.filter((p) => fullName(p).toLowerCase().includes(n)).slice(0, 8);
  }, [q, tree]);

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
      <TreeCanvas tree={tree} kin={kin} meId={meId} centerId={centerId} selectedId={selected} hitId={hit}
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
                  {fullName(p)} <span className="muted small">{kin.get(p.id)?.hi || kin.get(p.id)?.en}</span>
                </button>
              ))}
            </div>
          )}
        </div>
        {centerId !== meId && centerPerson && (
          <div className="viewing">
            Viewing as <b>{fullName(centerPerson)}</b>. Relations are shown from their side.
            <button className="btn small" onClick={() => center(meId!)}>Back to me</button>
          </div>
        )}
        {centerId === meId && (
          <button className="btn small ghost" style={{ background: "#fff" }} onClick={() => { setSelected(null); setNonce((n) => n + 1); }}>◎ Centre on me</button>
        )}
      </div>

      <div className="legend">
        <span><i className="sw" style={{ background: "var(--male)" }} />Male</span>
        <span><i className="sw" style={{ background: "var(--female)" }} />Female</span>
        <span><i className="sw" style={{ background: "var(--living)", borderRadius: "50%" }} />Living</span>
        <span><i className="sw" style={{ background: "#f6b73c", borderRadius: "50%", boxShadow: "0 0 0 2px #ef8a17" }} /><span lang="hi">स्व.</span> / Late</span>
        <span className="muted">❤ couple</span>
      </div>

      {tree.persons.length === 1 && !selected && (
        <div className="notice" style={{ position: "absolute", top: 70, left: "50%", transform: "translateX(-50%)", zIndex: 5 }}>
          Your tree has just you so far. Click your card to add parents, siblings, a spouse or children.
        </div>
      )}

      {person && (
        <PersonPanel key={person.id} person={person} tree={tree} kin={kin.get(person.id)} meId={meId}
          onClose={() => setSelected(null)} onCenter={center} onSelect={focus} />
      )}
    </div>
  );
}
