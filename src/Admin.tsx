import { useEffect, useState } from "react";
import { formatVND, products } from "./catalog";
import { statusMeta, type ImportRecord, type Order, type OrderStatus, type Stock } from "./types";

interface Props {
  adminName: string;
  orders: Order[];
  stock: Stock;
  imports: ImportRecord[];
  onUpdateStatus: (id: string, status: OrderStatus) => Promise<string | null>;
  onImport: (rec: Omit<ImportRecord, "id" | "date">) => Promise<string | null>;
  onLogout: () => void;
}

type Tab = "orders" | "stock" | "import" | "history";
const SIZES = ["S", "M", "L", "XL"];
const LOW = 5;

const nav: { id: Tab; label: string; d: string }[] = [
  { id: "orders", label: "Orders", d: "M6 7h12l1 13H5L6 7Z M9 7a3 3 0 0 1 6 0" },
  { id: "stock", label: "Stock", d: "M3 8l9-5 9 5v8l-9 5-9-5V8Z M3 8l9 5 9-5 M12 13v8" },
  { id: "import", label: "Import stock", d: "M12 3v12 M7 10l5 5 5-5 M4 20h16" },
  { id: "history", label: "Import history", d: "M12 7v5l3 2 M4 12a8 8 0 1 0 3-6.2 M4 4v4h4" },
];

const nextStep: Partial<Record<OrderStatus, { to: OrderStatus; label: string }>> = {
  pending: { to: "confirmed", label: "Confirm order" },
  confirmed: { to: "shipping", label: "Hand to carrier" },
  shipping: { to: "delivered", label: "Mark as delivered" },
};

const Svg = ({ d, className = "size-5" }: { d: string; className?: string }) => (
  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" className={className}>
    <path d={d} />
  </svg>
);

const prodName = (id: number) => products.find((p) => p.id === id)?.name ?? `Product #${id}`;
const sum = (o: Record<string, number>) => Object.values(o).reduce((a, b) => a + b, 0);

function Stat({ label, value, tone = "" }: { label: string; value: string | number; tone?: string }) {
  return (
    <div className="border border-black/10 bg-white/50 p-5">
      <p className="text-xs uppercase tracking-widest text-black/50">{label}</p>
      <p className={`mt-2 font-serif text-3xl ${tone}`}>{value}</p>
    </div>
  );
}

