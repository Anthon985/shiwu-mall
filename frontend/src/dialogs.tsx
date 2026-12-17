import { useEffect, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { categoryRules, cancelRules, errorText, Field, fieldValue, Form, productRules, sellerRules, shippingRules } from "./forms";
import { categories, date, imageUrl, inbox, last, money, openClaim, seller, userName, type Case, type Dialog, type Order, type Product, type Snapshot } from "./model";
import { Action, Icon, StoreAvatar } from "./ui";

export type Mutate = (route: string, data: object, success?: string) => Promise<Snapshot>;
export type DialogProps = {
  state: Snapshot;
  dialog: Dialog;
  busy: boolean;
  mutate: Mutate;
  markRead: (id: string, throughId: number) => Promise<boolean>;
  open: (dialog: Dialog) => void;
  close: () => void;
  reload: () => Promise<Snapshot | undefined>;
};
type LayoutProps = { title: string; children: ReactNode; footer: ReactNode };

function Layout({ title, children, footer }: LayoutProps) {
  return <><header className="drawer-head"><h2 id="modal-title">{title}</h2>
    <button type="button" className="close-button" data-action="close" aria-label="关闭"><Icon name="x-lg" /></button>
  </header><div className="drawer-body">{children}</div><footer className="drawer-footer">{footer}</footer></>;
}
export function DialogHost(props: DialogProps) {
  const { dialog, close, state } = props;
  const closeRef = useRef(close);
  closeRef.current = close;
  const section = useRef<HTMLElement>(null);
  const key = dialog.kind + ("id" in dialog ? dialog.id : "");
  const centered = ["category", "confirm", "cancel", "store-profile"].includes(dialog.kind);
  useEffect(() => {
    const previous = document.activeElement as HTMLElement | null;
    const overflow = document.body.style.overflow;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") { event.preventDefault(); closeRef.current(); }
      if (event.key !== "Tab") return;
      const panel = section.current;
      if (!panel) return;
      const focusable = [...panel.querySelectorAll<HTMLElement>("button:not(:disabled),input:not(:disabled),textarea:not(:disabled),select:not(:disabled),a[href]")]
        .filter(element => element.getClientRects().length && !element.closest("[hidden]"));
      const first = focusable[0], last = focusable[focusable.length - 1];
      const active = document.activeElement;
      const target = !panel.contains(active) ? (event.shiftKey ? last : first) :
        event.shiftKey && active === first ? last : !event.shiftKey && active === last ? first : undefined;
      if (target) { event.preventDefault(); target.focus(); }
    };
    document.body.style.overflow = "hidden";
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = overflow;
      if (previous?.isConnected) previous.focus();
      else document.querySelector<HTMLElement>(".nav-item.active")?.focus();
    };
  }, []);
  useEffect(() => {
    const panel = section.current;
    (panel?.querySelector<HTMLElement>('input:not([type="file"]):not([type="hidden"]),textarea,select') ??
      panel?.querySelector<HTMLElement>("button"))?.focus();
  }, [key]);
  let content: ReactNode;
  switch (dialog.kind) {
    case "product": content = <ProductEditor key={key} {...props} id={dialog.id} />; break;
    case "category": content = <CategoryEditor key={key} {...props} id={dialog.id} />; break;
    case "seller": content = <SellerEditor {...props} />; break;
    case "store-profile": content = seller(state) ? <StoreProfile {...props} /> : <Unavailable close={close} />; break;
    case "confirm": content = <Confirm {...props} spec={dialog} />; break;
    case "order": {
      const order = state.orders.find(item => item.id === dialog.id);
      content = order ? <OrderDetail key={key} {...props} order={order} /> : <Unavailable close={close} />;
      break;
    }
    case "cancel": content = <CancelOrder key={key} {...props} id={dialog.id} />; break;
    case "chat": {
      const item = inbox(state.orders).find(claim => claim.id === dialog.id);
      content = item ? <Conversation key={key} {...props} item={item} /> : <Unavailable close={close} />;
      break;
    }
  }
  return createPortal(<div className={centered ? "overlay modal-overlay" : "overlay"}
    onClick={event => {
      if (event.target instanceof Element && event.target.closest(".close-button")) closeRef.current();
    }}>
    <section ref={section} className={centered ? "modal" : "drawer"} role="dialog" aria-modal="true" aria-labelledby="modal-title">
      {content}
    </section>
  </div>, document.getElementById("modal-root")!);
}
function Unavailable({ close }: { close: () => void }) {
  return <Layout title="记录已不可用" footer={<Action onClick={close}>关闭</Action>}><p>该记录可能已移除，请返回列表。</p></Layout>;
}
function FormFooter({ id, busy, label, close, danger }: { id: string; busy: boolean; label: string; close: () => void; danger?: boolean }) {
  return <><Action onClick={close} data-action="close">取消</Action>
    <Action variant={danger ? "danger" : "primary"} disabled={busy} type="submit" form={id}>{label}</Action></>;
}
function Confirm({ spec, busy, mutate, close, open, reload }: DialogProps & { spec: Extract<Dialog, { kind: "confirm" }> }) {
  const [error, setError] = useState("");
  return <Layout title={spec.title} footer={<><Action onClick={close} data-action="close">取消</Action>
    <Action variant="primary" id="confirm-action" disabled={busy} onClick={async () => {
      setError("");
      try {
        await mutate(spec.route, spec.data, spec.success);
        if (spec.orderId) open({ kind: "order", id: spec.orderId });
        else close();
      } catch (failure) { setError(errorText(failure)); }
    }}>{busy ? "处理中…" : spec.label}</Action></>}>
    <p className="confirm-copy">{spec.description}</p>
    {error && <div className="persistent-feedback" role="alert">{error}{spec.orderId && <><br /><Action onClick={async () => {
      if (await reload()) open({ kind: "order", id: spec.orderId! });
    }}>重新读取订单</Action></>}</div>}
  </Layout>;
}

