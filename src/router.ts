import { useEffect, useMemo, useState } from "react";

export type Page =
  | { name: "home" }
  | { name: "shop"; category?: string; q?: string }
  | { name: "product"; id: number }
  | { name: "cart" }
  | { name: "checkout" }
  | { name: "done" }
  | { name: "login"; next?: Page; notice?: string }
  | { name: "orders" };

/** Hash routes (#/shop?category=Pants, #/product/3, ...) so reload and the browser Back button work. */
export function parseHash(hash: string): Page {
  const raw = hash.replace(/^#/, "") || "/";
  const [path, qs = ""] = raw.split("?");
  const params = new URLSearchParams(qs);
  const seg = path.split("/").filter(Boolean);
  switch (seg[0]) {
    case "shop":
      return { name: "shop", category: params.get("category") ?? undefined, q: params.get("q") ?? undefined };
    case "product":
      return { name: "product", id: Number(seg[1]) };
    case "cart":
    case "checkout":
    case "done":
    case "orders":
      return { name: seg[0] };
    case "login": {
      const next = params.get("next");
      return { name: "login", next: next ? parseHash(next) : undefined, notice: params.get("notice") ?? undefined };
    }
    default:
      return { name: "home" };
  }
}

export function toHash(p: Page): string {
  switch (p.name) {
    case "home":
      return "#/";
    case "shop": {
      const params = new URLSearchParams();
      if (p.category) params.set("category", p.category);
      if (p.q) params.set("q", p.q);
      const qs = params.toString();
      return "#/shop" + (qs ? "?" + qs : "");
    }
    case "product":
      return "#/product/" + p.id;
    case "login": {
      const params = new URLSearchParams();
      if (p.next) params.set("next", toHash(p.next));
      if (p.notice) params.set("notice", p.notice);
      const qs = params.toString();
      return "#/login" + (qs ? "?" + qs : "");
    }
    default:
      return "#/" + p.name;
  }
}

export function useHashPage(): [Page, (p: Page, replace?: boolean) => void] {
  const [hash, setHash] = useState(() => window.location.hash);
  useEffect(() => {
    const onChange = () => {
      setHash(window.location.hash);
      window.scrollTo({ top: 0 });
    };
    window.addEventListener("hashchange", onChange);
    return () => window.removeEventListener("hashchange", onChange);
  }, []);
  const navigate = (p: Page, replace = false) => {
    const h = toHash(p);
    window.scrollTo({ top: 0 });
    if (replace) {
      window.history.replaceState(null, "", h);
      setHash(h);
    } else if (h !== (window.location.hash || "#/")) {
      window.location.hash = h;
    }
  };
  return [useMemo(() => parseHash(hash), [hash]), navigate];
}