/* ---------- Orders: update status ---------- */
function OrdersTab({ orders, onUpdateStatus }: Pick<Props, "orders" | "onUpdateStatus">) {
  const [filter, setFilter] = useState<OrderStatus | "all">("all");
  const [open, setOpen] = useState<string | null>(null);
  const [ask, setAsk] = useState<string | null>(null);
  const [msg, setMsg] = useState("");
  const update = async (id: string, to: OrderStatus) => setMsg((await onUpdateStatus(id, to)) ?? "");
  const list = orders.filter((o) => filter === "all" || o.status === filter);
  const count = (s: OrderStatus) => orders.filter((o) => o.status === s).length;

  return (
    <>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <Stat label="Pending" value={count("pending")} tone="text-amber-700" />
        <Stat label="Processing / shipping" value={count("confirmed") + count("shipping")} />
        <Stat label="Delivered" value={count("delivered")} tone="text-emerald-700" />
        <Stat label="Revenue (delivered)" value={formatVND(orders.filter((o) => o.status === "delivered").reduce((s, o) => s + o.total, 0))} />
      </div>

      {msg && <p className="mt-6 border-l-2 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-700">{msg}</p>}
      <div className="mt-8 flex flex-wrap gap-2 text-sm">
        {(["all", "pending", "confirmed", "shipping", "delivered", "cancelled"] as const).map((s) => (
          <button key={s} onClick={() => setFilter(s)} className={`border px-4 py-1.5 ${filter === s ? "border-ink bg-ink text-paper" : "border-black/20 hover:border-ink"}`}>
            {s === "all" ? `All (${orders.length})` : `${statusMeta[s].label} (${count(s)})`}
          </button>
        ))}
      </div>

      <div className="mt-5 border border-black/10 bg-white/50">
        <div className="hidden grid-cols-[110px_1.4fr_100px_130px_130px_1.3fr] gap-4 border-b border-black/10 px-5 py-3 text-xs uppercase tracking-widest text-black/50 lg:grid">
          <span>Order</span><span>Customer</span><span>Date</span><span>Total</span><span>Status</span><span className="text-right">Update</span>
        </div>
        {list.length === 0 && <p className="py-14 text-center text-sm text-black/50">No orders.</p>}
        {list.map((o) => {
          const step = nextStep[o.status];
          const canCancel = o.status === "pending" || o.status === "confirmed";
          return (
            <div key={o.id} className="border-b border-black/5 last:border-0">
              <div className="grid items-center gap-3 px-5 py-4 text-sm lg:grid-cols-[110px_1.4fr_100px_130px_130px_1.3fr] lg:gap-4">
                <button onClick={() => setOpen(open === o.id ? null : o.id)} className="flex items-center gap-1.5 text-left font-medium hover:text-clay">
                  <Svg d={open === o.id ? "M6 15l6-6 6 6" : "M6 9l6 6 6-6"} className="size-4" />#{o.id}
                </button>
                <div><p>{o.customer.name}</p><p className="text-xs text-black/50">{o.customer.email}</p></div>
                <span className="text-black/60">{o.date}</span>
                <span>{formatVND(o.total)}</span>
                <span><span className={`inline-block px-3 py-1 text-xs ${statusMeta[o.status].cls}`}>{statusMeta[o.status].label}</span></span>
                <div className="flex flex-wrap justify-start gap-2 lg:justify-end">
                  {ask === o.id ? (
                    <>
                      <button onClick={() => { update(o.id, "cancelled"); setAsk(null); }} className="bg-red-600 px-3 py-2 text-xs text-white">Confirm cancel</button>
                      <button onClick={() => setAsk(null)} className="border border-black/20 px-3 py-2 text-xs">No</button>
                    </>
                  ) : (
                    <>
                      {step && <button onClick={() => update(o.id, step.to)} className="bg-ink px-3 py-2 text-xs text-paper hover:bg-clay">{step.label}</button>}
                      {canCancel && <button onClick={() => setAsk(o.id)} className="border border-red-600 px-3 py-2 text-xs text-red-600 hover:bg-red-600 hover:text-white">Cancel order</button>}
                      {!step && !canCancel && <span className="text-xs text-black/40">Closed</span>}
                    </>
                  )}
                </div>
              </div>
              {open === o.id && (
                <div className="bg-black/[0.03] px-5 py-4 text-sm">
                  <p className="mb-2 text-xs uppercase tracking-widest text-black/50">Products</p>
                  {o.items.map((it, i) => (
                    <div key={i} className="flex justify-between py-1.5">
                      <span>{it.product.name} <span className="text-black/50">· {it.color} · {it.size} · x{it.qty}</span></span>
                      <span>{formatVND(it.product.price * it.qty)}</span>
                    </div>
                  ))}
                  <p className="mb-1 mt-4 text-xs uppercase tracking-widest text-black/50">Shipping</p>
                  <p>{o.shipping.name} · {o.shipping.phone}{o.shipping.email && ` · ${o.shipping.email}`}</p>
                  <p className="text-black/65">{o.shipping.address}, {o.shipping.district}, {o.shipping.city}</p>
                  <p className="mt-2 text-xs text-black/50">Payment: {({ cod: "COD", bank: "Bank transfer", wallet: "E-wallet" } as Record<string, string>)[o.pay]}</p>
                </div>
              )}
            </div>
          );
        })}
      </div>
    </>
  );
}

