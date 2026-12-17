import type { ReactNode } from "react";
import { ChartLine, ChartNoAxesColumnIncreasing, ChartPie, Check, CircleCheck, CreditCard, Database, Folder, LayoutDashboard, ListTree, MessageCircle, Package, ReceiptText, Store, Users } from "lucide-react";
import { Button, type ButtonProps } from "@/components/base/buttons/button";
import { Select, SelectItem } from "@/components/base/select/select";
import { initialFilters, type Filters } from "./model";

const glyphs = {
  dashboard: LayoutDashboard, analytics: ChartNoAxesColumnIncreasing, products: Package,
  categories: Folder, orders: ReceiptText, users: Users, money: Database, average: CreditCard,
  pie: ChartPie, trend: ChartLine, rank: ChartNoAxesColumnIncreasing, tree: ListTree, done: CircleCheck, messages: MessageCircle,
};
export type GlyphName = keyof typeof glyphs;
export function Glyph({ name }: { name: GlyphName }) {
  const Icon = glyphs[name];
  return <Icon className="board-icon" aria-hidden="true" />;
}
export function Icon({ name }: { name: string }) {
  return <i className={"bi bi-" + name} aria-hidden="true" />;
}
export function UnreadBadge({ count = 0 }: { count?: number }) {
  return count > 0 ? <span className="unread-badge" aria-hidden="true">{count > 99 ? "99+" : count}</span> : null;
}
export function StoreAvatar({ avatar }: { avatar?: string }) {
  return <span className="store-avatar" aria-hidden="true">
    {avatar ? <img src={avatar} alt="" /> : <Store />}
  </span>;
}
export function Action({ variant = "secondary", className = "", ...props }: ButtonProps) {
  return <Button {...props} variant={variant} className={`button ${variant} ${className}`} />;
}
export function Brand() {
  return <div className="brand"><span className="brand-symbol">拾</span><div><div className="brand-title">拾物</div><div className="brand-subtitle">商家工作台</div></div></div>;
}
export function Heading({ title, description, children }: { title: string; description: string; children?: ReactNode }) {
  return <div className="page-heading"><div><h1>{title}</h1><p>{description}</p></div>{children ??
    <span className="heading-date">{new Date().toLocaleDateString("zh-CN", { dateStyle: "full" })}</span>}</div>;
}
export function Status({ children }: { children: string }) {
  const colors: Record<string, string> = { 已提交: "pending", 已发货: "shipped", 已取消: "cancelled", 已下架: "off", 已停用: "off" };
  return <span className={`status ${colors[children] || ""}`}>{children}</span>;
}
type Change = { label: string; tone: string };
export function delta(current: number, previous: number): Change {
  if (!previous) return { label: current ? "新增" : "持平", tone: "flat" };
  const rounded = Math.round((current - previous) / previous * 1000) / 10;
  if (!rounded) return { label: "持平", tone: "flat" };
  return { label: (rounded > 0 ? "↑ " : "↓ ") + Math.abs(rounded) + "%", tone: rounded > 0 ? "up" : "down" };
}
export type Stat = [GlyphName, string, ReactNode, string, Change?];
export function Stats({ items, report }: { items: Stat[]; report?: boolean }) {
  return <div className={`board-stats ${report ? "report-totals" : "stat-grid"}`}>{items.map(([key, title, value, note, change]) =>
    <section className="board-stat" key={key}>
      <div className="board-title"><span>{title}</span><Glyph name={key} /></div>
      <b className="board-number">{value}</b>
      <div className="board-foot">{note}{change && <span className={`delta ${change.tone}`}>{change.label}</span>}</div>
    </section>)}</div>;
}
export type FilterProps = { filters: Filters; setFilters: (value: Filters) => void };
export function Search({ filters, setFilters, label }: FilterProps & { label: string }) {
  return <label className="search-box"><Icon name="search" /><input id="query" data-filter="query" placeholder={label}
    aria-label={label} value={filters.query} onChange={event => setFilters({ ...filters, query: event.target.value })} /></label>;
}
export function SelectFilter({ filters, setFilters, field, label, options }: FilterProps & { field: "category" | "status"; label: string; options: string[] }) {
  const selected = options.includes(filters[field]) ? filters[field] : "";
  return <Select
    aria-label={label}
    data-filter={field}
    className="workspace-filter"
    triggerClassName="workspace-filter-trigger"
    popoverClassName="workspace-filter-menu"
    value={selected ? "option:" + selected : "all"}
    renderValue={<span>{selected || label}</span>}
    onChange={key => {
      const choice = key === "all" ? "" : String(key).slice("option:".length);
      if (key === "all" || options.includes(choice)) setFilters({ ...filters, [field]: choice });
    }}
  >
    <SelectItem id="all" textValue={label} className="workspace-filter-option">
      <span>{label}</span><Check aria-hidden="true" />
    </SelectItem>
    {options.map(option => <SelectItem key={option} id={"option:" + option} textValue={option} className="workspace-filter-option">
      <span>{option}</span><Check aria-hidden="true" />
    </SelectItem>)}
  </Select>;
}
export function Empty({ filters, setFilters, title }: FilterProps & { title: string }) {
  const filtered = Object.values(filters).some(Boolean);
  return <div className="empty-table"><Icon name="search" /><h3>{title}</h3><p>{filtered ? "调整搜索条件，或清空筛选查看全部记录。" : "添加或产生记录后，将在这里展示。"}</p>
    {filtered && <Action data-action="clear-filters" onClick={() => setFilters(initialFilters)}>清空筛选</Action>}</div>;
}
export function Table({ headings, children }: { headings: string[]; children: ReactNode }) {
  return <div className="table-wrap"><table><thead><tr>{headings.map(heading => <th key={heading}>{heading}</th>)}</tr></thead>
    <tbody>{children}</tbody></table></div>;
}
export function Footer({ note, total }: { note: string; total: string }) {
  return <footer className="table-footer"><span>{note}</span><span>共 {total}</span></footer>;
}
