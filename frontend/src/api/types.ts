export type Gender = "MALE" | "FEMALE" | "OTHER";
export type Role = "ADMIN" | "EDITOR" | "MEMBER" | "VIEWER";
export type Relation = "PARENT" | "CHILD" | "SPOUSE" | "SIBLING" | "SAME";
export type Visibility = "FAMILY" | "SELECTED" | "ONLY_ME";

export interface Person {
  id: number;
  firstName: string;
  lastName: string | null;
  gender: Gender;
  living: boolean | null;
  birthDate: string | null;
  deathDate: string | null;
  phone: string | null;
  email: string | null;
  profession: string | null;
  education: string | null;
  hobbies: string | null;
  city: string | null;
  bio: string | null;
  details: Record<string, string>;
  placeholder: boolean;
  claimed: boolean;
  canEdit: boolean;
  canDelete: boolean;
  phoneLocked: boolean;
  emailLocked: boolean;
  avatarUrl: string | null;
}

export interface PersonInput {
  firstName: string;
  lastName?: string | null;
  gender: Gender;
  living: boolean | null;
  birthDate?: string | null;
  deathDate?: string | null;
  phone?: string | null;
  email?: string | null;
  profession?: string | null;
  education?: string | null;
  hobbies?: string | null;
  city?: string | null;
  bio?: string | null;
  details?: Record<string, string>;
}

export interface Rel {
  id: number;
  type: "PARENT" | "SPOUSE";
  fromId: number;
  toId: number;
}

export interface Tree {
  rootId: number | null;
  meId: number | null;
  persons: Person[];
  relationships: Rel[];
}

export interface Me {
  userId: number;
  login: string;
  role: Role;
  person: Person | null;
  pendingProfile: boolean;
}

export interface AddRelativeResponse {
  status: "CREATED" | "LINKED" | "LINK_REQUESTED";
  personId: number | null;
  linkRequestId: number | null;
  message: string;
}

export interface Photo {
  id: number;
  personId: number;
  uploaderId: number;
  uploaderName: string;
  caption: string | null;
  visibility: Visibility;
  allowedPersonIds: number[];
  createdAt: string;
  url: string;
  mine: boolean;
  canDelete: boolean;
}

export interface LinkRequest {
  id: number;
  requesterName: string;
  anchorPersonId: number;
  anchorName: string;
  targetPersonId: number;
  targetName: string;
  relation: Relation;
  status: "PENDING" | "APPROVED" | "REJECTED";
  proposedName: string | null;
  createdAt: string;
  outgoing: boolean;
  canResolve: boolean;
}

export interface PersonSummary {
  id: number;
  name: string;
  gender: Gender;
  living: boolean | null;
}
