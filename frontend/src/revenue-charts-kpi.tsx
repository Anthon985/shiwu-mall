// Adapted from Charts & KPI Cards (21st component 33507, by uvain).
import { useId, useState, type KeyboardEvent } from "react";
import {
  Area, AreaChart, Bar, BarChart, CartesianGrid, Pie, PieChart, ReferenceLine,
  ResponsiveContainer, Tooltip, XAxis, YAxis, type TooltipContentProps,
} from "recharts";

export type TrendRow = { day: string; previousDay: string; current: number; previous: number };
export type TrendMetric = "amount" | "count";
export type DonutSlice = { label: string; value: number; fill: string };

const number = new Intl.NumberFormat("zh-CN");
const currency = new Intl.NumberFormat("zh-CN", { style: "currency", currency: "CNY" });
const compact = new Intl.NumberFormat("zh-CN", { notation: "compact", maximumFractionDigits: 1 });
const orderCount = (value: number) => `${number.format(value)} 笔`;
const axis = { fill: "var(--muted)", fontSize: 12 };
const series = [
  { key: "current", label: "本期", color: "var(--trend-current)" },
  { key: "previous", label: "上期", color: "var(--color-chart-neutral)" },
] as const;

function Legend() {
  return (
    <ul className="chart-legend">
      {series.map(({ key, label, color }) => (
        <li key={key} style={{ color }}>
          <i aria-hidden="true" /><span>{label}</span>
        </li>
      ))}
    </ul>
  );
}

function ChartTooltip({ row, format }: { row: TrendRow; format: (value: number) => string }) {
  return (
    <div className="report-chart-tooltip" aria-hidden="true">
      <ul>
        {series.map(({ key, label, color }) => (
          <li key={key}>
            <i style={{ background: color }} />
            <span>{label} {key === "current" ? row.day : row.previousDay}</span>
            <strong>{format(row[key])}</strong>
          </li>
        ))}
      </ul>
    </div>
  );
}

