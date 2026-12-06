import { useEffect, useMemo, useRef, useState } from "react";
import Admin from "./Admin";
import { useHashPage, type Page } from "./router";
import { usePersistentState } from "./storage";
import * as api from "./api";
import { available, inCart, priceLines, toLines } from "./api";
import { categories, formatVND, products, setProducts, type Product } from "./catalog";
import { statusMeta, type CartItem, type Shipping, type ImportRecord, type Order, type OrderStatus, type Stock } from "./types";

interface User {
  name: string;
  email: string;
  role: "customer" | "admin";
}

/* ---------- Garment illustration (placeholder until real product photos) ---------- */
const shapes: Record<string, string> = {
  "T-Shirts": "M30 14 L10 28 L18 44 L28 40 L28 106 L72 106 L72 40 L82 44 L90 28 L70 14 Q50 28 30 14Z",
  "Shirts": "M32 12 L10 28 L16 48 L28 44 L28 108 L72 108 L72 44 L84 48 L90 28 L68 12 L50 30Z M50 30 L50 108",
  "Pants": "M28 10 L72 10 L78 110 L56 110 L50 44 L44 110 L22 110Z",
  "Dresses": "M36 10 L64 10 L68 38 L86 110 L14 110 L32 38Z",
  "Jackets": "M32 12 L8 30 L12 78 L26 76 L26 108 L74 108 L74 76 L88 78 L92 30 L68 12 L50 24Z M50 24 L50 108",
  "Sweats": "M36 16 L12 30 L8 80 L22 82 L24 108 L76 108 L78 82 L92 80 L88 30 L64 16 Q50 26 36 16Z M45 26 L45 44 M55 26 L55 44 M26 100 L74 100",
  "Knitwear": "M38 14 L14 26 L6 84 L20 86 L26 52 L26 108 L74 108 L74 52 L80 86 L94 84 L86 26 L62 14 Q50 24 38 14Z M34 34 L34 100 M42 34 L42 100 M50 34 L50 100 M58 34 L58 100 M66 34 L66 100",
  "Skirts": "M34 12 L66 12 L68 22 L88 112 L12 112 L32 22Z M32 22 L68 22 M42 22 L34 112 M50 22 L50 112 M58 22 L66 112",
  "Shorts": "M26 14 L74 14 L84 82 L54 82 L50 44 L46 82 L16 82Z M26 22 L74 22 M50 22 L50 44",
};

function Garment({ category, color }: { category: string; color: string }) {
  return (
    <svg viewBox="0 0 100 120" className="h-4/5 drop-shadow-[0_10px_14px_rgba(0,0,0,0.12)]">
      <path d={shapes[category]} fill={color} stroke="rgba(0,0,0,0.25)" strokeWidth="0.8" strokeLinejoin="round" fillRule="evenodd" />
    </svg>
  );
}

/** Real product photo from /public/products/<id>.jpg (main colour only). Falls back to the drawing when the photo is missing or another colour is shown. */
function ProductImage({ p, color }: { p: Product; color?: string }) {
  const [failedId, setFailedId] = useState<number | null>(null);
  const hex = color ?? p.color;
  const isMainColor = hex.toLowerCase() === p.color.toLowerCase();
  if (!isMainColor || failedId === p.id) return <Garment category={p.category} color={hex} />;
  return <img src={`/products/${p.id}.jpg`} alt={p.name} onError={() => setFailedId(p.id)} className="size-full object-cover" />;
}

/* ---------- Icons ---------- */
const Icon = ({ d, className = "size-5" }: { d: string; className?: string }) => (
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" className={className}>
    <path d={d} />
  </svg>
);
const icons = {
  bag: "M6 7h12l1 13H5L6 7Z M9 7a3 3 0 0 1 6 0",
  search: "M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14Z M20 20l-4-4",
  user: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z M4 21c0-4 4-6 8-6s8 2 8 6",
  heart: "M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.5A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11Z",
  arrow: "M5 12h14 M13 6l6 6-6 6",
  back: "M19 12H5 M11 6l-6 6 6 6",
  trash: "M4 7h16 M9 7V4h6v3 M6 7l1 13h10l1-13",
  check: "M5 12l5 5 9-10",
  truck: "M2 7h11v9H2z M13 10h5l3 3v3h-8 M6 19a1.5 1.5 0 1 0 0-.1 M17 19a1.5 1.5 0 1 0 0-.1",
  refresh: "M20 11a8 8 0 0 0-14-4L4 9 M4 4v5h5 M4 13a8 8 0 0 0 14 4l2-2 M20 20v-5h-5",
  shield: "M12 3l8 3v6c0 5-4 8-8 9-4-1-8-4-8-9V6l8-3Z",
};

/* ---------- Product card ---------- */
function ProductCard({ p, go }: { p: Product; go: (pg: Page) => void }) {
  return (
    <button onClick={() => go({ name: "product", id: p.id })} className="group text-left">
      <div className="relative flex aspect-[4/5] items-center justify-center overflow-hidden bg-[#ebe5d9] transition-colors group-hover:bg-[#e3dccd]">
        <div className="flex size-full items-center justify-center transition-transform duration-500 group-hover:scale-105">
          <ProductImage p={p} color={p.color} />
        </div>
        {p.isNew && <span className="absolute left-3 top-3 bg-ink px-2 py-1 text-[10px] font-medium uppercase tracking-widest text-paper">New</span>}
        {p.oldPrice && <span className="absolute left-3 top-3 bg-clay px-2 py-1 text-[10px] font-medium uppercase tracking-widest text-white">-{Math.round((1 - p.price / p.oldPrice) * 100)}%</span>}
        <span className="absolute inset-x-3 bottom-3 translate-y-2 bg-paper/95 py-2 text-center text-xs font-medium opacity-0 transition-all group-hover:translate-y-0 group-hover:opacity-100">View details</span>
      </div>
      <div className="mt-3 flex items-start justify-between gap-3">
        <div>
          <p className="text-sm">{p.name}</p>
          <div className="mt-1.5 flex gap-1">
            {p.colors.map((c) => (
              <span key={c.name} className="size-3 rounded-full border border-black/15" style={{ background: c.hex }} />
            ))}
          </div>
        </div>
        <div className="text-right text-sm">
          <p className="font-medium">{formatVND(p.price)}</p>
          {p.oldPrice && <p className="text-xs text-black/40 line-through">{formatVND(p.oldPrice)}</p>}
        </div>
      </div>
    </button>
  );
}

