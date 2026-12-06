import type { Product } from "./catalog";

export interface CartItem {
  product: Product;
  size: string;
  color: string;
  qty: number;
}

export type OrderStatus = "pending" | "confirmed" | "shipping" | "delivered" | "cancelled";

export interface Shipping {
  name: string;
  phone: string;
  email: string;
  address: string;
  district: string;
  city: string;
}

export interface Order {
  id: string;
  date: string;
  items: CartItem[];
  total: number;
  pay: string;
  status: OrderStatus;
  customer: { name: string; email: string };
  shipping: Shipping;
  requestId?: string;
}

/** stock[productId][size] = units on hand */
export type Stock = Record<number, Record<string, number>>;

export interface ImportRecord {
  id: string;
  date: string;
  productId: number;
  qty: Record<string, number>;
  supplier: string;
  unitCost: number;
}

export const statusMeta: Record<OrderStatus, { label: string; cls: string }> = {
  pending: { label: "Pending", cls: "bg-amber-100 text-amber-800" },
  confirmed: { label: "Confirmed", cls: "bg-sky-100 text-sky-800" },
  shipping: { label: "Shipping", cls: "bg-indigo-100 text-indigo-800" },
  delivered: { label: "Delivered", cls: "bg-emerald-100 text-emerald-800" },
  cancelled: { label: "Cancelled", cls: "bg-black/10 text-black/55" },
};
