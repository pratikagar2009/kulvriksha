import { useEffect, useRef, useState } from "react";

const SCRIPT = "https://accounts.google.com/gsi/client";

interface GoogleId {
  initialize(o: { client_id: string; callback: (r: { credential: string }) => void }): void;
  renderButton(el: HTMLElement, o: Record<string, string | number>): void;
}
declare global {
  interface Window { google?: { accounts: { id: GoogleId } } }
}

let loading: Promise<void> | null = null;
function loadGoogle() {
  loading ??= new Promise<void>((resolve, reject) => {
    const s = document.createElement("script");
    s.src = SCRIPT;
    s.async = true;
    s.onload = () => resolve();
    s.onerror = () => { loading = null; s.remove(); reject(new Error("blocked")); };
    document.head.append(s);
  });
  return loading;
}

/** Google's own sign-in button. It hands back a signed token, which the server checks. */
export function GoogleButton({ clientId, onCredential }: { clientId: string; onCredential: (credential: string) => void }) {
  const box = useRef<HTMLDivElement>(null);
  const callback = useRef(onCredential);
  callback.current = onCredential;
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let gone = false;
    loadGoogle().then(() => {
      if (gone || !box.current) return;
      const id = window.google!.accounts.id;
      id.initialize({ client_id: clientId, callback: (r) => callback.current(r.credential) });
      box.current.replaceChildren();
      id.renderButton(box.current, { theme: "outline", size: "large", text: "continue_with", shape: "pill", width: Math.min(320, box.current.clientWidth || 320) });
    }).catch(() => !gone && setFailed(true));
    return () => { gone = true; };
  }, [clientId]);

  if (failed) return <div className="error">Couldn't load Google sign-in. Check your connection or ad blocker, then reload the page.</div>;
  return <div ref={box} style={{ minHeight: 44 }} />;
}