/* ---------- Size guide ---------- */
function SizeGuide({ onClose }: { onClose: () => void }) {
  const rows = [["S", "150–160", "42–50", "82–88"], ["M", "158–166", "50–58", "88–94"], ["L", "164–172", "58–66", "94–100"], ["XL", "170–178", "66–76", "100–106"]];
  return (
    <div onClick={onClose} className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-6">
      <div onClick={(e) => e.stopPropagation()} role="dialog" aria-label="Size guide" className="w-full max-w-md bg-paper p-7">
        <div className="flex items-center justify-between"><h2 className="font-serif text-2xl">Size guide</h2><button onClick={onClose} aria-label="Close"><Icon d="M6 6l12 12 M18 6L6 18" /></button></div>
        <table className="mt-5 w-full text-sm">
          <thead className="border-b border-black/15 text-left text-xs uppercase tracking-widest text-black/50"><tr><th className="py-2 font-normal">Size</th><th className="font-normal">Height (cm)</th><th className="font-normal">Weight (kg)</th><th className="font-normal">Chest (cm)</th></tr></thead>
          <tbody>{rows.map((r) => <tr key={r[0]} className="border-b border-black/5"><td className="py-2.5 font-medium">{r[0]}</td>{r.slice(1).map((c) => <td key={c}>{c}</td>)}</tr>)}</tbody>
        </table>
        <p className="mt-4 text-xs text-black/50">Measurements are a guide only. If you are between two sizes, choose the larger one for a relaxed fit.</p>
      </div>
    </div>
  );
}

/* ---------- Header / Footer ---------- */
function Header({ go, count, user, onLogout }: { go: (p: Page) => void; count: number; user: User | null; onLogout: () => void }) {
  const [menu, setMenu] = useState(false);
  const [searching, setSearching] = useState(false);
  const [term, setTerm] = useState("");
  const search = (e: React.FormEvent) => {
    e.preventDefault();
    go({ name: "shop", q: term.trim() });
    setSearching(false);
  };
  return (
    <>
      <div className="bg-ink py-2 text-center text-xs tracking-wide text-paper">Free shipping on orders over 500,000₫ · 30-day returns</div>
      <header className="sticky top-0 z-30 border-b border-black/10 bg-paper/90 backdrop-blur">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-6">
          <nav className="hidden flex-1 gap-7 text-sm md:flex">
            <button onClick={() => go({ name: "shop" })} className="hover:text-clay">Shop</button>
            <button onClick={() => go({ name: "shop", category: "Shirts" })} className="hover:text-clay">Shirts</button>
            <button onClick={() => go({ name: "shop", category: "Pants" })} className="hover:text-clay">Pants</button>
            <button onClick={() => go({ name: "shop", category: "Jackets" })} className="hover:text-clay">Jackets</button>
          </nav>
          <button onClick={() => go({ name: "home" })} className="font-serif text-2xl tracking-tight">noma<span className="text-clay">.</span></button>
          <div className="flex flex-1 items-center justify-end gap-4">
            <button aria-label="Search" onClick={() => setSearching(!searching)}><Icon d={searching ? "M6 6l12 12 M18 6L6 18" : icons.search} /></button>
            {user ? (
              <div className="relative">
                <button aria-label="Account" onClick={() => setMenu(!menu)} className="flex size-8 items-center justify-center rounded-full bg-ink text-xs font-medium uppercase text-paper">{user.name.trim()[0]}</button>
                {menu && (
                  <div className="absolute right-0 top-11 w-56 border border-black/10 bg-paper p-2 text-sm shadow-xl">
                    <div className="border-b border-black/10 px-3 pb-3 pt-2"><p className="font-medium">{user.name}</p><p className="truncate text-xs text-black/55">{user.email}</p></div>
                    <button onClick={() => { setMenu(false); go({ name: "orders" }); }} className="w-full px-3 py-2 text-left hover:bg-black/5">My orders</button>
                    <button onClick={() => { setMenu(false); onLogout(); }} className="w-full px-3 py-2 text-left text-red-600 hover:bg-black/5">Log out</button>
                  </div>
                )}
              </div>
            ) : (
              <button onClick={() => go({ name: "login" })} className="flex items-center gap-1.5 text-sm hover:text-clay"><Icon d={icons.user} /><span className="hidden sm:inline">Log in</span></button>
            )}
            <button aria-label="Cart" onClick={() => go({ name: "cart" })} className="relative">
              <Icon d={icons.bag} />
              {count > 0 && <span className="absolute -right-2 -top-2 flex size-4 items-center justify-center rounded-full bg-clay text-[10px] text-white">{count}</span>}
            </button>
          </div>
        </div>
        {searching && (
          <form onSubmit={search} className="border-t border-black/10">
            <div className="mx-auto flex max-w-7xl items-center gap-3 px-6 py-3">
              <Icon d={icons.search} className="size-5 text-black/40" />
              <input autoFocus value={term} onChange={(e) => setTerm(e.target.value)} placeholder="Search shirts, jeans, hoodies…" className="flex-1 bg-transparent py-1 outline-none placeholder:text-black/40" />
              <button className="text-sm underline underline-offset-4 hover:text-clay">Search</button>
            </div>
            <div className="mx-auto flex max-w-7xl flex-wrap gap-2 px-6 pb-3 text-xs">
              {["Shirt", "Jeans", "Hoodie", "Skirt", "Bomber"].map((k) => (
                <button type="button" key={k} onClick={() => { setTerm(k); go({ name: "shop", q: k }); setSearching(false); }} className="border border-black/15 px-3 py-1 hover:border-ink">{k}</button>
              ))}
            </div>
          </form>
        )}
      </header>
    </>
  );
}

