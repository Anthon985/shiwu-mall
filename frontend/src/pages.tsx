import { categories, customers, date, imageUrl, inbox, initialFilters, last, money, openClaim, orderList, products, seller, units, userName, validTotal, type Dialog, type Filters, type Order, type Page, type Snapshot } from "./model";
import { Action, Empty, Footer, Heading, Icon, Search, SelectFilter, Stats, Status, Table, UnreadBadge, type FilterProps } from "./ui";

export type PageProps = FilterProps & {
  state: Snapshot;
  navigate: (page: Page, filters?: Filters) => void;
  open: (dialog: Dialog) => void;
};

export function Dashboard(props: PageProps) {
  const { state, navigate, open } = props;
  const allProducts = products(state);
  const statuses = ["已提交", "已发货", "已完成", "已取消"];
  const counts = statuses.map(status => state.orders.filter(order => order.status === status).length);
  const [pending, shipped, completed] = counts;
  const accounts = customers(state);
  const today = new Date();
  const days = Array.from({ length: 7 }, (_, index) => {
    const point = new Date(today);
    point.setDate(today.getDate() - 6 + index);
    return { label: `${point.getMonth() + 1}/${point.getDate()}`,
      count: state.orders.filter(order => new Date(order.createdAt).toDateString() === point.toDateString()).length };
  });
  const max = Math.max(1, ...days.map(day => day.count));
  const showOrders = (status: string) => navigate("orders", { ...initialFilters, status });
  return <>
    <Heading title="运营概览" description="商品、订单与履约进度" />
    <section className="welcome-panel"><div><h2>订单待办</h2><p>{pending ? `当前有 ${pending} 笔新订单等待处理，记得及时安排发货。` : "待处理订单已清空，可以继续整理商品。"}</p></div>
      <div className="welcome-action"><span className="welcome-icon"><Icon name="box-seam" /></span><Action variant="primary" data-action="pending-orders" onClick={() => showOrders("已提交")}>处理订单 <Icon name="arrow-right" /></Action></div>
    </section>
    <Stats items={[
      ["money", "有效订单金额", money(validTotal(state.orders)), "已排除取消订单"],
      ["orders", "累计订单", state.orders.length, pending + " 笔待发货"],
      ["products", "在售商品", allProducts.filter(product => product.active).length, `共 ${allProducts.length} 件商品`],
      seller(state) ? ["done", "已完成订单", completed, shipped + " 笔运输中"] :
        ["users", "平台账号", accounts.length, accounts.filter(user => user.enabled === false).length + " 个已停用"],
    ]} />
    <div className="dashboard-grid">
      <section className="panel"><header className="panel-head"><h2>近七天订单</h2><span>按提交时间统计</span></header>
        <div className="chart"><div className="chart-label">提交订单数 / 笔</div><div className="chart-grid"><span /><span /><span /></div>
          <div className="bars">{days.map((day, index) => <div className="bar-column" key={day.label}><em>{day.count}</em><div className={index === 6 ? "bar last" : "bar"} style={{ height: Math.max(3, day.count / max * 105) }} /><small>{day.label}</small></div>)}</div>
        </div>
      </section>
      <section className="panel"><header className="panel-head"><h2>订单进度</h2><button data-page="orders" onClick={() => navigate("orders")}>全部订单 <Icon name="arrow-right" /></button></header>
        <div className="attention-list">{statuses.map((status, index) => <button key={status} className="attention-row" data-action="pending-orders" data-status={status}
          onClick={() => showOrders(status)}><span>{index === 0 ? "待发货" : status}</span><strong>{counts[index]} 笔 ›</strong></button>)}</div>
      </section>
    </div>
    <div className="dashboard-grid">
      <section className="panel"><header className="panel-head"><h2>最近订单</h2><button data-page="orders" onClick={() => navigate("orders")}>查看全部 <Icon name="arrow-right" /></button></header>
        <OrderTable {...props} rows={orderList(state.orders).slice(0, 4)} compact />
      </section>
      <section className="panel"><header className="panel-head"><h2>商品分类</h2>{!seller(state) && <button data-page="categories" onClick={() => navigate("categories")}>管理分类 <Icon name="arrow-right" /></button>}</header>
        <div className="catalog-summary">{categories(state).map(category => {
          const matches = allProducts.filter(product => product.category === category.name);
          return <div className="category-summary" key={category.id}>{matches.length ? <img src={imageUrl(matches[0])} alt="" /> : <span className="category-preview-placeholder"><Icon name="grid" /></span>}
            <div><h3>{category.name}</h3><p>{matches.filter(product => product.active).length} 件在售</p></div><strong>{matches.length}</strong></div>;
        })}{state.categories.length === 0 && <p className="no-data">暂无分类</p>}</div>
      </section>
    </div>
  </>;
}