const sampleImages = [
  ["headphones", "轻音无线头戴耳机"], ["keyboard", "留白桌面键盘"], ["backpack", "城市轻旅双肩包"],
  ["cup", "日常陶瓷杯"], ["lamp", "暖光阅读台灯"], ["notebook", "灵感随身笔记本"],
  ["speaker", "方寸蓝牙音箱"], ["camera", "时刻随拍相机"], ["bottle", "随行饮水瓶"],
];
const acceptedImages = "image/jpeg,image/png,image/webp";
const defaultProduct = (category: string): Product => ({
  id: "", name: "", subtitle: "", price: 0, category, image: "headphones", description: "", material: "", active: true,
});
type SpecDraft = { key: number; name: string; price: string; image: string };

function checkImage(file: File) {
  if (!acceptedImages.split(",").includes(file.type) || file.size > 2 * 1024 * 1024) {
    throw new Error("请选择 2MB 以内的 JPG、PNG 或 WebP 图片");
  }
}
function readImage(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("图片读取失败，请重新选择"));
    reader.onload = () => resolve(String(reader.result));
    reader.readAsDataURL(file);
  });
}
async function readVariantImage(file: File) {
  const bitmap = await createImageBitmap(file, { resizeWidth: 320, resizeHeight: 320, resizeQuality: "high" });
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 320;
  try {
    const context = canvas.getContext("2d", { alpha: false });
    if (!context) throw new Error("图片读取失败，请重新选择");
    context.drawImage(bitmap, 0, 0);
    const image = canvas.toDataURL("image/jpeg", 0.72);
    if (image.length > 65559) throw new Error("规格图片压缩后仍过大，请更换图片");
    return image;
  } finally { bitmap.close(); }
}

const storeProfileRules = { nickname: { max: 24, message: "请填写 1 至 24 字的店铺名称" } };

