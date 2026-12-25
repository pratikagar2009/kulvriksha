import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { Me } from "../api/types";
import { GoogleButton } from "../components/GoogleButton";
import { Brand, TreeArt } from "../components/Brand";

export default function LoginPage() {
  const { data: config, error: configError } = useQuery({ queryKey: ["login-config"], queryFn: api.loginConfig, staleTime: Infinity });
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

  const contact = !config?.phoneLogin ? "email" : config.googleClientId ? "email or mobile number" : "mobile number";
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

  const enter = (me: Me) => {
    qc.setQueryData(["me"], me);
    nav(me.person ? "/" : "/welcome", { replace: true });
  };

  const google = async (credential: string) => {
    setErr(""); setBusy(true);
    try {
      enter(await api.googleLogin(credential));
    } catch (e) {
      setErr((e as ApiError).message);
    } finally { setBusy(false); }
  };

  const verify = async (e?: React.FormEvent) => {
    e?.preventDefault();
    setErr(""); setBusy(true);
    try {
      enter(await api.verifyOtp(full(), code));
    } catch (e) {
      setErr((e as ApiError).message);
    } finally { setBusy(false); }
  };

  return (
    <div className="auth">
      <section className="auth-hero">
        <div>
          <Brand big />
          <div className="tagline" lang="hi">पीढ़ियाँ अनेक, परिवार एक</div>
          <div className="sub">Keep your family's names, relationships and photos together in one tree. Private to your family.</div>
        </div>
        <TreeArt />
      </section>
      <section className="auth-form">
        <div className="auth-card">
          {step === "phone" && (
            <>
              <h2>Welcome</h2>
              <p className="lead">{config?.googleClientId ? "Sign in with your Google account to continue." : "Sign in with your mobile number to continue."}</p>
              {(err || configError) && <div className="error">{err || configError?.message}</div>}
              {config?.googleClientId && <GoogleButton clientId={config.googleClientId} onCredential={google} />}
              {config?.googleClientId && config.phoneLogin && <p className="muted small" style={{ margin: "18px 0" }}>or use your mobile number</p>}
            </>
          )}
          {!config?.phoneLogin ? null : step === "phone" ? (
            <form onSubmit={send}>
              <div className="field">
                <label htmlFor="phone">Mobile number</label>
                <div className="phone-row">
                  <input className="input cc" value={cc} onChange={(e) => setCc(e.target.value)} aria-label="Country code" />
                  <input id="phone" className="input" inputMode="tel" autoComplete="tel-national" placeholder="98765 43210"
                    value={phone} onChange={(e) => setPhone(e.target.value)} required />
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
          {config && step === "phone" && (
            <div className="muted small auth-help">
              <p><b>Has a relative added you?</b> Sign in with the {contact} they saved for you, then enter your name to join their tree.</p>
              <p><b>Starting from scratch?</b> Sign in and create your own tree. You can connect it to a relative's tree later, once they approve.</p>
            </div>
          )}
        </div>
      </section>
    </div>
  );
}
