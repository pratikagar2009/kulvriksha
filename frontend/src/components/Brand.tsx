import { Link } from "react-router-dom";

export function Brand({ big = false }: { big?: boolean }) {
  return (
    <Link to="/" className={`brand ${big ? "big" : ""}`} aria-label="Kulvriksha home">
      <span className="hi" lang="hi">कुलवृक्ष</span>
      <span className="en">Kulvriksha</span>
    </Link>
  );
}

export function TreeArt() {
  return (
    <svg className="tree" viewBox="0 0 200 200" aria-hidden>
      <path d="M100 195V110M100 140l-30-24M100 128l28-26M100 160l-22-12" stroke="#7a3e12" strokeWidth="7" strokeLinecap="round" fill="none" />
      <circle cx="100" cy="70" r="48" fill="#0f9d9a" />
      <circle cx="58" cy="98" r="30" fill="#ff7f6e" />
      <circle cx="145" cy="94" r="30" fill="#e0a526" />
      <circle cx="118" cy="42" r="22" fill="#0b7a78" />
    </svg>
  );
}
