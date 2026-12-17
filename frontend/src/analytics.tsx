import { Component, lazy, Suspense, useState, type ReactNode } from "react";
import { imageUrl, money, seller, type Order, type Snapshot } from "./model";
import { delta, Glyph, Heading, Stats } from "./ui";
import type { DonutSlice, TrendMetric } from "./revenue-charts-kpi";

const Trend = lazy(() => import("./revenue-charts-kpi").then(module => ({ default: module.OrderTrend })));
const Donut = lazy(() => import("./revenue-charts-kpi").then(module => ({ default: module.DonutBreakdown })));
const reportColors = ["var(--chart-pending)", "var(--color-chart-6-active)", "var(--color-chart-1-active)", "var(--color-chart-neutral)"];
type ItemSummary = { name: string; image: string; amount: number; units: number };
type CategorySummary = { name: string; amount: number; units: number; items: Map<string, ItemSummary> };

class ChartBoundary extends Component<{ children: ReactNode; fallback: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() { return { failed: true }; }
  render() { return this.state.failed ? this.props.fallback : this.props.children; }
}
function reportData(orders: Order[], days: number, end: Date) {
  const dates = new Map<string, { day: string; amount: number; count: number }>();
  for (let index = days - 1; index >= 0; index--) {
    const date = new Date(end);
    date.setDate(date.getDate() - index);
    dates.set(date.toDateString(), { day: `${date.getMonth() + 1}/${date.getDate()}`, amount: 0, count: 0 });
  }
  const statuses = { 已提交: 0, 已发货: 0, 已完成: 0, 已取消: 0 };
  const categories = new Map<string, CategorySummary>();
  const products = new Map<string, ItemSummary>();
  let amount = 0, count = 0, units = 0;
  for (const order of orders) {
    const row = dates.get(new Date(order.createdAt).toDateString());
    if (!row) continue;
    statuses[order.status]++;
    if (order.status === "已取消") continue;
    row.count++; count++; row.amount += order.total; amount += order.total;
    for (const item of order.items) {
      units += item.quantity;
      const name = item.category || "其他";
      const category = categories.get(name) ?? { name, amount: 0, units: 0, items: new Map<string, ItemSummary>() };
      category.amount += item.subtotal;
      category.units += item.quantity;
      categories.set(name, category);
      for (const group of [category.items, products]) {
        const summary = group.get(item.productId) ?? { name: item.name, image: item.image, amount: 0, units: 0 };
        summary.amount += item.subtotal; summary.units += item.quantity;
        group.set(item.productId, summary);
      }
    }
  }
  return { rows: [...dates.values()], statuses, amount, count, units,
    categories: [...categories.values()].sort((a, b) => b.amount - a.amount),
    products: [...products.values()].sort((a, b) => b.units - a.units || b.amount - a.amount) };
}