/* ---------- Stock: view ---------- */
function StockTab({ stock, go }: { stock: Stock; go: (t: Tab) => void }) {
  const [q, setQ] = useState("");
  const [only, setOnly] = useState(false);
  const cells = products.flatMap((p) => SIZES.map((s) => stock[p.id]?.[s] ?? 0));
  const total = cells.reduce((a, b) => a + b, 0);
  const low = cells.filter((n) => n > 0 && n <= LOW).length;
  const out = cells.filter((n) => n === 0).length;
  const value = products.reduce((s, p) => s + sum(stock[p.id] ?? {}) * p.price, 0);
  const rows = products.filter((p) => p.name.toLowerCase().includes(q.toLowerCase())).filter((p) => !only || SIZES.some((s) => (stock[p.id]?.[s] ?? 0) <= LOW));

  return (
    <>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <Stat label="Total units" value={total} />
        <Stat label="Stock value (retail)" value={formatVND(value)} />
        <Stat label="Low-stock sizes" value={low} tone="text-amber-700" />
        <Stat label="Sold-out sizes" value={out} tone="text-red-600" />
      </div>
      <div className="mt-8 flex flex-wrap items-center justify-between gap-3 text-sm">
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search products…" className="w-64 border border-black/20 bg-transparent px-3 py-2 outline-none focus:border-ink" />
        <label className="flex items-center gap-2 text-black/65"><input type="checkbox" checked={only} onChange={(e) => setOnly(e.target.checked)} className="accent-[#1f1d1a]" /> Low stock only (≤ {LOW})</label>
      </div>
      <div className="mt-4 overflow-x-auto border border-black/10 bg-white/50">
        <table className="w-full min-w-[640px] text-sm">
          <thead className="border-b border-black/10 text-left text-xs uppercase tracking-widest text-black/50">
            <tr><th className="px-5 py-3 font-normal">Product</th>{SIZES.map((s) => <th key={s} className="px-3 py-3 text-center font-normal">{s}</th>)}<th className="px-3 py-3 text-center font-normal">Total</th><th className="px-5 py-3" /></tr>
          </thead>
          <tbody>
            {rows.map((p) => (
              <tr key={p.id} className="border-b border-black/5 last:border-0">
                <td className="px-5 py-3.5"><div className="flex items-center gap-3"><span className="size-4 rounded-full border border-black/15" style={{ background: p.color }} /><div><p>{p.name}</p><p className="text-xs text-black/45">{p.category}</p></div></div></td>
                {SIZES.map((s) => {
                  const n = stock[p.id]?.[s] ?? 0;
                  return <td key={s} className="px-3 py-3.5 text-center"><span className={`inline-block min-w-9 px-2 py-1 text-xs ${n === 0 ? "bg-red-100 text-red-700" : n <= LOW ? "bg-amber-100 text-amber-800" : "bg-black/5"}`}>{n}</span></td>;
                })}
                <td className="px-3 py-3.5 text-center font-medium">{sum(stock[p.id] ?? {})}</td>
                <td className="px-5 py-3.5 text-right"><button onClick={() => go("import")} className="text-xs underline underline-offset-4 hover:text-clay">Restock</button></td>
              </tr>
            ))}
            {rows.length === 0 && <tr><td colSpan={7} className="py-12 text-center text-black/50">No matching products.</td></tr>}
          </tbody>
        </table>
      </div>
      <p className="mt-3 flex gap-4 text-xs text-black/50"><span><i className="mr-1 inline-block size-2 bg-red-200" />Sold out</span><span><i className="mr-1 inline-block size-2 bg-amber-200" />Low stock</span></p>
    </>
  );
}

