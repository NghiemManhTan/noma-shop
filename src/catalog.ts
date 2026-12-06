// Types and helpers shared by the pages. There is no product data in the UI project:
// the catalog is loaded from the Java server (GET /api/products) before any page is shown.
export type Category = "Shirts" | "Pants" | "Sweats" | "Knitwear" | "Skirts" | "Jackets" | "Shorts";

export interface Product {
  id: number;
  name: string;
  category: Category;
  price: number; // VND
  oldPrice?: number;
  color: string;
  colors: { name: string; hex: string }[];
  sizes: string[];
  description: string;
  isNew?: boolean;
  /** units on hand per size, sent by the server together with each product */
  stock?: Record<string, number>;
}

export const categories: Category[] = ["Shirts", "Pants", "Sweats", "Knitwear", "Skirts", "Jackets", "Shorts"];

/** Live catalog. Filled by setProducts() once the server has answered; pages only render after that. */
export let products: Product[] = [];
export const setProducts = (list: Product[]) => {
  products = list;
};

export const formatVND = (n: number) => n.toLocaleString("en-US") + "₫";
