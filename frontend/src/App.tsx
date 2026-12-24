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
  return (
    <div className="app">
      <header className="topbar">
        <Brand />
        <nav>
          <NavLink to="/" end>Family tree</NavLink>
          <NavLink to="/requests">
            Requests{pending && pending.count > 0 && <span className="badge">{pending.count}</span>}
          </NavLink>
          {me!.role === "ADMIN" && <NavLink to="/admin">Admin</NavLink>}
        </nav>
        <div className="spacer" />
        <div className="menu">
          <button className="me-btn" style={{ background: p.gender === "FEMALE" ? "var(--female)" : p.gender === "MALE" ? "var(--male)" : "var(--other)" }}
            onClick={() => setOpen((o) => !o)} aria-label="Account menu">{initials(p)}</button>
          {open && (
            <div className="menu-pop" onMouseLeave={() => setOpen(false)}>
              <div className="who">{p.firstName} {p.lastName}<br />{me!.phone} · {me!.role.toLowerCase()}</div>
              <button onClick={() => { setOpen(false); nav(`/?focus=${p.id}`); }}>My profile</button>
              <button onClick={() => { setOpen(false); nav("/"); }}>Centre tree on me</button>
              <button onClick={logout}>Log out</button>
            </div>
          )}
        </div>
      </header>
      <main className="main">{children}</main>
    </div>
  );
}