export function Products(props: PageProps) {
  const { state, filters, open } = props;
  const rows = products(state).filter(product => product.name.toLowerCase().includes(filters.query.toLowerCase()) &&
    (!filters.category || product.category === filters.category) && (!filters.status || (product.active ? "在售" : "已下架") === filters.status));
  return <>
    <Heading title="商品管理" description="维护商品内容与价格，管理商城上架状态。">
      <Action variant="primary" data-action="new-product" onClick={() => open({ kind: "product", id: "" })}><Icon name="plus" /> 新增商品</Action>
    </Heading>
    <section className="panel"><div className="toolbar"><Search {...props} label="搜索商品名称" />
      <SelectFilter {...props} field="category" label="全部分类" options={categories(state).map(category => category.name)} />
      <SelectFilter {...props} field="status" label="全部状态" options={["在售", "已下架"]} /><span className="result-count">共 {rows.length} 件商品</span></div>
      {rows.length ? <Table headings={["商品", "分类", "售价", "状态", "操作"]}>{rows.map(product => {
        const { id, version, active, name } = product;
        const label = active ? "下架" : "上架";
        return <tr key={id}><td><div className="product-cell"><img src={imageUrl(product)} alt={name} /><div><strong>{name}</strong><small>{product.store} · {product.subtitle}</small></div></div></td>
          <td data-label="分类">{product.category}</td><td data-label="售价" className="money">{money(product.price)}</td>
          <td data-label="状态"><Status>{active ? "在售" : "已下架"}</Status></td>
          <td><div className="table-actions">
            <button className="table-action" data-action="edit-product" data-id={id} onClick={() => open({ kind: "product", id })}>编辑</button>
            <button className="table-action muted" data-action="toggle-product" data-id={id} onClick={() => open({ kind: "confirm", title: label + "商品？",
              description: name + (active ? "下架后，用户端会更新商品状态。" : "上架后，用户即可浏览和加购。"), label,
              route: "product", data: { id, op: "toggle", active: !active, version }, success: "商品状态已更新" })}>{label}</button>
            <button className="table-action red" data-action="delete-product" data-id={id} onClick={() => open({ kind: "confirm", title: "移除商品？",
              description: "商品将从管理列表和商城目录移除，已有订单继续保存购买时的商品信息。", label: "移除",
              route: "product", data: { id, op: "delete", version }, success: "商品已移除" })}>移除</button>
          </div></td></tr>;
      })}</Table> : <Empty {...props} title="没有找到符合条件的商品" />}
      <Footer note="商品修改后同步到用户端" total={rows.length + " 条"} />
    </section>
  </>;
}

