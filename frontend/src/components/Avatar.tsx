import { useState } from "react";
import type { Person } from "../api/types";
import { initials } from "../lib/layout";

/** The profile picture, or the initials when there is none or it can't be loaded. */
export function Avatar({ person }: { person: Person }) {
  const [failed, setFailed] = useState<string | null>(null);
  const url = person.avatarUrl;
  return (
    <div className={`avatar ${person.gender.toLowerCase()}`}>
      {url && failed !== url ? <img src={url} alt="" draggable={false} onError={() => setFailed(url)} /> : initials(person)}
    </div>
  );
}
