import type {
  AddRelativeResponse, LinkRequest, Me, Person, PersonInput, PersonSummary, Photo, Relation, Role, Tree, Visibility,
} from "./types";

export class ApiError extends Error {
  constructor(public status: number, public code: string, message: string) {
    super(message);
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (init.body && !(init.body instanceof FormData)) headers["Content-Type"] = "application/json";
  const res = await fetch(path, { credentials: "same-origin", ...init, headers: { ...headers, ...(init.headers as any) } });
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  const data = text ? JSON.parse(text) : undefined;
  if (!res.ok) {
    throw new ApiError(res.status, data?.code ?? "ERROR",
      data?.message || (res.status === 401 ? "Please log in" : res.status === 403 ? "Not allowed" : "Something went wrong"));
  }
  return data as T;
}

const json = (body: unknown) => JSON.stringify(body);

export const api = {
  loginConfig: () => request<{ googleClientId: string | null; phoneLogin: boolean }>("/api/auth/config"),
  googleLogin: (credential: string) => request<Me>("/api/auth/google", { method: "POST", body: json({ credential }) }),
  requestOtp: (phone: string) =>
    request<{ sent: boolean; phone: string; devCode?: string }>("/api/auth/otp/request", { method: "POST", body: json({ phone }) }),
  verifyOtp: (phone: string, code: string) =>
    request<Me>("/api/auth/otp/verify", { method: "POST", body: json({ phone, code }) }),
  logout: () => request<void>("/api/auth/logout", { method: "POST" }),

  me: () => request<Me>("/api/me"),
  onboard: (body: { firstName: string; lastName: string; gender: string; startFresh: boolean }) =>
    request<Me>("/api/me/onboard", { method: "POST", body: json(body) }),

  tree: (root?: number | null) => request<Tree>(`/api/tree${root ? `?root=${root}` : ""}`),
  person: (id: number) => request<Person>(`/api/persons/${id}`),
  search: (q: string) => request<PersonSummary[]>(`/api/persons/search?q=${encodeURIComponent(q)}`),
  updatePerson: (id: number, body: PersonInput) => request<Person>(`/api/persons/${id}`, { method: "PUT", body: json(body) }),
  deletePerson: (id: number) => request<void>(`/api/persons/${id}`, { method: "DELETE" }),
  addRelative: (anchorId: number, body: { relation: Relation; person?: PersonInput; existingPersonId?: number; otherParentId?: number | null; alsoParentOf?: number[] }) =>
    request<AddRelativeResponse>(`/api/persons/${anchorId}/relatives`, { method: "POST", body: json(body) }),
  sameAs: (id: number, body: { email?: string | null; phone?: string | null }) =>
    request<AddRelativeResponse>(`/api/persons/${id}/same-as`, { method: "POST", body: json(body) }),
  deleteRelationship: (id: number) => request<void>(`/api/relationships/${id}`, { method: "DELETE" }),

  photos: (personId: number) => request<Photo[]>(`/api/persons/${personId}/photos`),
  uploadPhoto: (personId: number, file: File, caption: string, visibility: Visibility, allowed: number[]) => {
    const fd = new FormData();
    fd.append("file", file);
    const params = new URLSearchParams({ caption, visibility });
    allowed.forEach((a) => params.append("allowedPersonIds", String(a)));
    return request<Photo>(`/api/persons/${personId}/photos?${params}`, { method: "POST", body: fd });
  },
  setAvatar: (personId: number, picture: Blob) => {
    const fd = new FormData();
    fd.append("file", picture, "avatar.jpg");
    return request<{ avatarUrl: string }>(`/api/persons/${personId}/avatar`, { method: "POST", body: fd });
  },
  removeAvatar: (personId: number) => request<void>(`/api/persons/${personId}/avatar`, { method: "DELETE" }),
  updatePhoto: (id: number, body: { caption?: string; visibility?: Visibility; allowedPersonIds?: number[] }) =>
    request<Photo>(`/api/photos/${id}`, { method: "PUT", body: json(body) }),
  deletePhoto: (id: number) => request<void>(`/api/photos/${id}`, { method: "DELETE" }),

  linkRequests: () => request<LinkRequest[]>("/api/link-requests"),
  pendingCount: () => request<{ count: number }>("/api/link-requests/pending-count"),
  resolveLink: (id: number, approve: boolean) =>
    request<LinkRequest>(`/api/link-requests/${id}/${approve ? "approve" : "reject"}`, { method: "POST" }),

  admin: {
    users: () => request<AdminUser[]>("/api/admin/users"),
    updateUser: (id: number, body: { role?: Role; active?: boolean }) =>
      request<AdminUser>(`/api/admin/users/${id}`, { method: "PUT", body: json(body) }),
    grants: () => request<AdminGrant[]>("/api/admin/grants"),
    addGrant: (personId: number, userId: number) =>
      request<void>("/api/admin/grants", { method: "POST", body: json({ personId, userId }) }),
    removeGrant: (personId: number, userId: number) =>
      request<void>(`/api/admin/grants/${personId}/${userId}`, { method: "DELETE" }),
    persons: (q: string) => request<AdminPerson[]>(`/api/admin/persons?q=${encodeURIComponent(q)}`),
    deletePerson: (id: number) => request<void>(`/api/admin/persons/${id}`, { method: "DELETE" }),
    merge: (keepId: number, mergeId: number) =>
      request<void>("/api/admin/persons/merge", { method: "POST", body: json({ keepId, mergeId }) }),
    audit: () => request<AdminAudit[]>("/api/admin/audit"),
  },
};

export interface AdminUser {
  id: number; login: string; role: Role; active: boolean; personId: number | null; personName: string;
  createdAt: string; lastLoginAt: string | null;
}
export interface AdminGrant { personId: number; personName: string; userId: number; userName: string; userLogin: string; createdAt: string }
export interface AdminPerson { id: number; name: string; gender: string; living: boolean | null; email: string | null; phone: string | null; claimed: boolean; placeholder: boolean; createdAt: string }
export interface AdminAudit { id: number; actor: string; action: string; entityType: string; entityId: number; details: string | null; createdAt: string }