function StoreProfile({ state, busy, close, mutate }: DialogProps) {
  const [avatar, setAvatar] = useState(state.admin.avatar || "");
  const [reading, setReading] = useState(false);
  const [error, setError] = useState("");
  const fileInput = useRef<HTMLInputElement>(null);

  async function upload(file: File) {
    setError("");
    setReading(true);
    try {
      checkImage(file);
      const bitmap = await createImageBitmap(file);
      try {
        const canvas = document.createElement("canvas");
        canvas.width = canvas.height = 192;
        const context = canvas.getContext("2d", { alpha: false });
        if (!context) throw new Error("无法处理头像");
        const side = Math.min(bitmap.width, bitmap.height);
        context.fillStyle = "#fff";
        context.fillRect(0, 0, canvas.width, canvas.height);
        context.drawImage(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side, 0, 0, canvas.width, canvas.height);
        setAvatar(canvas.toDataURL("image/jpeg", 0.85));
      } finally { bitmap.close(); }
    } catch (failure) { setError(errorText(failure)); }
    finally { setReading(false); }
  }

  return <Layout title="店铺资料" footer={<FormFooter id="store-profile-form" busy={busy || reading}
    close={close} label={busy ? "保存中…" : "保存资料"} />}>
    <Form id="store-profile-form" rules={storeProfileRules} errorId="store-profile-error" disabled={busy || reading} submit={async values => {
      await mutate("profile", { nickname: fieldValue(values, "nickname"), avatar }, "店铺资料已保存");
      close();
    }}>
      <div className="store-avatar-editor">
        <StoreAvatar avatar={avatar} />
        <div className="store-avatar-actions">
          <input ref={fileInput} aria-label="选择店铺头像" type="file" accept={acceptedImages} hidden
            onChange={event => {
              const file = event.currentTarget.files?.[0];
              event.currentTarget.value = "";
              if (file) void upload(file);
            }} />
          <Action type="button" disabled={busy || reading} onClick={() => fileInput.current?.click()}>{reading ? "正在处理…" : "更换头像"}</Action>
          {avatar && <Action type="button" disabled={busy || reading} onClick={() => { setAvatar(""); setError(""); }}>恢复默认头像</Action>}
        </div>
      </div>
      {error && <p className="field-error" role="alert">{error}</p>}
      <Field label="店铺名称" name="nickname" defaultValue={state.admin.nickname || state.admin.username} />
      <p className="field-hint">买家会在商品和售后会话中看到店铺名称。</p>
      <dl className="store-profile-identity">
        <div><dt>登录账号</dt><dd>{state.admin.username}</dd></div>
        <div><dt>UID</dt><dd>{state.admin.uid}</dd></div>
      </dl>
    </Form>
  </Layout>;
}