function Footer({ go }: { go: (p: Page) => void }) {
  const [guide, setGuide] = useState(false);
  const [mail, setMail] = useState("");
  const [subscribed, setSubscribed] = useState(false);
  return (
    <footer className="mt-24 bg-ink text-paper">
      <div className="mx-auto grid max-w-7xl gap-10 px-6 py-14 md:grid-cols-4">
        <div className="md:col-span-2">
          <p className="font-serif text-3xl">noma<span className="text-clay">.</span></p>
          <p className="mt-3 max-w-sm text-sm text-paper/60">Minimal clothing, honest materials, made to be worn for more than one season.</p>
          {subscribed ? (
            <p className="mt-6 text-sm text-paper/80">Thank you! Offers will be sent to {mail}.</p>
          ) : (
            <form onSubmit={(e) => { e.preventDefault(); if (/^\S+@\S+\.\S+$/.test(mail)) setSubscribed(true); }} className="mt-6 flex max-w-sm border-b border-paper/30">
              <input type="email" required value={mail} onChange={(e) => setMail(e.target.value)} placeholder="Email for offers" className="flex-1 bg-transparent py-2 text-sm outline-none placeholder:text-paper/40" />
              <button className="text-sm">Subscribe</button>
            </form>
          )}
        </div>
        <div className="text-sm text-paper/70">
          <p className="mb-3 text-paper">Support</p>
          <button onClick={() => setGuide(true)} className="block py-1 hover:text-white">Size guide</button><button onClick={() => go({ name: "orders" })} className="block py-1 hover:text-white">Track my order</button>
        </div>
        <div className="text-sm text-paper/70">
          <p className="mb-3 text-paper">Contact</p>
          <p className="py-1">hello@noma.vn</p><p className="py-1">1900 1234</p><p className="py-1">Mon – Sat, 9:00 – 18:00</p>
        </div>
      </div>
      <div className="border-t border-paper/10 py-5 text-center text-xs text-paper/40">© 2025 noma. Course project.</div>
      {guide && <SizeGuide onClose={() => setGuide(false)} />}
    </footer>
  );
}

/* ---------- Pages ---------- */
function Home({ go }: { go: (p: Page) => void }) {
  const arrivals = products.filter((p) => p.isNew).concat(products.filter((p) => !p.isNew)).slice(0, 4);
  return (
    <>
      <section className="mx-auto grid max-w-7xl items-stretch gap-0 md:grid-cols-2">
        <div className="flex flex-col justify-center px-6 py-16 md:py-24 md:pr-16">
          <p className="mb-5 text-xs font-medium uppercase tracking-[0.25em] text-clay">Summer 2025 Collection</p>
          <h1 className="font-serif text-5xl leading-[1.05] md:text-7xl">Light as<br />linen on a<br /><em className="text-clay">morning.</em></h1>
          <p className="mt-6 max-w-md text-black/60">Minimal designs in earthy tones and breathable fabrics for long days.</p>
          <div className="mt-9 flex flex-wrap gap-3">
            <button onClick={() => go({ name: "shop" })} className="flex items-center gap-2 bg-ink px-7 py-3.5 text-sm text-paper transition hover:bg-clay">Shop now <Icon d={icons.arrow} className="size-4" /></button>
            <button onClick={() => go({ name: "shop", category: "Shirts" })} className="border border-ink px-7 py-3.5 text-sm transition hover:bg-ink hover:text-paper">Shop shirts</button>
          </div>
        </div>
        <div className="relative min-h-[420px] overflow-hidden md:min-h-[640px]">
          <img src="/hero.jpg" alt="Model wearing a linen shirt and wide-leg trousers" className="absolute inset-0 size-full object-cover object-top" />
        </div>
      </section>

      <section className="mx-auto mt-20 max-w-7xl px-6">
        <h2 className="mb-8 font-serif text-3xl">Shop by category</h2>
        <div className="grid grid-cols-2 gap-3 md:grid-cols-4 lg:grid-cols-7">
          {categories.map((c) => {
            const sample = products.find((p) => p.category === c);
            if (!sample) return null;
            return (
              <button key={c} onClick={() => go({ name: "shop", category: c })} className="group relative flex aspect-[3/4] items-center justify-center overflow-hidden bg-[#ebe5d9]">
                <div className="flex size-full items-center justify-center transition-transform duration-500 group-hover:scale-110"><ProductImage p={sample} color={sample.color} /></div>
                <span className="absolute inset-x-0 bottom-0 flex items-center justify-between bg-gradient-to-t from-black/40 to-transparent p-4 text-sm text-white">{c}<Icon d={icons.arrow} className="size-4" /></span>
              </button>
            );
          })}
        </div>
      </section>

      <section className="mx-auto mt-24 max-w-7xl px-6">
        <div className="mb-8 flex items-end justify-between">
          <h2 className="font-serif text-3xl">New arrivals</h2>
          <button onClick={() => go({ name: "shop" })} className="text-sm underline underline-offset-4 hover:text-clay">View all</button>
        </div>
        <div className="grid grid-cols-2 gap-x-4 gap-y-10 md:grid-cols-4">{arrivals.map((p) => <ProductCard key={p.id} p={p} go={go} />)}</div>
      </section>

      <section className="mx-auto mt-24 grid max-w-7xl gap-6 px-6 md:grid-cols-3">
        {[
          [icons.truck, "Fast delivery", "2–4 days nationwide, free over 500,000₫"],
          [icons.refresh, "30-day returns", "Not happy? Exchange the size or get a refund easily"],
          [icons.shield, "Secure payment", "COD, bank transfer, e-wallets"],
        ].map(([d, t, s]) => (
          <div key={t} className="flex gap-4 border border-black/10 p-6">
            <Icon d={d} className="size-7 shrink-0 text-clay" />
            <div><p className="font-medium">{t}</p><p className="mt-1 text-sm text-black/55">{s}</p></div>
          </div>
        ))}
      </section>
    </>
  );
}

