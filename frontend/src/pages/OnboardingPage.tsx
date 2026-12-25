import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { Gender } from "../api/types";
import { Brand, TreeArt } from "../components/Brand";
import { useMe } from "../App";
import { GenderPicker } from "../components/PersonForm";

export default function OnboardingPage() {
  const { data: me } = useMe();
  const [first, setFirst] = useState("");
  const [last, setLast] = useState("");
  const [gender, setGender] = useState<Gender>("MALE");
  const [err, setErr] = useState<ApiError | null>(null);
  const [busy, setBusy] = useState(false);
  const qc = useQueryClient();
  const nav = useNavigate();

  const submit = async (startFresh: boolean) => {
    setBusy(true); setErr(null);
    try {
      const m = await api.onboard({ firstName: first, lastName: last, gender, startFresh });
      qc.setQueryData(["me"], m);
      nav("/", { replace: true });
    } catch (e) { setErr(e as ApiError); } finally { setBusy(false); }
  };

  const logout = async () => { await api.logout(); qc.clear(); nav("/login"); };

  return (
    <div className="auth">
      <section className="auth-hero">
        <div><Brand big /><div className="tagline" lang="hi">स्वागत है</div></div>
        <TreeArt />
      </section>
      <section className="auth-form">
        <form className="auth-card" onSubmit={(e) => { e.preventDefault(); submit(false); }}>
          {me?.pendingProfile ? (
            <>
              <h2>Your family is waiting 🌳</h2>
              <p className="lead">A relative has already added you to their family tree. Enter your name the way they would have written it, and you'll join that tree.</p>
            </>
          ) : (
            <>
              <h2>Start your family tree</h2>
              <p className="lead">Enter your details to create your own tree. You can then add your parents, siblings, spouse and children.</p>
            </>
          )}
          {err && <div className="error">{err.message}</div>}
          <div className="row">
            <div className="field"><label>First name</label><input className="input" value={first} onChange={(e) => setFirst(e.target.value)} required autoFocus /></div>
            <div className="field"><label>Last name</label><input className="input" value={last} onChange={(e) => setLast(e.target.value)} /></div>
          </div>
          <div className="field"><label>Gender</label><GenderPicker value={gender} onChange={setGender} /></div>
          <button className="btn block teal" disabled={busy || !first.trim()}>{busy ? "Setting up…" : "Continue"}</button>
          {err?.code === "NAME_MISMATCH" && (
            <button type="button" className="btn block ghost" style={{ marginTop: 10 }} onClick={() => submit(true)} disabled={busy}>
              Start a fresh tree instead
            </button>
          )}
          {me && !me.pendingProfile && (
            <p className="muted small" style={{ marginTop: 22 }}>
              <b>Expected to see your family's tree?</b> No relative has added {me.login} yet. Ask them to add it to your card before you continue, or use another account.
            </p>
          )}
          <p className="muted small" style={{ marginTop: 22 }}>Signed in as {me?.login}. <a href="#" onClick={(e) => { e.preventDefault(); logout(); }}>Use another account</a></p>
        </form>
      </section>
    </div>
  );
}