function ProductEditor({ state, id, busy, close, mutate, reload }: DialogProps & { id: string }) {
  const ordered = categories(state);
  const [draft, setDraft] = useState(() => state.catalog.find(item => item.id === id) ?? defaultProduct(ordered[0]?.name ?? ""));
  const [generation, setGeneration] = useState(0);
  const [conflict, setConflict] = useState("");
  if (!ordered.length || (id && !draft.id)) return <Unavailable close={close} />;
  return <ProductForm key={generation} {...{ ordered, draft, busy, close, mutate, conflict, setConflict }}
    reloadProduct={async () => {
      const snapshot = await reload();
      if (!snapshot) return;
      const newer = snapshot.catalog.find(item => item.id === id && !item.deleted);
      if (!newer) { setConflict("商品已移除"); return; }
      setDraft(newer); setConflict(""); setGeneration(value => value + 1);
    }} />;
}
function ProductForm({ ordered, draft, busy, close, mutate, conflict, setConflict, reloadProduct }: {
  ordered: ReturnType<typeof categories>; draft: Product; busy: boolean; close: () => void; mutate: Mutate;
  conflict: string; setConflict: (value: string) => void; reloadProduct: () => Promise<void>;
}) {
  const [image, setImage] = useState(draft.image);
  const [specs, setSpecs] = useState<SpecDraft[]>(() => (draft.specs || []).map((spec, key) =>
    ({ key, name: spec.name, price: (spec.price / 100).toFixed(2), image: spec.image ?? "" })));
  const nextId = useRef(specs.length);
  const [price, setPrice] = useState((draft.price / 100).toFixed(2));
  const [reading, setReading] = useState<number[]>([]);
  const [error, setError] = useState("");
  const newestSpec = useRef<number | undefined>(undefined);
  const update = (key: number, changes: Partial<SpecDraft>) => {
    setSpecs(previous => previous.map(spec => spec.key === key ? { ...spec, ...changes } : spec));
  };
  async function upload(file: File | undefined, key = -1) {
    if (!file) return;
    setError("");
    setReading(previous => [...previous, key]);
    try {
      checkImage(file);
      if (key === -1) setImage(await readImage(file));
      else update(key, { image: await readVariantImage(file) });
    } catch (failure) { setError(errorText(failure)); }
    finally { setReading(previous => previous.filter(item => item !== key)); }
  }
  return <Layout title={draft.id ? "编辑商品" : "新增商品"}
    footer={<FormFooter id="product-form" label={busy ? "保存中…" : "保存商品"} busy={busy || Boolean(reading.length)} close={close} />}>
    {conflict && <div className="persistent-feedback" role="alert">{conflict}<br /><Action onClick={reloadProduct}>放弃本次编辑，加载最新商品</Action></div>}
    {error && <div className="persistent-feedback" role="alert">{error}</div>}
    <div onChange={event => {
      const field = event.target as HTMLInputElement;
      if (field.name === "price") setPrice(field.value);
    }}>
      <Form id="product-form" errorId="editor-error" rules={productRules} disabled={busy || Boolean(reading.length)} submit={async values => {
        const variants = specs.map(spec => {
          if (!spec.name.trim() || !/^\d{1,7}(\.\d{1,2})?$/.test(spec.price.trim())) throw new Error("请填写规格名称和有效单价");
          return { name: spec.name.trim(), price: Math.round(Number(spec.price) * 100), image: spec.image };
        });
        try {
          await mutate("product", {
            id: draft.id, version: draft.version, name: fieldValue(values, "name"), subtitle: fieldValue(values, "subtitle"),
            category: fieldValue(values, "category"), price: Math.round(Number(fieldValue(values, "price")) * 100),
            description: fieldValue(values, "description"), material: fieldValue(values, "material"),
            image, active: values.has("active"), deleted: false, specs: variants,
          }, "商品已保存，用户端已同步");
          close();
        } catch (failure) {
          if (errorText(failure).includes("商品已变化")) setConflict(errorText(failure));
          else throw failure;
        }
      }}>
        <Field name="name" label="商品名称" defaultValue={draft.name} placeholder="请输入商品名称" />
        <Field name="subtitle" label="商品简述" defaultValue={draft.subtitle} placeholder="一句话介绍商品" />
        <div className="field-row"><Field name="category" label="所属分类" defaultValue={draft.category} options={ordered.map(category => category.name)} />
          <Field name="price" label="售价 / 元" inputMode="decimal" defaultValue={(draft.price / 100).toFixed(2)} placeholder="0.00" /></div>
        <section className="spec-box field"><span>可选规格 · 单价（元）</span><small>可为各规格上传图片，未上传时使用商品主图。最低规格价用于商品展示。</small>
          <div id="specs">{specs.map(spec => <div className="spec-row" key={spec.key} data-image={spec.image}>
            <input aria-label="规格名称" placeholder="如 米白 · 大号" maxLength={36} value={spec.name} ref={input => {
              if (input && newestSpec.current === spec.key) { input.focus(); newestSpec.current = undefined; }
            }} onChange={event => update(spec.key, { name: event.target.value })} />
            <input aria-label="规格售价" inputMode="decimal" placeholder="元" value={spec.price} onChange={event => update(spec.key, { price: event.target.value })} />
            <button type="button" data-action="remove-spec" className="table-action red" disabled={reading.includes(spec.key)}
              onClick={() => setSpecs(previous => previous.filter(row => row.key !== spec.key))}>移除</button>
            <div className="spec-image">{spec.image && <img src={imageUrl(spec)} alt="规格图片预览" />}
              <label className="upload-label">上传规格图<input type="file" className="spec-image-file" aria-label="上传规格图" accept={acceptedImages}
                disabled={reading.includes(spec.key)} onChange={event => { void upload(event.target.files?.[0], spec.key); event.target.value = ""; }} /></label>
              {spec.image && <button type="button" data-action="clear-spec-image" className="table-action" disabled={reading.includes(spec.key)}
                onClick={() => update(spec.key, { image: "" })}>使用主图</button>}
            </div></div>)}</div>
          <Action className="small" data-action="add-spec" onClick={() => {
            if (specs.length >= 24) { setError("最多 24 种规格"); return; }
            const key = nextId.current++;
            newestSpec.current = key;
            setSpecs(previous => [...previous, { key, name: "", price: (Number(price) || 0).toFixed(2), image: "" }]);
          }}>＋ 添加规格</Action>
        </section>
        <div className="field"><span>商品图片</span><div className="image-current">
          <img id="image-preview" src={imageUrl({ image })} alt="当前商品图片" aria-busy={reading.includes(-1)} />
          <label className="upload-label"><Icon name="plus" /> 上传图片<input type="file" id="product-image-file" accept={acceptedImages} disabled={reading.includes(-1)}
            onChange={event => { void upload(event.target.files?.[0]); event.target.value = ""; }} /></label>
        </div><div className="image-options">{sampleImages.map(([asset, name]) => <button type="button" className={`image-option ${image === asset ? "active" : ""}`}
          data-action="choose-image" data-image={asset} key={asset} aria-label={`使用${name}图片`} disabled={reading.includes(-1)} onClick={() => setImage(asset)}>
          <img src={imageUrl({ image: asset })} alt={name} /></button>)}</div>
          <small className="field-hint" role="status">{reading.length ? "图片读取中…" : "支持 JPG、PNG、WebP，单张不超过 2MB"}</small></div>
        <Field name="description" label="商品介绍" rows={3} defaultValue={draft.description} placeholder="介绍用途、特点和使用场景" />
        <Field name="material" label="商品信息" defaultValue={draft.material} placeholder="材质、包装或其他说明" />
        <label className="switch-field"><span>立即上架<small>上架后可在用户端浏览和加购</small></span>
          <input name="active" className="switch" type="checkbox" defaultChecked={draft.active} /></label>
      </Form>
    </div>
  </Layout>;
}