/* ---------- Import stock ---------- */
function ImportTab({ stock, onImport, go }: Pick<Props, "stock" | "onImport"> & { go: (t: Tab) => void }) {
  const [pid, setPid] = useState(products[0]?.id ?? 0);
  useEffect(() => {
    if (!products.some((p) => p.id === pid) && products.length > 0) setPid(products[0].id);
  }, [pid]);
  const [qty, setQty] = useState<Record<string, string>>({});
  const [supplier, setSupplier] = useState("");
  const [cost, setCost] = useState("");
  const [err, setErr] = useState("");
  const [ok, setOk] = useState(false);
  const [busy, setBusy] = useState(false);
  const nums = Object.fromEntries(SIZES.map((s) => [s, Math.max(0, parseInt(qty[s] || "0") || 0)]));
  const totalQty = sum(nums);
  const totalCost = totalQty * (parseInt(cost) || 0);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (busy) return;
    setOk(false);
    if (totalQty === 0) return setErr("Enter a quantity for at least one size.");
    if (!supplier.trim()) return setErr("Please enter a supplier.");
    if (!(parseInt(cost) > 0)) return setErr("Unit cost must be greater than 0.");
    setErr("");
    setBusy(true);
    const error = await onImport({ productId: pid, qty: Object.fromEntries(Object.entries(nums).filter(([, n]) => n > 0)), supplier: supplier.trim(), unitCost: parseInt(cost) });
    setBusy(false);
    if (error) return setErr(error);
    setQty({});
    setCost("");
    setOk(true);
  };

  return (
    <div className="grid gap-8 lg:grid-cols-[1fr_340px]">
      <form onSubmit={submit} className="border border-black/10 bg-white/50 p-7">
        <h2 className="font-serif text-2xl">New stock import</h2>
        {products.length === 0 && (
          <p className="mt-4 border-l-2 border-amber-600 bg-amber-50 px-3 py-2 text-sm text-amber-800">No products found in the database. Run <code>database/seed.sql</code> first.</p>
        )}
        <label className="mt-6 block text-sm">
          <span className="mb-1.5 block text-black/60">Product</span>
          <select value={pid} onChange={(e) => { setPid(+e.target.value); setOk(false); }} className="w-full border border-black/20 bg-transparent px-3.5 py-3 outline-none focus:border-ink">
            {products.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
          </select>
        </label>

        <p className="mb-2 mt-6 text-sm text-black/60">Quantity to import by size</p>
        <div className="grid grid-cols-4 gap-3">
          {SIZES.map((s) => (
            <label key={s} className="block border border-black/20 p-3 text-center focus-within:border-ink">
              <span className="text-xs text-black/50">Size {s}</span>
              <input type="number" min={0} value={qty[s] ?? ""} placeholder="0" onChange={(e) => { setQty({ ...qty, [s]: e.target.value }); setOk(false); }} className="mt-1 w-full bg-transparent text-center font-serif text-2xl outline-none" />
              <span className="text-[11px] text-black/40">in stock {stock[pid]?.[s] ?? 0}</span>
            </label>
          ))}
        </div>

        <div className="mt-6 grid gap-4 sm:grid-cols-2">
          <label className="block text-sm"><span className="mb-1.5 block text-black/60">Supplier</span>
            <input value={supplier} onChange={(e) => setSupplier(e.target.value)} placeholder="e.g. Hoa Phat Garment Factory" className="w-full border border-black/20 bg-transparent px-3.5 py-3 outline-none focus:border-ink" /></label>
          <label className="block text-sm"><span className="mb-1.5 block text-black/60">Unit cost (₫)</span>
            <input type="number" min={0} value={cost} onChange={(e) => setCost(e.target.value)} placeholder="85000" className="w-full border border-black/20 bg-transparent px-3.5 py-3 outline-none focus:border-ink" /></label>
        </div>

        {err && <p className="mt-5 border-l-2 border-red-600 bg-red-50 px-3 py-2 text-sm text-red-700">{err}</p>}
        {ok && <p className="mt-5 flex items-center justify-between border-l-2 border-emerald-600 bg-emerald-50 px-3 py-2 text-sm text-emerald-800">Stock imported successfully. <button type="button" onClick={() => go("history")} className="underline underline-offset-4">View history</button></p>}
        <button disabled={busy} className="mt-6 w-full bg-ink py-3.5 text-sm text-paper hover:bg-clay disabled:cursor-wait disabled:bg-black/50">{busy ? "Saving…" : "Confirm import"}</button>
      </form>

      <aside className="h-fit bg-[#ebe5d9] p-7 text-sm">
        <h3 className="font-serif text-xl">Import summary</h3>
        <p className="mt-4">{products.length > 0 ? prodName(pid) : "No product selected"}</p>
        <dl className="mt-4 space-y-2.5 border-t border-black/15 pt-4">
          {SIZES.map((s) => (
            <div key={s} className="flex justify-between"><dt className="text-black/60">Size {s}</dt><dd>{stock[pid]?.[s] ?? 0} {nums[s] > 0 && <b className="text-emerald-700">→ {(stock[pid]?.[s] ?? 0) + nums[s]}</b>}</dd></div>
          ))}
        </dl>
        <dl className="mt-4 space-y-2.5 border-t border-black/15 pt-4">
          <div className="flex justify-between"><dt className="text-black/60">Total units</dt><dd>{totalQty}</dd></div>
          <div className="flex justify-between text-base font-medium"><dt>Total import value</dt><dd>{formatVND(totalCost)}</dd></div>
        </dl>
      </aside>
    </div>
  );
}