export function Analytics({ state }: { state: Snapshot }) {
  const [days, setDays] = useState(7);
  const [metric, setMetric] = useState<TrendMetric>("amount");
  const now = new Date();
  const earlier = new Date(now);
  earlier.setDate(now.getDate() - days);
  const current = reportData(state.orders, days, now);
  const prior = reportData(state.orders, days, earlier);
  const average = current.count ? Math.round(current.amount / current.count) : 0;
  const oldAverage = prior.count ? Math.round(prior.amount / prior.count) : 0;
  const rows = current.rows.map((row, index) => ({
    day: row.day, previousDay: prior.rows[index].day, current: row[metric], previous: prior.rows[index][metric],
  }));
  const statuses: DonutSlice[] = Object.entries(current.statuses).map(([status, value], index) =>
    ({ label: status === "已提交" ? "待发货" : status, value, fill: reportColors[index] }));
  const format = metric === "amount" ? money : (value: number) => value + " 笔";
  const labels = <ul className="report-donut-labels" aria-label="订单状态明细">
    {statuses.map(({ label, value }) => <li key={label}><span>{label}</span><strong>{value} 笔</strong></li>)}
  </ul>;
  const empty = <p className="report-empty">这段时间暂无有效订单。</p>;
  return <>
    <Heading title="数据分析" description={seller(state) ? "仅统计本店订单，按提交日期汇总。" : "汇总自营与卖家订单，按提交日期统计。"}>
      <div className="report-switch">{[7, 30].map(period => <button key={period} data-action="period" data-days={period} aria-pressed={days === period}
        onClick={() => setDays(period)}>近 {period} 天</button>)}</div>
    </Heading>
    <Stats report items={[
      ["money", "有效订单金额", money(current.amount), "上期 " + money(prior.amount), delta(current.amount, prior.amount)],
      ["orders", "有效订单", current.count + " 笔", `上期 ${prior.count} 笔`, delta(current.count, prior.count)],
      ["products", "售出商品", current.units + " 件", `上期 ${prior.units} 件`, delta(current.units, prior.units)],
      ["average", "平均订单金额", current.count ? money(average) : "—", "上期 " + (prior.count ? money(oldAverage) : "—"),
        current.count && prior.count ? delta(average, oldAverage) : undefined],
    ]} />
    <div className="report">
      <section className="panel"><div className="report-title"><h2><Glyph name="trend" />订单趋势</h2>
        <div className="report-switch">{(["amount", "count"] as const).map(value => <button key={value} data-action="metric" data-metric={value}
          aria-pressed={metric === value} onClick={() => setMetric(value)}>{value === "amount" ? "金额" : "单量"}</button>)}</div></div>
        <div id="report-trend"><ChartBoundary fallback={<p className="report-empty" role="status">图表暂时无法加载，可查看每日明细。</p>}>
          <Suspense fallback={<p className="report-empty" role="status">正在加载订单趋势图…</p>}><Trend key={days} data={rows} metric={metric} /></Suspense>
        </ChartBoundary></div>
        <details className="report-chart-details"><summary>查看每日明细</summary><div className="daily-row daily-head"><span>本期日期／数值</span><span>上期日期／数值</span></div>
          {rows.map(row => <div className="daily-row" key={row.day}><span>{row.day} · <strong>{format(row.current)}</strong></span>
            <span>{row.previousDay} · <strong>{format(row.previous)}</strong></span></div>)}</details>
      </section>
      <section className="panel"><h2><Glyph name="pie" />订单状态分布</h2><div id="report-donut">
        <ChartBoundary fallback={labels}><Suspense fallback={labels}><Donut data={statuses} /></Suspense></ChartBoundary>
      </div></section>
      <section className="panel"><h2><Glyph name="tree" />分类与商品金额</h2>
        {current.categories.length ? current.categories.map((category, index) => <CategoryBranch key={category.name} category={category} index={index} total={current.amount} />) : empty}
      </section>
      <section className="panel"><h2><Glyph name="rank" />商品销量排行</h2>
        {current.products.length ? current.products.slice(0, 5).map((product, index) => <div className="rank" key={index}>
          <strong>{index + 1}</strong><img alt="" src={imageUrl(product)} /><div>{product.name}
            <div className="rank-bar" style={{ width: 100 * product.units / current.products[0].units + "%" }} /></div><b>{product.units} 件</b>
        </div>) : empty}
      </section>
    </div><p className="report-note">有效订单金额按下单时的价格计算，排除已取消订单。跨店订单分店统计，金额不代表实收款。</p>
  </>;
}
function CategoryBranch({ category, index, total }: { category: CategorySummary; index: number; total: number }) {
  const [expanded, setExpanded] = useState(index < 2);
  return <details className="branch" open={expanded} onToggle={event => setExpanded(event.currentTarget.open)}>
    <summary><span>{category.name} · {category.units} 件</span><b>{money(category.amount)}</b>
      <i style={{ width: 100 * category.amount / (total || 1) + "%", background: reportColors[(index + 1) % 4] }} /></summary>
    {[...category.items].map(([id, item]) => <div key={id}><span>{item.name} × {item.units}</span><b>{money(item.amount)}</b></div>)}
  </details>;
}
