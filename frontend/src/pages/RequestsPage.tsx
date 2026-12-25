import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "../api/client";
import type { LinkRequest } from "../api/types";

const REL: Record<string, string> = { PARENT: "parent", CHILD: "child", SPOUSE: "spouse", SIBLING: "sibling" };

export function LinkRequestList({ items }: { items: LinkRequest[] }) {
  const qc = useQueryClient();
  const m = useMutation({
    mutationFn: ({ id, approve }: { id: number; approve: boolean }) => api.resolveLink(id, approve),
    onSuccess: () => { ["link-requests", "pending", "tree"].forEach((k) => qc.invalidateQueries({ queryKey: [k] })); },
    onError: (e: ApiError) => alert(e.message),
  });
  if (!items.length) return <p className="muted">Nothing here.</p>;
  return (
    <>
      {items.map((r) => (
        <div className="card req" key={r.id}>
          <div>
            <div>
              {r.relation === "SAME" ? (
                <><b>{r.requesterName}</b> says <b>{r.targetName}</b> and <b>{r.proposedName}</b> in their tree are the same person.</>
              ) : (<>
              <b>{r.requesterName}</b> says <b>{r.targetName}</b> is the <b>{REL[r.relation]}</b> of <b>{r.anchorName}</b>
              {r.proposedName && r.proposedName.trim() !== r.targetName && <span className="muted"> (they entered “{r.proposedName.trim()}”)</span>}.
              </>)}
            </div>
            <div className="muted small" style={{ marginTop: 4 }}>
              {new Date(r.createdAt).toLocaleString()} · {r.outgoing ? "Sent by you" : r.relation === "SAME" ? "Approving joins the two cards and the two family trees" : "Approving joins the two family trees"}
            </div>
          </div>
          <div className="actions" style={{ flexShrink: 0 }}>
            {r.canResolve ? (
              <>
                <button className="btn teal small" disabled={m.isPending} onClick={() => m.mutate({ id: r.id, approve: true })}>Approve</button>
                <button className="btn ghost small" disabled={m.isPending} onClick={() => m.mutate({ id: r.id, approve: false })}>Reject</button>
              </>
            ) : (
              <span className={`pill ${r.status === "APPROVED" ? "ok" : r.status === "REJECTED" ? "bad" : "warn"}`}>{r.status.toLowerCase()}</span>
            )}
          </div>
        </div>
      ))}
    </>
  );
}

export default function RequestsPage() {
  const { data, isLoading } = useQuery({ queryKey: ["link-requests"], queryFn: api.linkRequests });
  const incoming = (data ?? []).filter((r) => r.canResolve);
  const rest = (data ?? []).filter((r) => !r.canResolve);
  return (
    <div className="page">
      <div className="page-inner">
        <h1>Tree link requests</h1>
        <p className="muted" style={{ marginTop: -8, marginBottom: 22 }}>
          When someone in another family tree adds a relative with an email or phone number that's already in your tree, the trees don't merge until
          that person's profile owner approves.
        </p>
        {isLoading ? <p className="muted">Loading…</p> : (
          <>
            <h3>Waiting for you</h3>
            <LinkRequestList items={incoming} />
            <h3 style={{ marginTop: 28 }}>History</h3>
            <LinkRequestList items={rest} />
          </>
        )}
      </div>
    </div>
  );
}