/* ---------- Import history ---------- */
function HistoryTab({ imports }: { imports: ImportRecord[] }) {
  const [q, setQ] = useState("");
  const rows = imports.filter((r) => (prodName(r.productId) + r.supplier + r.id).toLowerCase().includes(q.toLowerCase()));
  const totalUnits = imports.reduce((s, r) => s + sum(r.qty), 0);
  const totalCost = imports.reduce((s, r) => s + sum(r.qty) * r.unitCost, 0);
  return (
    <>
      <div className="grid grid-cols-3 gap-3">
        <Stat label="Import receipts" value={imports.length} />
        <Stat label="Total units imported" value={totalUnits} />
        <Stat label="Total import cost" value={formatVND(totalCost)} />
      </div>
      <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search by product, supplier, receipt ID…" className="mt-8 w-full max-w-sm border border-black/20 bg-transparent px-3 py-2 text-sm outline-none focus:border-ink" />
      <div className="mt-4 overflow-x-auto border border-black/10 bg-white/50">
        <table className="w-full min-w-[760px] text-sm">
          <thead className="border-b border-black/10 text-left text-xs uppercase tracking-widest text-black/50">
            <tr>{["Receipt", "Date", "Product", "Quantity by size", "Supplier", "Unit cost", "Amount"].map((h) => <th key={h} className="px-5 py-3 font-normal">{h}</th>)}</tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.id} className="border-b border-black/5 align-top last:border-0">
                <td className="px-5 py-3.5 font-medium">{r.id}</td>
                <td className="px-5 py-3.5 text-black/60">{r.date}</td>
                <td className="px-5 py-3.5">{prodName(r.productId)}</td>
                <td className="px-5 py-3.5"><div className="flex flex-wrap gap-1.5">{Object.entries(r.qty).map(([s, n]) => <span key={s} className="bg-black/5 px-2 py-0.5 text-xs">{s}: {n}</span>)}</div><p className="mt-1 text-xs text-black/45">Total {sum(r.qty)}</p></td>
                <td className="px-5 py-3.5">{r.supplier}</td>
                <td className="px-5 py-3.5">{formatVND(r.unitCost)}</td>
                <td className="px-5 py-3.5 font-medium">{formatVND(sum(r.qty) * r.unitCost)}</td>
              </tr>
            ))}
            {rows.length === 0 && <tr><td colSpan={7} className="py-12 text-center text-black/50">No matching receipts.</td></tr>}
          </tbody>
        </table>
      </div>
    </>
  );
}

/* ---------- Shell ---------- */
export default function Admin(props: Props) {
  const [tab, setTab] = useState<Tab>("orders");
  const current = nav.find((n) => n.id === tab)!;
  const pending = props.orders.filter((o) => o.status === "pending").length;

  return (
    <div className="min-h-screen md:grid md:grid-cols-[240px_1fr]">
      <aside className="flex flex-col bg-ink text-paper md:sticky md:top-0 md:h-screen">
        <div className="px-6 py-6"><p className="font-serif text-2xl">noma<span className="text-clay">.</span></p><p className="text-[11px] uppercase tracking-[0.25em] text-paper/45">Admin</p></div>
        <nav className="flex gap-1 overflow-x-auto px-3 pb-3 md:flex-1 md:flex-col md:overflow-visible">
          {nav.map((n) => (
            <button key={n.id} onClick={() => setTab(n.id)} className={`flex items-center gap-3 whitespace-nowrap px-3 py-3 text-sm transition ${tab === n.id ? "bg-paper/10 text-white" : "text-paper/60 hover:text-white"}`}>
              <Svg d={n.d} className="size-[18px]" />{n.label}
              {n.id === "orders" && pending > 0 && <span className="ml-auto rounded-full bg-clay px-2 text-[11px] text-white">{pending}</span>}
            </button>
          ))}
        </nav>
        <div className="flex items-center justify-between border-t border-paper/10 px-6 py-4 text-sm">
          <div><p>{props.adminName}</p><p className="text-xs text-paper/45">Administrator</p></div>
          <button onClick={props.onLogout} aria-label="Log out" className="text-paper/60 hover:text-white"><Svg d="M9 4H5v16h4 M16 8l4 4-4 4 M20 12H9" /></button>
        </div>
      </aside>
      <main className="px-6 py-8 md:px-10">
        <h1 className="mb-8 font-serif text-4xl">{current.label}</h1>
        {tab === "orders" && <OrdersTab orders={props.orders} onUpdateStatus={props.onUpdateStatus} />}
        {tab === "stock" && <StockTab stock={props.stock} go={setTab} />}
        {tab === "import" && <ImportTab stock={props.stock} onImport={props.onImport} go={setTab} />}
        {tab === "history" && <HistoryTab imports={props.imports} />}
      </main>
    </div>
  );
}