export function Categories(props: PageProps) {
  const { state, filters, open } = props;
  const rows = categories(state).filter(category => category.name.includes(filters.query));
  const allProducts = products(state);
  return <>
    <Heading title="分类管理" description="整理商城分类，调整首页分类展示顺序。"><Action variant="primary" data-action="new-category" onClick={() => open({ kind: "category", id: "" })}><Icon name="plus" /> 新增分类</Action></Heading>
    <section className="panel"><div className="toolbar"><Search {...props} label="搜索分类名称" /><span className="result-count">共 {rows.length} 个分类</span></div>
      {rows.length ? <Table headings={["分类名称", "商品数量", "在售商品", "展示顺序", "操作"]}>{rows.map(({ id, name, sort }) => {
        const matches = allProducts.filter(product => product.category === name);
        return <tr key={id}><td><div className="product-cell"><span className="category-preview-placeholder"><Icon name="grid" /></span><strong>{name}</strong></div></td>
          <td data-label="商品数量">{matches.length} 件</td><td data-label="在售商品">{matches.filter(product => product.active).length} 件</td><td data-label="展示顺序">{sort}</td>
          <td><div className="table-actions"><button className="table-action" data-action="edit-category" data-id={id} onClick={() => open({ kind: "category", id })}>编辑</button>
            <button className="table-action red" data-action="delete-category" data-id={id} onClick={() => open({ kind: "confirm", title: "删除分类？",
              description: "分类下的商品需先调整归属或移除，删除后首页分类入口同步更新。", label: "删除", route: "category", data: { id, op: "delete" }, success: "分类已删除" })}>删除</button></div></td>
        </tr>;
      })}</Table> : <Empty {...props} title="暂无符合条件的分类" />}
      <Footer note="分类顺序数值越小，首页位置越靠前" total={rows.length + " 条"} />
    </section>
  </>;
}

function OrderTable({ rows, compact, ...props }: PageProps & { rows: Order[]; compact?: boolean }) {
  if (!rows.length) return <Empty {...props} title="暂无符合条件的订单" />;
  return <Table headings={["订单编号", ...(compact ? [] : ["用户与收货人", "商品与件数"]), "订单金额", "状态", "操作"]}>
    {rows.map(order => <tr key={order.id}><td><span>{order.number}</span><div className="order-secondary">{date(order.createdAt)}</div></td>
      {!compact && <><td data-label="用户与收货人"><strong>{userName(props.state, order.userId)}</strong><div className="order-secondary">{order.recipient.name}</div></td>
        <td data-label="商品与件数"><div className="sold-item"><img src={imageUrl(order.items[0])} alt="" /><div><b>{order.items[0]?.name}</b><small>{order.store} · 共 {units(order)} 件</small></div></div></td></>}
      <td data-label="订单金额" className="money">{money(order.total)}</td><td data-label="状态" className="row-status"><Status>{order.status}</Status></td>
      <td><button className="table-action" data-action="order-detail" data-id={order.id} onClick={() => props.open({ kind: "order", id: order.id })}>
        {order.status === "已提交" ? "查看 / 发货" : "查看详情"}</button></td></tr>)}
  </Table>;
}

export function Orders(props: PageProps) {
  const { state, filters, setFilters, open } = props;
  const query = filters.query.trim().toLowerCase();
  const pool = orderList(state.orders).filter(order => (!filters.userId || order.userId === filters.userId || order.sellerId === filters.userId) &&
    [order.number, order.store, order.buyer?.nickname, order.buyer?.uid, userName(state, order.userId), order.recipient.name, order.shipment?.company, order.shipment?.tracking,
      ...order.items.map(item => item.name)].some(value => value?.toLowerCase().includes(query)));
  const rows = pool.filter(order => !filters.status || order.status === filters.status);
  const cases = inbox(pool);
  return <>
    <Heading title="订单管理" description="按状态处理订单，输入商品名称、物流单号或收货人快速查找。" />
    <section className="panel cases" id="workspace-inbox" aria-labelledby="workspace-inbox-title" tabIndex={-1}><h2 id="workspace-inbox-title">退换货与消息 <small>处理中 {cases.filter(openClaim).length}</small></h2><div>
      {cases.map(item => <button key={item.id} className="case" data-action="chat" data-id={item.id} onClick={() => open({ kind: "chat", id: item.id })}>
        <img src={imageUrl(item.item)} alt="" /><span><strong>{item.item?.name} {item.spec} · {item.kind}</strong>
          <small>{item.buyer?.nickname} · {item.buyer?.uid}　{last(item.messages)?.body || item.reason}</small></span>
        {!!item.unreadMessages && <small className="chat-screen-reader">{item.unreadMessages} 条未读</small>}
        <UnreadBadge count={item.unreadMessages} /><b>{item.stage} ›</b>
      </button>)}
      {!cases.length && <p className="inbox-empty">暂无售后消息</p>}
    </div></section>
    <section className="panel order-board"><div className="toolbar"><Search {...props} label="搜订单号、用户、收货人、商品或物流" />
      {filters.userId && <Action className="small" data-action="clear-user-filter" onClick={() => setFilters({ ...filters, userId: undefined })}>{userName(state, filters.userId)} 的订单 ×</Action>}
      <button className="clear-orders" data-action="clear-filters" onClick={() => setFilters(initialFilters)}>重置筛选</button>
      <span className="result-count">筛选内有效金额 <strong>{money(validTotal(rows))}</strong></span></div>
      <div className="order-filters" role="group" aria-label="订单状态">{["", "已提交", "已发货", "已完成", "已取消"].map(status =>
        <button key={status} data-action="order-filter" data-status={status} aria-pressed={filters.status === status} onClick={() => setFilters({ ...filters, status })}>
          {status === "已提交" ? "待发货" : status || "全部"} <span>{status ? pool.filter(order => order.status === status).length : pool.length}</span></button>)}</div>
      <OrderTable {...props} rows={rows} /><Footer note="有效金额不含已取消订单" total={rows.length + " 笔"} />
    </section>
  </>;
}