function Shop({ initial, initialQ, go }: { initial?: string; initialQ?: string; go: (p: Page) => void }) {
  const maxLimit = useMemo(() => Math.max(1000000, ...products.map((p) => p.price)), []);
  const [cat, setCat] = useState<string>(initial ?? "All");
  const [sort, setSort] = useState("new");
  const [max, setMax] = useState(maxLimit);
  const [q, setQ] = useState(initialQ ?? "");
  const list = useMemo(() => {
    let l = products.filter((p) => (cat === "All" || p.category === cat) && p.price <= max && (p.name + " " + p.category).toLowerCase().includes(q.trim().toLowerCase()));
    if (sort === "asc") l = [...l].sort((a, b) => a.price - b.price);
    if (sort === "desc") l = [...l].sort((a, b) => b.price - a.price);
    return l;
  }, [cat, sort, max, q]);

  return (
    <div className="mx-auto max-w-7xl px-6 py-10">
      <p className="text-xs text-black/50"><button onClick={() => go({ name: "home" })} className="hover:text-ink">Home</button> / Shop</p>
      <h1 className="mt-2 font-serif text-4xl">{q.trim() ? `Results for "${q.trim()}"` : cat === "All" ? "All products" : cat}</h1>
      <div className="mt-10 grid gap-10 md:grid-cols-[220px_1fr]">
        <aside className="space-y-8 text-sm">
          <div>
            <p className="mb-3 text-xs font-medium uppercase tracking-widest">Search</p>
            <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Product name…" className="w-full border border-black/20 bg-transparent px-3 py-2 outline-none focus:border-ink" />
          </div>
          <div>
            <p className="mb-3 text-xs font-medium uppercase tracking-widest">Category</p>
            <div className="flex flex-wrap gap-2 md:flex-col md:gap-0">
              {["All", ...categories].map((c) => (
                <button key={c} onClick={() => setCat(c)} className={`px-3 py-1.5 text-left md:px-0 ${cat === c ? "font-medium text-clay" : "text-black/60 hover:text-ink"} max-md:border max-md:border-black/15`}>{c}</button>
              ))}
            </div>
          </div>
          <div>
            <p className="mb-3 flex justify-between text-xs font-medium uppercase tracking-widest"><span>Max price</span><span className="normal-case tracking-normal text-black/60">{formatVND(max)}</span></p>
            <input type="range" min={200000} max={maxLimit} step={50000} value={max} onChange={(e) => setMax(+e.target.value)} className="w-full accent-[#b5654a]" />
          </div>
        </aside>
        <div>
          <div className="mb-6 flex items-center justify-between text-sm">
            <span className="text-black/55">{list.length} products</span>
            <select value={sort} onChange={(e) => setSort(e.target.value)} className="border border-black/20 bg-transparent px-3 py-2 outline-none">
              <option value="new">Newest</option><option value="asc">Price: low to high</option><option value="desc">Price: high to low</option>
            </select>
          </div>
          {list.length === 0 ? (
            <p className="py-20 text-center text-black/50">No matching products found.</p>
          ) : (
            <div className="grid grid-cols-2 gap-x-4 gap-y-10 lg:grid-cols-3">{list.map((p) => <ProductCard key={p.id} p={p} go={go} />)}</div>
          )}
        </div>
      </div>
    </div>
  );
}

function ProductDetail({ id, go, add, stock, items }: { id: number; go: (p: Page) => void; add: (i: CartItem) => boolean; stock: Stock; items: CartItem[] }) {
  const p = products.find((x) => x.id === id)!;
  const [size, setSize] = useState("");
  const [color, setColor] = useState(p.colors[0]?.name ?? "");
  const [qty, setQty] = useState(1);
  const [err, setErr] = useState(false);
  const [added, setAdded] = useState(false);
  const [guide, setGuide] = useState(false);
  const hex = p.colors.find((c) => c.name === color)?.hex ?? p.color;
  const related = products.filter((x) => x.category === p.category && x.id !== p.id).concat(products.filter((x) => x.category !== p.category)).slice(0, 4);

  const left = size ? available(stock, p.id, size) - inCart(items, p.id, size) : 0;
  const submit = () => {
    if (!size) return setErr(true);
    if (qty > left) return;
    if (!add({ product: p, size, color, qty })) return;
    setAdded(true);
    setTimeout(() => setAdded(false), 1800);
  };

  return (
    <div className="mx-auto max-w-7xl px-6 py-10">
      <button onClick={() => go({ name: "shop", category: p.category })} className="mb-6 flex items-center gap-2 text-sm text-black/60 hover:text-ink"><Icon d={icons.back} className="size-4" /> {p.category}</button>
      <div className="grid gap-12 md:grid-cols-2">
        <div className="grid grid-cols-[72px_1fr] gap-3">
          <div className="space-y-3">
            {[0, 1, 2].map((i) => <div key={i} className={`flex aspect-square items-center justify-center bg-[#ebe5d9] ${i === 0 ? "ring-1 ring-ink" : "opacity-60"}`}><ProductImage p={p} color={hex} /></div>)}
          </div>
          <div className="flex aspect-[4/5] items-center justify-center bg-[#ebe5d9] transition-colors"><ProductImage p={p} color={hex} /></div>
        </div>
        <div className="md:pt-4">
          <p className="text-xs uppercase tracking-widest text-clay">{p.category}</p>
          <h1 className="mt-2 font-serif text-4xl">{p.name}</h1>
          <p className="mt-4 flex items-baseline gap-3 text-xl">{formatVND(p.price)}{p.oldPrice && <span className="text-sm text-black/40 line-through">{formatVND(p.oldPrice)}</span>}</p>
          <p className="mt-5 max-w-md text-black/65">{p.description}</p>

          <p className="mb-3 mt-8 text-xs font-medium uppercase tracking-widest">Color: <span className="font-normal normal-case tracking-normal text-black/60">{color}</span></p>
          <div className="flex gap-3">
            {p.colors.map((c) => (
              <button key={c.name} aria-label={c.name} onClick={() => setColor(c.name)} className={`size-9 rounded-full border border-black/15 ring-offset-2 ring-offset-paper ${color === c.name ? "ring-1 ring-ink" : ""}`} style={{ background: c.hex }} />
            ))}
          </div>

          <p className="mb-3 mt-7 flex justify-between text-xs font-medium uppercase tracking-widest"><span>Size</span><button onClick={() => setGuide(true)} className="font-normal normal-case tracking-normal underline">Size chart</button></p>
          <div className="flex gap-2">
            {p.sizes.map((s) => {
              const out = (stock[p.id]?.[s] ?? 0) <= 0;
              return (
                <button key={s} disabled={out} onClick={() => { setSize(s); setErr(false); setQty(1); }} className={`h-11 w-14 border text-sm transition ${out ? "cursor-not-allowed border-black/10 text-black/25 line-through" : size === s ? "border-ink bg-ink text-paper" : "border-black/20 hover:border-ink"}`}>{s}</button>
              );
            })}
          </div>
          {err && <p className="mt-2 text-sm text-red-600">Please select a size.</p>}
          {size && (left > 0
            ? <p className={`mt-2 text-sm ${left <= 5 ? "text-amber-700" : "text-black/50"}`}>{left <= 5 ? `Only ${left} left` : `${left} in stock`}</p>
            : <p className="mt-2 text-sm text-red-600">You have added the maximum available stock to your cart.</p>)}

          <div className="mt-8 flex gap-3">
            <div className="flex h-12 items-center border border-black/20">
              <button onClick={() => setQty(Math.max(1, qty - 1))} className="w-10 text-lg">−</button>
              <span className="w-8 text-center text-sm">{qty}</span>
              <button onClick={() => setQty(Math.min(Math.max(left, 1), qty + 1))} disabled={!size || qty >= left} className="w-10 text-lg disabled:text-black/25">+</button>
            </div>
            <button onClick={submit} disabled={!!size && left <= 0} className={`h-12 flex-1 text-sm text-paper transition disabled:cursor-not-allowed disabled:bg-black/30 ${added ? "bg-emerald-700" : "bg-ink hover:bg-clay"}`}>{added ? "Added to cart" : "Add to cart"}</button>
          </div>

          <ul className="mt-8 space-y-3 border-t border-black/10 pt-6 text-sm text-black/65">
            <li className="flex gap-3"><Icon d={icons.truck} className="size-5 text-clay" /> Delivery in 2–4 days, free over 500,000₫</li>
            <li className="flex gap-3"><Icon d={icons.refresh} className="size-5 text-clay" /> Free returns within 30 days</li>
          </ul>
        </div>
      </div>
      {guide && <SizeGuide onClose={() => setGuide(false)} />}
      <h2 className="mb-8 mt-24 font-serif text-3xl">You may also like</h2>
      <div className="grid grid-cols-2 gap-x-4 gap-y-10 md:grid-cols-4">{related.map((r) => <ProductCard key={r.id} p={r} go={go} />)}</div>
    </div>
  );
}

