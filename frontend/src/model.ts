export type Role = "buyer" | "seller" | "admin";
export type OrderStatus = "已提交" | "已发货" | "已完成" | "已取消";
export type ClaimStage = "待处理" | "已同意" | "已拒绝" | "已办结";
export type Account = { id: string; username: string; nickname?: string; avatar?: string; uid?: string; role: Role; enabled?: boolean; createdAt: string };
export type Category = { id: string; name: string; sort: number };
export type Spec = { name: string; price: number; image?: string };
export type Product = {
  id: string; name: string; subtitle: string; category: string; price: number;
  image: string; description: string; material: string; active: boolean;
  store?: string; deleted?: boolean; version?: string; specs?: Spec[];
};
export type OrderItem = { productId: string; name: string; spec: string; quantity: number; price: number; subtotal: number; category?: string; image: string };
export type Message = { id: number; actor: string; createdAt: string; body: string; readAt?: string };
export type Claim = { id: string; orderId: string; productId: string; spec: string; kind: string; reason: string; note: string; stage: ClaimStage; messages: Message[]; createdAt: string; unreadMessages?: number };
export type Order = {
  id: string; number: string; userId: string; sellerId?: string; store: string; status: OrderStatus; total: number; createdAt: string;
  buyer?: { nickname?: string; uid?: string }; recipient: { name: string; phone: string; address: string };
  items: OrderItem[]; claims?: Claim[]; shipment?: { company: string; tracking: string };
  history?: { status: OrderStatus; at: string; actor: string }[]; cancelReason?: string;
};
export type Snapshot = { admin: Account; users: Account[]; categories: Category[]; catalog: Product[]; orders: Order[]; unreadMessages?: number };
export type Filters = { query: string; category: string; status: string; userId?: string };
export const initialFilters: Filters = { query: "", category: "", status: "" };
export const pages = { dashboard:"运营概览", analytics:"数据分析", products:"商品管理", categories:"分类管理", orders:"订单管理", users:"用户管理" };
export type Page = keyof typeof pages;

export const money = (value: number) => "¥" + (value / 100).toFixed(2);
export const date = (value: string) => new Date(value).toLocaleString("zh-CN", {
  year:"numeric", month:"2-digit", day:"2-digit", hour:"2-digit", minute:"2-digit", hour12:false
});
export function imageUrl(item: { image?: string } | undefined) {
  const image = item?.image || "headphones";
  return image.startsWith("data:image/") ? image : "/assets/" + encodeURIComponent(image) + ".jpg";
}
export const seller = (state: Snapshot) => state.admin.role === "seller";
export const products = (state: Snapshot) => state.catalog.filter(product => !product.deleted);
export const categories = (state: Snapshot) => [...state.categories].sort((a,b)=>a.sort-b.sort);
export const customers = (state: Snapshot) => (state.users || []).filter(user => user.role !== "admin");
export const orderList = (orders: Order[]) => [...orders].sort((a,b)=>b.createdAt.localeCompare(a.createdAt) || b.id.localeCompare(a.id));
export const validTotal = (orders: Order[]) => orders.reduce((sum, order) => sum + (order.status === "已取消" ? 0 : order.total), 0);
export const units = (order: Order) => order.items.reduce((count, item)=>count+item.quantity,0);
export const userName = (state: Snapshot, id: string) => seller(state) ? "买家" : state.users.find(user=>user.id===id)?.username || "已归档用户";
export const openClaim = (claim: Claim) => claim.stage === "待处理" || claim.stage === "已同意";
export const last = <Item,>(items: Item[]) => items[items.length - 1];
export function inbox(orders: Order[]) {
  return orders.flatMap(order=>(order.claims || []).map(claim=>({
    ...claim, buyer:order.buyer, item:order.items.find(item=>item.productId===claim.productId && item.spec===claim.spec)
  }))).sort((a,b)=>(last(b.messages)?.createdAt || b.createdAt).localeCompare(last(a.messages)?.createdAt || a.createdAt));
}
export type Case = ReturnType<typeof inbox>[number];

export type Dialog =
  | { kind: "product" | "category" | "order" | "cancel" | "chat"; id: string }
  | { kind: "seller" | "store-profile" }
  | { kind: "confirm"; title: string; description: string; label: string; route: string; data: object; success: string; orderId?: string };