export function OrderTrend({ data, metric }: { data: TrendRow[]; metric: TrendMetric }) {
  const gradientId = useId();
  const [keyboardIndex, setKeyboardIndex] = useState<number>();
  const [pointerIndex, setPointerIndex] = useState<number>();
  const activeRow = data[keyboardIndex ?? pointerIndex ?? -1];
  const amount = metric === "amount";
  const format = amount ? (n: number) => currency.format(n / 100) : orderCount;
  const axisFormat = (n: number) => amount ? `¥${compact.format(n / 100)}` : compact.format(n);
  const first = data[0];
  const last = data[data.length - 1];
  const summary = `本期 ${first.day} – ${last.day}　上期 ${first.previousDay} – ${last.previousDay}`;
  const description = `每日有效订单${amount ? "金额" : "单量"}对比。用方向键查看日期，或按 Home 和 End 跳转。`;
  const onKeyDown = (event: KeyboardEvent) => {
    if (event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return;
    const positions = {
      ArrowLeft: (keyboardIndex ?? 1) - 1,
      ArrowRight: (keyboardIndex ?? -1) + 1,
      Home: 0,
      End: data.length - 1,
    };
    if (!Object.prototype.hasOwnProperty.call(positions, event.key)) return;
    event.preventDefault();
    setPointerIndex(undefined);
    setKeyboardIndex(Math.max(0, Math.min(data.length - 1, positions[event.key as keyof typeof positions])));
  };
  const tooltip = (props: TooltipContentProps) => {
    const index = keyboardIndex ?? Number(props.activeIndex);
    return props.active && data[index] ? <ChartTooltip row={data[index]} format={format} /> : null;
  };
  const margin = { top: 12, right: 14, bottom: 3, left: 0 };
  const axes = (
    <>
      <CartesianGrid vertical={false} stroke="var(--color-chart-track)" />
      <XAxis dataKey="day" tickLine={false} axisLine={false} tick={axis} tickMargin={8} minTickGap={18} padding={amount ? { left: 8, right: 5 } : undefined} />
      <YAxis tickLine={false} axisLine={false} tick={axis} tickFormatter={axisFormat} width={amount ? 55 : 40} allowDecimals={amount} domain={[0, max => max || (amount ? 100 : 1)]} />
      {keyboardIndex !== undefined && (
        <ReferenceLine x={data[keyboardIndex].day} stroke="var(--color-chart-cursor)" strokeDasharray="3 3" />
      )}
      <Tooltip
        defaultIndex={keyboardIndex}
        active={keyboardIndex === undefined ? undefined : true}
        cursor={keyboardIndex === undefined ? { stroke: "var(--color-chart-cursor)", strokeDasharray: "3 3", fill: "var(--color-chart-track)" } : false}
        content={tooltip}
        isAnimationActive={false}
      />
    </>
  );
  const onMove = (point: { activeTooltipIndex?: number | string | null }) => {
    setKeyboardIndex(undefined);
    const index = Number(point.activeTooltipIndex ?? NaN);
    setPointerIndex(Number.isInteger(index) ? index : undefined);
  };

  return (
    <div className="trend" data-series={metric}>
      <Legend />
      <output className="chart-readout" aria-live={keyboardIndex === undefined ? "off" : "polite"}>
        {activeRow ? `${activeRow.day} ${format(activeRow.current)}　上期 ${activeRow.previousDay} ${format(activeRow.previous)}` : summary}
      </output>
      <div
        className="report-chart-viewport"
        tabIndex={0}
        role="group"
        aria-label={description}
        onKeyDown={onKeyDown}
        onBlur={() => setKeyboardIndex(undefined)}
        onPointerLeave={() => setPointerIndex(undefined)}
      >
        <ResponsiveContainer width="100%" height="100%" minWidth={0}>
          {amount ? (
            <AreaChart data={data} margin={margin} onMouseMove={onMove} onClick={onMove} accessibilityLayer={false} aria-hidden="true">
              <defs>
                <linearGradient id={gradientId} x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor="var(--trend-current)" stopOpacity={0.14} />
                  <stop offset="100%" stopColor="var(--trend-current)" stopOpacity={0.02} />
                </linearGradient>
              </defs>
              {axes}
              {[...series].reverse().map(({ key, label, color }) => (
                <Area key={key} name={label} dataKey={key} type="linear" stroke={color}
                  strokeWidth={key === "current" ? 2.5 : 2} strokeDasharray={key === "previous" ? "5 4" : undefined}
                  fill={key === "current" ? `url(#${gradientId})` : "none"} dot={false} isAnimationActive={false} />
              ))}
            </AreaChart>
          ) : (
            <BarChart data={data} margin={margin} onMouseMove={onMove} onClick={onMove} accessibilityLayer={false} aria-hidden="true">
              {axes}
              {[...series].reverse().map(({ key, label, color }) => (
                <Bar key={key} name={label} dataKey={key} fill={color} maxBarSize={24}
                  radius={[4, 4, 0, 0]} isAnimationActive={false} />
              ))}
            </BarChart>
          )}
        </ResponsiveContainer>
      </div>
    </div>
  );
}

export function DonutBreakdown({ data }: { data: DonutSlice[] }) {
  const total = data.reduce((sum, slice) => sum + slice.value, 0);
  const slices = total ? data.filter(slice => slice.value > 0) : [
    { label: "暂无订单", value: 1, fill: "var(--color-chart-track)" },
  ];
  const percent = (value: number) => `${(total ? value * 100 / total : 0).toFixed(1)}%`;
  const tooltip = ({ active, payload }: TooltipContentProps) => {
    const label = payload?.[0]?.name;
    const slice = data.find(item => item.label === label);
    if (!active || !slice) return null;
    return <div className="report-chart-tooltip" aria-hidden="true">
      {slice.label} · {orderCount(slice.value)} · {percent(slice.value)}
    </div>;
  };
  return (
    <div className="report-donut">
      <div className="report-donut-plot">
        <div className="report-donut-visual" aria-hidden="true">
          <ResponsiveContainer width="100%" height="100%">
            <PieChart accessibilityLayer={false}>
              <Pie data={slices} dataKey="value" nameKey="label" innerRadius="67%" outerRadius="95%"
                stroke="var(--chart-surface)" strokeWidth={2} startAngle={90} endAngle={-270}
                rootTabIndex={-1} isAnimationActive={false} />
              {total > 0 && <Tooltip content={tooltip} isAnimationActive={false} />}
            </PieChart>
          </ResponsiveContainer>
        </div>
        <div className="report-donut-center">
          <strong>{number.format(total)}</strong>
          <span>全部订单</span>
        </div>
      </div>
      <ul className="report-donut-labels" aria-label="订单状态明细">
        {data.map(({ label, value, fill }) => (
          <li key={label}>
            <i style={{ background: fill }} aria-hidden="true" />
            <span>{label}</span>
            <strong>{orderCount(value)}</strong>
            <span>{percent(value)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