function Cart({ items, setItems, stock, go }: { items: CartItem[]; setItems: (i: CartItem[]) => void; stock: Stock; go: (p: Page) => void }) {
  // Display only: the controller recalculates the real total when the order is placed.
  const { subtotal, shipping: ship } = priceLines(toLines(items));
  const upd = (idx: number, qty: number) => {
    const it = items[idx];
    const others = inCart(items, it.product.id, it.size) - it.qty;
    const max = Math.max(1, available(stock, it.product.id, it.size) - others);
    setItems(items.map((x, i) => (i === idx ? { ...x, qty: Math.min(max, Math.max(1, qty)) } : x)));
  };

  if (!items.length)
    return (
      <div className="mx-auto max-w-md px-6 py-28 text-center">
        <Icon d={icons.bag} className="mx-auto size-12 text-black/30" />
        <h1 className="mt-5 font-serif text-3xl">Your cart is empty</h1>
        <p className="mt-2 text-black/55">Pick a few pieces you love.</p>
        <button onClick={() => go({ name: "shop" })} className="mt-7 bg-ink px-7 py-3.5 text-sm text-paper hover:bg-clay">Continue shopping</button>
      </div>
    );

  return (
    <div className="mx-auto max-w-7xl px-6 py-10">
      <h1 className="font-serif text-4xl">Cart <span className="text-lg text-black/40">({items.length})</span></h1>
      <div className="mt-10 grid gap-12 lg:grid-cols-[1fr_380px]">
        <div className="divide-y divide-black/10 border-y border-black/10">
          {items.map((it, i) => (
            <div key={i} className="flex gap-5 py-6">
              <div className="flex h-32 w-24 shrink-0 items-center justify-center bg-[#ebe5d9]"><ProductImage p={it.product} color={it.product.colors.find((c) => c.name === it.color)?.hex ?? it.product.color} /></div>
              <div className="flex flex-1 flex-col justify-between">
                <div className="flex justify-between gap-4">
                  <div><p>{it.product.name}</p><p className="mt-1 text-sm text-black/55">{it.color} · Size {it.size}</p>{inCart(items, it.product.id, it.size) >= available(stock, it.product.id, it.size) && <p className="mt-1 text-xs text-amber-700">Maximum available stock reached ({available(stock, it.product.id, it.size)})</p>}</div>
                  <p className="text-sm font-medium">{formatVND(it.product.price * it.qty)}</p>
                </div>
                <div className="flex items-center justify-between">
                  <div className="flex h-9 items-center border border-black/20 text-sm">
                    <button onClick={() => upd(i, it.qty - 1)} className="w-8">−</button><span className="w-7 text-center">{it.qty}</span><button onClick={() => upd(i, it.qty + 1)} disabled={inCart(items, it.product.id, it.size) >= available(stock, it.product.id, it.size)} className="w-8 disabled:text-black/25">+</button>
                  </div>
                  <button onClick={() => setItems(items.filter((_, k) => k !== i))} className="flex items-center gap-1.5 text-sm text-black/50 hover:text-red-600"><Icon d={icons.trash} className="size-4" /> Remove</button>
                </div>
              </div>
            </div>
          ))}
        </div>
        <aside className="h-fit bg-[#ebe5d9] p-7">
          <h2 className="font-serif text-2xl">Order summary</h2>
          <dl className="mt-6 space-y-3 text-sm">
            <div className="flex justify-between"><dt className="text-black/60">Subtotal</dt><dd>{formatVND(subtotal)}</dd></div>
            <div className="flex justify-between"><dt className="text-black/60">Shipping</dt><dd>{ship ? formatVND(ship) : "Free"}</dd></div>
            <div className="flex justify-between border-t border-black/15 pt-4 text-base font-medium"><dt>Total</dt><dd>{formatVND(subtotal + ship)}</dd></div>
          </dl>
          <button onClick={() => go({ name: "checkout" })} className="mt-7 w-full bg-ink py-3.5 text-sm text-paper hover:bg-clay">Proceed to checkout</button>
          <button onClick={() => go({ name: "shop" })} className="mt-3 w-full text-center text-sm underline underline-offset-4">Continue shopping</button>
        </aside>
      </div>
    </div>
  );
}

function Field({ label, ...rest }: { label: string } & React.InputHTMLAttributes<HTMLInputElement>) {
  return (
    <label className="block text-sm">
      <span className="mb-1.5 block text-black/60">{label}</span>
      <input {...rest} className="w-full border border-black/20 bg-white/50 px-3.5 py-3 outline-none focus:border-ink" />
    </label>
  );
}

