import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import { Brand, TreeArt } from "../components/Brand";

export default function LoginPage() {
  const [cc, setCc] = useState("+91");
  const [phone, setPhone] = useState("");
  const [step, setStep] = useState<"phone" | "code">("phone");
  const [code, setCode] = useState("");
  const [masked, setMasked] = useState("");
  const [devCode, setDevCode] = useState<string | undefined>();
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const [cooldown, setCooldown] = useState(0);
  const nav = useNavigate();
  const qc = useQueryClient();
  const codeRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (cooldown <= 0) return;
    const t = setTimeout(() => setCooldown((c) => c - 1), 1000);
    return () => clearTimeout(t);
  }, [cooldown]);

  const full = () => (phone.trim().startsWith("+") ? phone.trim() : cc + phone.replace(/\D/g, ""));

  const send = async (e?: React.FormEvent) => {
    e?.preventDefault();
    setErr(""); setBusy(true);
    try {
      const r = await api.requestOtp(full());
      setMasked(r.phone); setDevCode(r.devCode); setStep("code"); setCooldown(30);
      setTimeout(() => codeRef.current?.focus(), 50);
    } catch (e) {
      setErr((e as ApiError).message);
    } finally { setBusy(false); }
  };

  const verify = async (e?: React.FormEvent) => {
    e?.preventDefault();
    setErr(""); setBusy(true);
    try {
      const me = await api.verifyOtp(full(), code);
      qc.setQueryData(["me"], me);
      nav(me.person ? "/" : "/welcome", { replace: true });
    } catch (e) {
      setErr((e as ApiError).message);
    } finally { setBusy(false); }
  };

  return (
    <div className="auth">
      <section className="auth-hero">
        <div>
          <Brand big />
          <div className="tagline" lang="hi">जड़ों से जुड़ें</div>
          <div className="sub">Your family's living tree. See every branch of your lineage, with you at the centre. Private to your family.</div>
        </div>
        <TreeArt />
      </section>
      <section className="auth-form">
        <div className="auth-card">
          {step === "phone" ? (
            <form onSubmit={send}>
              <h2>Welcome</h2>
              <p className="lead">Log in with your mobile number. We'll text you a one-time code.</p>
              {err && <div className="error">{err}</div>}
              <div className="field">
                <label htmlFor="phone">Mobile number</label>
                <div className="phone-row">
                  <input className="input cc" value={cc} onChange={(e) => setCc(e.target.value)} aria-label="Country code" />
                  <input id="phone" className="input" inputMode="tel" autoComplete="tel-national" placeholder="98765 43210"
                    value={phone} onChange={(e) => setPhone(e.target.value)} autoFocus required />
                </div>
              </div>
              <button className="btn block teal" disabled={busy || phone.replace(/\D/g, "").length < 6}>
                {busy ? "Sending…" : "Send code"}
              </button>
            </form>
          ) : (
            <form onSubmit={verify}>
              <h2>Enter code</h2>
              <p className="lead">We sent a 6-digit code to {masked}.</p>
              {devCode && <div className="notice">Dev mode: your code is <b>{devCode}</b></div>}
              {err && <div className="error">{err}</div>}
              <div className="field">
                <label htmlFor="code">One-time code</label>
                <input id="code" ref={codeRef} className="input otp-input" inputMode="numeric" autoComplete="one-time-code"
                  maxLength={6} value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ""))} required />
              </div>
              <button className="btn block teal" disabled={busy || code.length !== 6}>{busy ? "Verifying…" : "Verify & continue"}</button>
              <div className="row" style={{ marginTop: 14 }}>
                <button type="button" className="btn ghost small" onClick={() => { setStep("phone"); setCode(""); setErr(""); }}>Change number</button>
                <button type="button" className="btn ghost small" disabled={cooldown > 0 || busy} onClick={() => send()}>
                  {cooldown > 0 ? `Resend in ${cooldown}s` : "Resend code"}
                </button>
              </div>
            </form>
          )}
          <p className="muted small" style={{ marginTop: 28 }}>
            If a relative has already added your number to the family tree, you'll see that tree with you at the centre.
          </p>
        </div>
      </section>
    </div>
  );
}