function CategoryEditor({ state, id, busy, close, mutate }: DialogProps & { id: string }) {
  const category = state.categories.find(item => item.id === id);
  return <Layout title={id ? "编辑分类" : "新增分类"} footer={<FormFooter id="category-form" busy={busy} label="保存分类" close={close} />}>
    <Form id="category-form" rules={categoryRules} errorId="editor-error" disabled={busy} submit={async values => {
      await mutate("category", { id, name: fieldValue(values, "name"), sort: Number(fieldValue(values, "sort")) }, "分类已保存"); close();
    }}><Field label="分类名称" name="name" placeholder="请输入分类名称" defaultValue={category?.name} />
      <Field label="展示顺序" name="sort" type="number" min={0} max={999} defaultValue={category?.sort ?? 40} />
      <p className="field-hint">名称修改后同步更新该分类下的商品。</p></Form>
  </Layout>;
}
function SellerEditor({ busy, close, mutate }: DialogProps) {
  return <Layout title="开通卖家账号" footer={<FormFooter id="seller-form" busy={busy} label="开通账号" close={close} />}>
    <Form id="seller-form" rules={sellerRules} errorId="editor-error" disabled={busy} submit={async values => {
      await mutate("seller", { username: fieldValue(values, "username"), password: fieldValue(values, "password", true) }, "卖家账号已开通"); close();
    }}><Field label="卖家账号" name="username" placeholder="4–20 位字母、数字或下划线" />
      <Field label="初始密码" name="password" type="password" autoComplete="new-password" placeholder="8–64 位" />
      <p>卖家只能管理本店商品和订单，查看本店数据。</p></Form>
  </Layout>;
}
function DetailRow({ label, value }: { label: string; value: ReactNode }) {
  return <div className="detail-row"><span>{label}</span><strong>{value}</strong></div>;
}
function OrderDetail({ order, state, busy, mutate, open, close, reload }: DialogProps & { order: Order }) {
  const { id, shipment } = order;
  const [failure, setFailure] = useState("");
  const history = order.history ?? [{ status: "已提交", at: order.createdAt, actor: "用户" }];
  const footer = order.status === "已提交" ? <>
    <Action variant="danger" data-action="cancel-order" data-id={id} disabled={busy} onClick={() => open({ kind: "cancel", id })}>取消订单</Action>
    <Action variant="primary" type="submit" form="shipment-form" data-action="ship-order" data-id={id} disabled={busy}>{busy ? "发货中…" : "确认发货"}</Action>
  </> : <><Action onClick={close} data-action="close">关闭</Action>{order.status === "已发货" && !seller(state) &&
    <Action variant="primary" data-action="complete-order" data-id={id} onClick={() => open({ kind: "confirm", title: "标记订单完成？",
      description: "请核对该订单已完成履约。用户端会同步显示已完成状态。", label: "标记完成", route: "order",
      data: { id, status: "已完成" }, success: "订单已完成", orderId: id })}>标记为已完成</Action>}</>;
  return <Layout title="订单详情" footer={footer}>
    {failure && <div className="persistent-feedback" role="alert">{failure}<br />
      <Action data-action="reload-order" data-id={id} onClick={async () => { if (await reload()) setFailure(""); }}>重新读取订单</Action></div>}
    <section className="order-detail-status"><Icon name="box-seam" /><div><h3>订单{order.status}</h3><p>{order.number}</p></div></section>
    <section className="detail-section"><h3>收货信息</h3><DetailRow label="店铺" value={order.store} /><DetailRow label="用户" value={userName(state, order.userId)} />
      <DetailRow label="收货人" value={order.recipient.name} /><DetailRow label="联系电话" value={order.recipient.phone} /><DetailRow label="收货地址" value={order.recipient.address} /></section>
    <section className="detail-section"><h3>商品明细</h3>{order.items.map(item => <div className="order-product" key={JSON.stringify([item.productId, item.spec])}>
      <img src={imageUrl(item)} alt={item.name} /><div><h4>{item.name} {item.spec}</h4><p>{money(item.price)} × {item.quantity}</p></div>
      <strong>{money(item.subtotal)}</strong></div>)}
      <div className="order-total"><span>订单合计</span><strong>{money(order.total)}</strong></div><DetailRow label="运费（包邮）" value="¥0.00" />
    </section>
    {shipment && <section className="detail-section"><h3>物流信息</h3><DetailRow label="物流公司" value={shipment.company} /><DetailRow label="物流单号" value={shipment.tracking} /></section>}
    {order.cancelReason && <section className="detail-section"><h3>取消原因</h3><p className="section-info">{order.cancelReason}</p></section>}
    <section className="order-history"><h3>处理记录</h3>{history.map((event, index) =>
      <div className="timeline" key={event.at + index}><div><p>{event.status} · {event.actor}</p><small>{date(event.at)}</small></div></div>)}</section>
    {order.status === "已提交" && <Form id="shipment-form" rules={shippingRules} errorId="shipment-error" className="ship-fields" disabled={busy} submit={async values => {
      setFailure("");
      try {
        await mutate("order", { id, status: "已发货", shipment: {
          company: fieldValue(values, "company"), tracking: fieldValue(values, "tracking"), at: new Date().toISOString(),
        } }, "订单已发货");
      } catch (error) { setFailure(errorText(error)); }
    }}><h3>安排发货</h3><Field label="物流公司" name="company" id="shipment-company" placeholder="例如 顺丰速运" />
      <Field label="物流单号" name="tracking" id="shipment-tracking" placeholder="请输入物流单号" /></Form>}
  </Layout>;
}
function CancelOrder({ id, busy, mutate, open }: DialogProps & { id: string }) {
  return <Layout title="取消订单" footer={<><Action data-action="back-order" data-id={id} onClick={() => open({ kind: "order", id })}>返回订单详情</Action>
    <Action variant="danger" type="submit" form="cancel-order-form" disabled={busy}>确认取消订单</Action></>}>
    <Form id="cancel-order-form" rules={cancelRules} errorId="editor-error" disabled={busy} submit={async values => {
      await mutate("order", { id, status: "已取消", cancelReason: fieldValue(values, "reason") }, "订单已取消");
      open({ kind: "order", id });
    }}><Field label="取消原因" name="reason" rows={3} placeholder="请说明取消原因，用户可在订单详情查看" /></Form>
  </Layout>;
}
function Conversation({ item, busy, mutate, markRead }: DialogProps & { item: Case }) {
  const [draft, setDraft] = useState("");
  const [error, setError] = useState("");
  const log = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLTextAreaElement>(null);
  const lastMessage = item.messages[item.messages.length - 1];
  useEffect(() => { if (log.current) log.current.scrollTop = log.current.scrollHeight; }, [lastMessage?.id]);
  const throughId = item.unreadMessages ?
    last(item.messages.filter(message => message.actor === "买家" && !message.readAt))?.id : undefined;
  useEffect(() => {
    if (!throughId) return;
    let pending = false;
    let sent = false;
    async function acknowledge() {
      if (pending || sent || document.hidden || !throughId) return;
      pending = true;
      try { sent = await markRead(item.id, throughId); }
      catch { /* The next synchronization retries while the conversation is open. */ }
      finally { pending = false; }
    }
    void acknowledge();
    const timer = window.setInterval(acknowledge, 6000);
    document.addEventListener("visibilitychange", acknowledge);
    return () => {
      clearInterval(timer);
      document.removeEventListener("visibilitychange", acknowledge);
    };
  }, [item.id, throughId, markRead]);
  const actions = item.stage === "待处理" ? [["已拒绝", "拒绝"], ["已同意", "同意"]] :
    item.stage === "已同意" ? [["已办结", "办结售后"]] : [];
  async function send(stage: string) {
    setError("");
    const body = draft.trim();
    if (!body && (!stage || stage === "已拒绝")) {
      setError(stage ? "请写明拒绝理由" : "请输入消息"); input.current?.focus(); return;
    }
    if (stage && !window.confirm(`确认将申请更新为「${stage}」？${stage === "已办结" ? "请先确认实际退换货已完成。" : ""}`)) return;
    try {
      await mutate(stage ? "decision" : "message", { id: item.id, body, stage });
      setDraft(value => value.trim() === body ? "" : value);
    } catch (failure) { setError(errorText(failure)); }
  }
  return <Layout title="售后沟通" footer={openClaim(item) ? [...actions, ["", "发送"]].map(([stage, label]) =>
    <Action key={label} variant={stage ? "secondary" : "primary"} data-action="reply" data-stage={stage} disabled={busy} onClick={() => send(stage)}>{label}</Action>) : "沟通已结束"}>
    <section id="conversation" data-id={item.id}><small>{item.orderId} · {date(item.createdAt)}</small><h3>{item.kind} · {item.stage}</h3>
      <p>{item.item?.name}　{item.spec} × {item.item?.quantity}</p><p>{item.buyer?.nickname} · {item.buyer?.uid}</p><p className="reason">{item.reason}　{item.note}</p>
      <div className="chat-log" ref={log}>{item.messages.map(message =>
        <div className="chat-row" key={message.id} data-author={message.actor}>
          {message.actor === "商家" && <span className="chat-receipt">{message.readAt ? "已读" : "未读"}</span>}
          <div className="chat-msg" data-author={message.actor}><small>{message.actor} · {date(message.createdAt)}</small>{message.body}</div>
        </div>)}</div>
    </section>
    <label className="field" id="reply" hidden={!openClaim(item)}><span>消息 / 处理说明</span><textarea ref={input} maxLength={500}
      placeholder="与买家协商，拒绝时请写明理由" value={draft} onChange={event => { setDraft(event.target.value); setError(""); }} /></label>
    {error && <div className="persistent-feedback" role="alert">{error}</div>}
  </Layout>;
}