function Checkout({ items, user, go, onDone }: { items: CartItem[]; user: User; go: (p: Page) => void; onDone: (pay: string, shipping: Shipping, requestId: string) => Promise<string | null> }) {
  const [pay, setPay] = useState("cod");
  const [f, setF] = useState<Shipping>({ name: user.name, phone: "", email: user.email, address: "", district: "", city: "" });
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const requestId = useRef(`${Date.now()}-${Math.random().toString(36).slice(2)}`); // same key for retries => never a duplicate order
  // Display only: the controller recalculates the real total when the order is placed.
  const { subtotal, shipping: ship } = priceLines(toLines(items));
  const bind = (k: keyof Shipping) => ({ value: f[k], onChange: (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value }) });
  useEffect(() => {
    if (!items.length && !busy) go({ name: "cart" });
  }, [items.length, busy]);
  if (!items.length && !busy) return null;
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return; // lock while the request is in flight
    setBusy(true);
    setErr("");
    const error = await onDone(pay, f, requestId.current);
    if (error) { setErr(error); setBusy(false); }
  };
  return (
    <form onSubmit={submit} className="mx-auto max-w-7xl px-6 py-10">
      <button type="button" onClick={() => go({ name: "cart" })} className="mb-6 flex items-center gap-2 text-sm text-black/60 hover:text-ink"><Icon d={icons.back} className="size-4" /> Back to cart</button>
      <h1 className="font-serif text-4xl">Checkout</h1>
      <div className="mt-10 grid gap-12 lg:grid-cols-[1fr_380px]">
        <div className="space-y-10">
          <section>
            <h2 className="mb-5 text-xs font-medium uppercase tracking-widest">1. Shipping information</h2>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Full name" {...bind("name")} /><Field label="Phone number" type="tel" placeholder="0901234567" {...bind("phone")} />
              <div className="sm:col-span-2"><Field label="Email" type="email" {...bind("email")} /></div>
              <div className="sm:col-span-2"><Field label="Address" placeholder="Street address" {...bind("address")} /></div>
              <Field label="District" {...bind("district")} /><Field label="City / Province" {...bind("city")} />
            </div>
          </section>
          <section>
            <h2 className="mb-5 text-xs font-medium uppercase tracking-widest">2. Payment method</h2>
            <div className="space-y-3">
              {[["cod", "Cash on delivery (COD)"], ["bank", "Bank transfer"], ["wallet", "E-wallet (Momo / ZaloPay)"]].map(([v, l]) => (
                <label key={v} className={`flex cursor-pointer items-center gap-3 border p-4 text-sm ${pay === v ? "border-ink bg-white/60" : "border-black/20"}`}>
                  <input type="radio" name="pay" checked={pay === v} onChange={() => setPay(v)} className="accent-[#1f1d1a]" />{l}
                </label>
              ))}
            </div>
          </section>
          {err && <p className="border-l-2 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-700">{err}</p>}
        </div>
        <aside className="h-fit bg-[#ebe5d9] p-7">
          <h2 className="font-serif text-2xl">Your order</h2>
          <div className="mt-5 space-y-4">
            {items.map((it, i) => (
              <div key={i} className="flex items-center gap-3 text-sm">
                <div className="flex h-16 w-12 items-center justify-center bg-paper"><ProductImage p={it.product} color={it.product.colors.find((c) => c.name === it.color)?.hex ?? it.product.color} /></div>
                <div className="flex-1"><p>{it.product.name}</p><p className="text-xs text-black/55">{it.color} · {it.size} · x{it.qty}</p></div>
                <p>{formatVND(it.product.price * it.qty)}</p>
              </div>
            ))}
          </div>
          <dl className="mt-6 space-y-3 border-t border-black/15 pt-5 text-sm">
            <div className="flex justify-between"><dt className="text-black/60">Subtotal</dt><dd>{formatVND(subtotal)}</dd></div>
            <div className="flex justify-between"><dt className="text-black/60">Shipping</dt><dd>{ship ? formatVND(ship) : "Free"}</dd></div>
            <div className="flex justify-between pt-2 text-base font-medium"><dt>Total</dt><dd>{formatVND(subtotal + ship)}</dd></div>
          </dl>
          <button disabled={busy} className="mt-7 flex w-full items-center justify-center gap-2 bg-ink py-3.5 text-sm text-paper hover:bg-clay disabled:cursor-wait disabled:bg-black/50">
            {busy && <span className="size-4 animate-spin rounded-full border-2 border-paper/40 border-t-paper" />}{busy ? "Placing order…" : "Place order"}
          </button>
        </aside>
      </div>
    </form>
  );
}

function Done({ id, go }: { id: string; go: (p: Page) => void }) {
  return (
    <div className="mx-auto max-w-md px-6 py-28 text-center">
      <div className="mx-auto flex size-16 items-center justify-center rounded-full bg-emerald-700 text-white"><Icon d={icons.check} className="size-8" /></div>
      <h1 className="mt-6 font-serif text-4xl">Thank you!</h1>
      <p className="mt-3 text-black/60">Order <b>#{id}</b> has been received. We will contact you to confirm shortly.</p>
      <div className="mt-8 flex justify-center gap-3">
        <button onClick={() => go({ name: "orders" })} className="bg-ink px-6 py-3.5 text-sm text-paper hover:bg-clay">View orders</button>
        <button onClick={() => go({ name: "home" })} className="border border-ink px-6 py-3.5 text-sm hover:bg-ink hover:text-paper">Back to home</button>
      </div>
    </div>
  );
}

