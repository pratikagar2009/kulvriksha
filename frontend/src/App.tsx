import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Navigate, NavLink, Route, Routes, useLocation, useNavigate } from "react-router-dom";
import { useState } from "react";
import { api, ApiError } from "./api/client";
import type { Me } from "./api/types";
import { Brand } from "./components/Brand";
import LoginPage from "./pages/LoginPage";
import OnboardingPage from "./pages/OnboardingPage";
import TreePage from "./pages/TreePage";
import RequestsPage from "./pages/RequestsPage";
import AdminPage from "./pages/AdminPage";
import { initials } from "./lib/layout";

export function useMe() {
  return useQuery<Me, ApiError>({ queryKey: ["me"], queryFn: api.me, staleTime: 60_000 });
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/welcome" element={<Guard needPerson={false}><OnboardingPage /></Guard>} />
      <Route path="/" element={<Guard><Shell><TreePage /></Shell></Guard>} />
      <Route path="/requests" element={<Guard><Shell><RequestsPage /></Shell></Guard>} />
      <Route path="/admin" element={<Guard admin><Shell><AdminPage /></Shell></Guard>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

function Guard({ children, needPerson = true, admin = false }: { children: React.ReactNode; needPerson?: boolean; admin?: boolean }) {
  const { data: me, isLoading, error } = useMe();
  const loc = useLocation();
  if (isLoading) return <div className="center">Loading your family…</div>;
  if (error?.status === 401 || !me) return <Navigate to="/login" replace state={{ from: loc.pathname + loc.search }} />;
  if (needPerson && !me.person) return <Navigate to="/welcome" replace />;
  if (!needPerson && me.person) return <Navigate to="/" replace />;
  if (admin && me.role !== "ADMIN") return <Navigate to="/" replace />;
  return <>{children}</>;
}

function Shell({ children }: { children: React.ReactNode }) {
  const { data: me } = useMe();
  const qc = useQueryClient();
  const nav = useNavigate();
  const [open, setOpen] = useState(false);
  const { data: pending } = useQuery({ queryKey: ["pending"], queryFn: api.pendingCount, refetchInterval: 60_000 });
  const p = me!.person!;
  const logout = async () => {
    await api.logout();
    qc.clear();
    nav("/login");
  };
  const links = (
    <>
      <NavLink to="/" end><NavIcon d="M9 3h6v5H9zM3 16h6v5H3zM15 16h6v5h-6zM12 8v4M6 16v-4h12v4" />Family tree</NavLink>
      <NavLink to="/requests">
        <NavIcon d="M10 14a4 4 0 0 0 6 .4l3-3a4 4 0 0 0-5.7-5.7l-1.2 1.2M14 10a4 4 0 0 0-6-.4l-3 3a4 4 0 0 0 5.7 5.7l1.2-1.2" />
        Requests{pending && pending.count > 0 && <span className="badge">{pending.count}</span>}
      </NavLink>
      {me!.role === "ADMIN" && <NavLink to="/admin"><NavIcon d="M12 3l7 3v5c0 4.5-3 8-7 10-4-2-7-5.5-7-10V6zM9 12l2 2 4-4" />Admin</NavLink>}
    </>
  );
  return (
    <div className="app">
      <header className="topbar">
        <Brand />
        <nav>{links}</nav>
        <div className="spacer" />
        <div className="menu">
          <button className="me-btn" style={{ background: p.gender === "FEMALE" ? "var(--female)" : p.gender === "MALE" ? "var(--male)" : "var(--other)" }}
            onClick={() => setOpen((o) => !o)} aria-label="Account menu" aria-expanded={open}>{initials(p)}</button>
          {open && <div className="menu-shade" onClick={() => setOpen(false)} />}
          {open && (
            <div className="menu-pop">
              <div className="who">{p.firstName} {p.lastName}<br />{me!.login} · {me!.role.toLowerCase()}</div>
              <button onClick={() => { setOpen(false); nav(`/?focus=${p.id}`); }}>My profile</button>
              <button onClick={() => { setOpen(false); nav("/"); }}>Centre tree on me</button>
              <button onClick={logout}>Log out</button>
            </div>
          )}
        </div>
      </header>
      <main className="main">{children}</main>
      {/* On phones the links move here, within reach of a thumb. */}
      <nav className="tabbar">{links}</nav>
    </div>
  );
}

function NavIcon({ d }: { d: string }) {
  return (
    <svg className="nav-ico" viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.7"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden><path d={d} /></svg>
  );
}