export function Users(props: PageProps) {
  const { state, filters, open, navigate } = props;
  const rows = customers(state).filter(user => [user.username, user.nickname, user.uid].join(" ").toLowerCase().includes(filters.query.toLowerCase()) &&
    (!filters.status || (user.enabled !== false ? "正常" : "已停用") === filters.status));
  return <>
    <Heading title="用户管理" description="管理买家与卖家，查看关联订单。"><Action variant="primary" data-action="new-seller" onClick={() => open({ kind: "seller" })}>开通卖家账号</Action></Heading>
    <section className="panel"><div className="toolbar"><Search {...props} label="搜索用户名" /><SelectFilter {...props} field="status" label="全部状态" options={["正常", "已停用"]} />
      <span className="result-count">共 {rows.length} 位用户</span></div>
      {rows.length ? <Table headings={["用户", "注册时间", "订单数量", "有效订单金额", "账号状态", "操作"]}>{rows.map(user => {
        const { id, username, role } = user;
        const orders = state.orders.filter(order => (role === "seller" ? order.sellerId : order.userId) === id);
        const enabled = user.enabled !== false;
        const label = enabled ? "停用" : "启用";
        return <tr key={id}><td><div className="user-cell"><span className="user-avatar">{username[0]?.toUpperCase()}</span><div><strong>{username}</strong><small>{user.nickname} · {user.uid} · {role === "seller" ? "卖家" : "买家"}</small></div></div></td>
          <td data-label="注册时间">{date(user.createdAt)}</td><td data-label="订单数量">{orders.length} 笔</td><td data-label="有效订单金额" className="money">{money(validTotal(orders))}</td>
          <td data-label="账号状态"><Status>{enabled ? "正常" : "已停用"}</Status></td><td><div className="table-actions">
            <button className="table-action" data-action="user-orders" data-id={id} onClick={() => navigate("orders", { ...initialFilters, userId: id })}>查看订单</button>
            <button className={`table-action ${enabled ? "red" : ""}`} data-action="toggle-user" data-id={id} onClick={() => open({ kind: "confirm", title: label + "用户账号？",
              description: username + (enabled ? "停用后将退出当前会话，购物车和订单仍按该用户保存。" : "启用后可以重新登录，继续使用已有数据。"),
              route: "user", label, data: { id, enabled: !enabled }, success: "用户状态已更新" })}>{label}</button>
            <button className="table-action red" data-action="delete-user" data-id={id} onClick={() => open({ kind: "confirm", title: "永久删除账号？",
              description: `将移除 ${username} 的账号资料、地址和购物车，注销所有会话。${role === "seller" ? "店铺商品将下架，未完成订单由平台接手。" : ""}历史订单保留，此操作无法撤销。`,
              route: "user", label: "确认删除", data: { id, op: "delete" }, success: "账号已删除" })}>删除账号</button>
          </div></td></tr>;
      })}</Table> : <Empty {...props} title="没有找到符合条件的用户" />}
      <Footer note="停用后该账号需重新启用才能登录" total={rows.length + " 条"} />
    </section>
  </>;
}
