/**
 * Client for the Java Controller tier (see docs/API.md of the server project).
 * The UI sends only ids, quantities and form data. Prices, totals and the customer come from the server.
 * By default requests go to "/api" and the Vite dev server forwards them to http://127.0.0.1:8080
 * (see vite.config.ts). Set VITE_API_URL to call another address directly.
 */
import { products, type Product } from "./catalog";
import type { CartItem, ImportRecord, Order, OrderStatus, Shipping } from "./types";

const BASE: string = import.meta.env?.VITE_API_URL ?? "/api";
const TOKEN_KEY = "noma_token";

let token: string | null = null;
try {
  token = localStorage.getItem(TOKEN_KEY);
} catch {
  /* storage unavailable */
}

export function setToken(t: string | null) {
  token = t;
  try {
    if (t) localStorage.setItem(TOKEN_KEY, t);
    else localStorage.removeItem(TOKEN_KEY);
  } catch {
    /* storage unavailable */
  }
}

let onUnauthorized: () => void = () => {};
/** Called when the server says the session is missing or expired (HTTP 401). */
export const setOnUnauthorized = (fn: () => void) => {
  onUnauthorized = fn;
};

export class ApiError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (token) headers["Authorization"] = "Bearer " + token;
  let res: Response;
  try {
    res = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    throw new ApiError("Cannot reach the server. Make sure the Java controller (Main.java) is running.", 0);
  }
  const text = await res.text();
  let data: any = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = null;
  }
  if (!res.ok) {
    if (res.status === 401 && path !== "/auth/login" && path !== "/auth/register") {
      setToken(null);
      onUnauthorized();
    }
    throw new ApiError(data?.error ?? `Server error (${res.status}).`, res.status);
  }
  return data as T;
}

/* ---------- Accounts ---------- */
export interface SessionUser {
  name: string;
  email: string;
  role: "customer" | "admin";
}
interface AuthResult {
  token: string;
  user: SessionUser;
}

export async function login(email: string, password: string): Promise<SessionUser> {
  const r = await request<AuthResult>("POST", "/auth/login", { email, password });
  setToken(r.token);
  return r.user;
}
export async function register(name: string, email: string, password: string): Promise<SessionUser> {
  const r = await request<AuthResult>("POST", "/auth/register", { name, email, password });
  setToken(r.token);
  return r.user;
}
export async function logout(): Promise<void> {
  try {
    if (token) await request("POST", "/auth/logout");
  } catch {
    /* the local session is cleared anyway */
  }
  setToken(null);
}

/* ---------- Catalog, orders, admin ---------- */
export const fetchProducts = () => request<Product[]>("GET", "/products");

export interface OrderLine {
  productId: number;
  size: string;
  color: string;
  qty: number;
}
export const placeOrder = (req: { requestId: string; pay: string; lines: OrderLine[]; shipping: Shipping }) => request<Order>("POST", "/orders", req);
export const myOrders = () => request<Order[]>("GET", "/orders");
export const cancelOrder = (id: string) => request<Order>("POST", `/orders/${encodeURIComponent(id)}/cancel`);

export const adminOrders = () => request<Order[]>("GET", "/admin/orders");
export const setStatus = (id: string, status: OrderStatus) => request<Order>("PATCH", `/admin/orders/${encodeURIComponent(id)}/status`, { status });
export const adminImports = () => request<ImportRecord[]>("GET", "/admin/imports");
export const createImport = (rec: Omit<ImportRecord, "id" | "date">) => request<ImportRecord>("POST", "/admin/imports", rec);

/* ---------- Display helpers (the server recalculates everything when the order is placed) ---------- */
export const FREE_SHIP_FROM = 500000;
export const SHIP_FEE = 30000;

export const toLines = (items: CartItem[]): OrderLine[] => items.map((i) => ({ productId: i.product.id, size: i.size, color: i.color, qty: i.qty }));

export function priceLines(lines: OrderLine[]) {
  const subtotal = lines.reduce((s, l) => s + (products.find((p) => p.id === l.productId)?.price ?? 0) * l.qty, 0);
  const shipping = subtotal === 0 || subtotal >= FREE_SHIP_FROM ? 0 : SHIP_FEE;
  return { subtotal, shipping, total: subtotal + shipping };
}

export const available = (stock: Record<number, Record<string, number>>, productId: number, size: string) => stock[productId]?.[size] ?? 0;

/** Units of this product+size already in the cart (all colours share the same size stock). */
export const inCart = (items: CartItem[], productId: number, size: string) =>
  items.filter((i) => i.product.id === productId && i.size === size).reduce((s, i) => s + i.qty, 0);