function Orders({ orders, onCancel, go }: { orders: Order[]; onCancel: (id: string) => Promise<string | null>; go: (p: Page) => void }) {
  const [confirm, setConfirm] = useState<string | null>(null);
  const [cancelErr, setCancelErr] = useState("");
  const pays: Record<string, string> = { cod: "COD", bank: "Bank transfer", wallet: "E-wallet" };
  return (
    <div className="mx-auto max-w-4xl px-6 py-10">
      <h1 className="font-serif text-4xl">My orders</h1>
      {cancelErr && <p className="mt-4 border-l-2 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-700">{cancelErr}</p>}
      {orders.length === 0 ? (
        <div className="py-24 text-center">
          <p className="text-black/55">You have no orders yet.</p>
          <button onClick={() => go({ name: "shop" })} className="mt-6 bg-ink px-7 py-3.5 text-sm text-paper hover:bg-clay">Start shopping</button>
        </div>
      ) : (
        <div className="mt-8 space-y-5">
          {orders.map((o) => (
            <div key={o.id} className="border border-black/10 bg-white/40">
              <div className="flex flex-wrap items-center justify-between gap-3 border-b border-black/10 px-5 py-4 text-sm">
                <div><p className="font-medium">#{o.id}</p><p className="text-xs text-black/50">{o.date} · {pays[o.pay]}</p><p className="mt-1 text-xs text-black/50">Ship to: {o.shipping.name} · {o.shipping.phone} · {o.shipping.address}, {o.shipping.district}, {o.shipping.city}</p></div>
                <span className={`px-3 py-1 text-xs ${statusMeta[o.status].cls}`}>{statusMeta[o.status].label}</span>
              </div>
              <div className="divide-y divide-black/5 px-5">
                {o.items.map((it, i) => (
                  <div key={i} className={`flex items-center gap-4 py-4 text-sm ${o.status === "cancelled" ? "opacity-50" : ""}`}>
                    <div className="flex h-16 w-12 items-center justify-center bg-[#ebe5d9]"><ProductImage p={it.product} color={it.product.colors.find((c) => c.name === it.color)?.hex ?? it.product.color} /></div>
                    <div className="flex-1"><p>{it.product.name}</p><p className="text-xs text-black/55">{it.color} · Size {it.size} · x{it.qty}</p></div>
                    <p>{formatVND(it.product.price * it.qty)}</p>
                  </div>
                ))}
              </div>
              <div className="flex items-center justify-between border-t border-black/10 px-5 py-4 text-sm">
                <p>Total: <b className="text-base">{formatVND(o.total)}</b></p>
                {o.status === "pending" && (
                  confirm === o.id ? (
                    <div className="flex items-center gap-3">
                      <span className="text-black/60">Cancel this order?</span>
                      <button onClick={async () => { setConfirm(null); setCancelErr((await onCancel(o.id)) ?? ""); }} className="bg-red-600 px-4 py-2 text-white hover:bg-red-700">Confirm cancel</button>
                      <button onClick={() => setConfirm(null)} className="border border-black/20 px-4 py-2">Keep order</button>
                    </div>
                  ) : (
                    <button onClick={() => setConfirm(o.id)} className="border border-red-600 px-4 py-2 text-red-600 transition hover:bg-red-600 hover:text-white">Cancel order</button>
                  )
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

function Login({ notice, onAuth, go }: { notice?: string; onAuth: (u: User) => void; go: (p: Page) => void }) {
  const [mode, setMode] = useState<"login" | "register">("login");
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [pw, setPw] = useState("");
  const [pw2, setPw2] = useState("");
  const [show, setShow] = useState(false);
  const [err, setErr] = useState("");

  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    if (!/^\S+@\S+\.\S+$/.test(email)) return setErr("Invalid email address.");
    if (pw.length < 6) return setErr("Password must be at least 6 characters.");
    if (mode === "register") {
      if (!name.trim()) return setErr("Please enter your full name.");
      if (pw !== pw2) return setErr("Passwords do not match.");
    }
    setErr("");
    setBusy(true);
    try {
      // The server checks the password and duplicate emails; the UI only shows its answer.
      onAuth(mode === "register" ? await api.register(name.trim(), email.trim(), pw) : await api.login(email.trim(), pw));
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : "Something went wrong. Please try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="mx-auto grid min-h-[calc(100vh-104px)] max-w-7xl md:grid-cols-2">
      <div className="relative hidden overflow-hidden md:block">
        <img src="/hero.jpg" alt="" className="absolute inset-0 size-full object-cover object-top" />
        <div className="absolute inset-0 bg-gradient-to-t from-black/50 to-transparent" />
        <p className="absolute bottom-10 left-10 max-w-xs font-serif text-3xl leading-tight text-white">Dress well, <em>dress to last</em>, every day.</p>
      </div>
      <div className="flex items-center justify-center px-6 py-14">
        <form onSubmit={submit} className="w-full max-w-sm">
          <h1 className="font-serif text-4xl">{mode === "login" ? "Welcome back" : "Create an account"}</h1>
          <p className="mt-2 text-sm text-black/55">{mode === "login" ? "Log in to track orders and check out faster." : "Get member offers and save your shipping details."}</p>

          <p className="mt-3 text-xs text-black/40">Demo admin: admin@noma.vn / admin123</p>
          {notice && <p className="mt-5 border-l-2 border-clay bg-clay/10 px-3 py-2 text-sm">{notice}</p>}

          <div className="mt-8 grid grid-cols-2 border-b border-black/15 text-sm">
            {(["login", "register"] as const).map((m) => (
              <button type="button" key={m} onClick={() => { setMode(m); setErr(""); }} className={`-mb-px border-b-2 py-3 ${mode === m ? "border-ink font-medium" : "border-transparent text-black/50"}`}>{m === "login" ? "Log in" : "Register"}</button>
            ))}
          </div>

          <div className="mt-7 space-y-4">
            {mode === "register" && <Field label="Full name" value={name} onChange={(e) => setName(e.target.value)} />}
            <Field label="Email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} />
            <div className="relative">
              <Field label="Password" type={show ? "text" : "password"} value={pw} onChange={(e) => setPw(e.target.value)} />
              <button type="button" onClick={() => setShow(!show)} className="absolute bottom-3 right-3.5 text-xs text-black/50 hover:text-ink">{show ? "Hide" : "Show"}</button>
            </div>
            {mode === "register" && <Field label="Confirm password" type="password" value={pw2} onChange={(e) => setPw2(e.target.value)} />}
          </div>
          {err && <p className="mt-4 border-l-2 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-700">{err}</p>}

          <button disabled={busy} className="mt-7 w-full bg-ink py-3.5 text-sm text-paper transition hover:bg-clay disabled:cursor-wait disabled:bg-black/50">{busy ? "Please wait…" : mode === "login" ? "Log in" : "Create account"}</button>
          <button type="button" onClick={() => go({ name: "home" })} className="mt-4 w-full text-center text-sm text-black/55 underline underline-offset-4 hover:text-ink">Continue as guest</button>
        </form>
      </div>
    </div>
  );
}

/* ---------- App ---------- */
export default function App() {
  const [page, navigate] = useHashPage();
  const go = (p: Page) => navigate(p);
  // Only the login session and the carts live in the browser. Catalog, stock, orders and imports
  // always come from the Java Controller (the token is kept in api.ts).
  const [user, setUser] = usePersistentState<User | null>("noma_session_v3", null);
  const [carts, setCarts] = usePersistentState<Record<string, CartItem[]>>("noma_carts_v3", {});
  const [orders, setOrders] = useState<Order[]>([]);
  const [stock, setStock] = useState<Stock>({});
  const [imports, setImports] = useState<ImportRecord[]>([]);
  const [lastOrder, setLastOrder] = useState("");
  const [pending, setPending] = useState<CartItem | null>(null);
  const [ready, setReady] = useState(false);
  const [loadError, setLoadError] = useState("");

  const message = (e: unknown) => (e instanceof Error ? e.message : "Something went wrong. Please try again.");

  const loadCatalog = async () => {
    const list = await api.fetchProducts();
    setProducts(list);
    setStock(Object.fromEntries(list.map((p) => [p.id, p.stock ?? {}])) as Stock);
  };
  const loadAccountData = async (u: User | null) => {
    if (!u) {
      setOrders([]);
      setImports([]);
    } else if (u.role === "admin") {
      const [o, i] = await Promise.all([api.adminOrders(), api.adminImports()]);
      setOrders(o);
      setImports(i);
    } else {
      setOrders(await api.myOrders());
    }
  };
  const refresh = () => Promise.all([loadAccountData(user), loadCatalog()]).catch(() => {});
  const boot = async () => {
    setLoadError("");
    try {
      await loadCatalog();
      setReady(true);
    } catch (e) {
      setLoadError(message(e));
    }
  };

  useEffect(() => {
    api.setOnUnauthorized(() => setUser(null)); // session expired or server restarted: back to guest
    void boot();
  }, []);
  useEffect(() => {
    if (ready) loadAccountData(user).catch(() => {});
  }, [ready, user?.email, user?.role]);

  // The cart belongs to the account (keyed by email) so it follows the user across reloads.
  const items = user ? carts[user.email] ?? [] : [];
  const updateCart = (fn: (cur: CartItem[]) => CartItem[]) => user && setCarts((c) => ({ ...c, [user.email]: fn(c[user.email] ?? []) }));
  const setItems = (next: CartItem[]) => updateCart(() => next);

  // Route guards: ordering and order history need an account; unknown products fall back to the shop.
  let view: Page = page;
  if (!user && page.name === "checkout") view = { name: "login", next: page, notice: "Please log in to place an order." };
  if (!user && page.name === "orders") view = { name: "login", next: page, notice: "Please log in to view your orders." };
  if (page.name === "product" && !products.some((p) => p.id === page.id)) view = { name: "shop" };
  if (page.name === "done" && !lastOrder) view = { name: "home" };

  // Customer cancel and admin status change both go to the server, which enforces the workflow,
  // the ownership check and the stock restore. Returns an error message or null.
  const updateStatus = async (id: string, status: OrderStatus, actor: "admin" | "customer" = "admin"): Promise<string | null> => {
    try {
      if (actor === "customer") await api.cancelOrder(id);
      else await api.setStatus(id, status);
    } catch (e) {
      void refresh();
      return message(e);
    }
    await refresh();
    return null;
  };
  const importStock = async (rec: Omit<ImportRecord, "id" | "date">): Promise<string | null> => {
    try {
      await api.createImport(rec);
    } catch (e) {
      return message(e);
    }
    await refresh();
    return null;
  };
  // Only ids, quantities and form data are sent; the server prices the order and checks stock.
  const placeOrder = async (pay: string, shipping: Shipping, requestId: string): Promise<string | null> => {
    try {
      const order = await api.placeOrder({ requestId, pay, lines: toLines(items), shipping });
      setLastOrder(order.id);
      setItems([]);
      await refresh();
      navigate({ name: "done" }, true);
      return null;
    } catch (e) {
      void refresh();
      return message(e);
    }
  };
  const mergeLine = (cur: CartItem[], it: CartItem) => {
    const i = cur.findIndex((x) => x.product.id === it.product.id && x.size === it.size && x.color === it.color);
    const qty = Math.min(it.qty, available(stock, it.product.id, it.size) - inCart(cur, it.product.id, it.size));
    if (qty <= 0) return cur;
    return i >= 0 ? cur.map((x, k) => (k === i ? { ...x, qty: x.qty + qty } : x)) : [...cur, { ...it, qty }];
  };
  const addToCart = (it: CartItem) => updateCart((cur) => mergeLine(cur, it));
  // The cart belongs to an account, so guests are sent to log in first; their selection is kept and added afterwards.
  const add = (it: CartItem): boolean => {
    if (!user) {
      setPending(it);
      navigate({ name: "login", next: { name: "product", id: it.product.id }, notice: "Please log in to add items to your cart." });
      return false;
    }
    addToCart(it);
    return true;
  };
  const count = items.reduce((s, i) => s + i.qty, 0);
  const logout = () => {
    void api.logout();
    setUser(null);
    go({ name: "home" });
  };

  if (!ready)
    return (
      <div className="grid min-h-screen place-items-center px-6 text-center">
        {loadError ? (
          <div className="max-w-md">
            <h1 className="font-serif text-3xl">Cannot reach the server</h1>
            <p className="mt-3 text-black/60">{loadError}</p>
            <button onClick={() => void boot()} className="mt-6 bg-ink px-7 py-3.5 text-sm text-paper hover:bg-clay">Try again</button>
          </div>
        ) : (
          <p className="text-sm text-black/50">Loading…</p>
        )}
      </div>
    );

  if (user?.role === "admin")
    return <Admin adminName={user.name} orders={orders} stock={stock} imports={imports} onUpdateStatus={updateStatus} onImport={importStock} onLogout={logout} />;

  return (
    <div className="flex min-h-screen flex-col">
      <Header go={go} count={count} user={user} onLogout={logout} />
      <main className="flex-1">
        {view.name === "home" && <Home go={go} />}
        {view.name === "shop" && <Shop key={(view.category ?? "all") + "|" + (view.q ?? "")} initial={view.category} initialQ={view.q} go={go} />}
        {view.name === "product" && <ProductDetail key={view.id} id={view.id} go={go} add={add} stock={stock} items={items} />}
        {view.name === "cart" && <Cart items={items} setItems={setItems} stock={stock} go={go} />}
        {view.name === "checkout" && user && <Checkout items={items} user={user} go={go} onDone={placeOrder} />}
        {view.name === "done" && <Done id={lastOrder} go={go} />}
        {view.name === "orders" && user && <Orders orders={orders.filter((o) => o.customer.email === user.email)} go={go} onCancel={(id) => updateStatus(id, "cancelled", "customer")} />}
        {view.name === "login" && <Login notice={view.notice} go={go} onAuth={(u) => { setUser(u); if (pending) { setCarts((c) => ({ ...c, [u.email]: mergeLine(c[u.email] ?? [], pending) })); setPending(null); } navigate(view.next ?? { name: "home" }, true); }} />}
      </main>
      <Footer go={go} />
    </div>
  );
}
