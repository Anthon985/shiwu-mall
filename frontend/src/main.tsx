import { useCallback, useEffect, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import { ApiError, getToken, request, setToken } from "./api";
import { Analytics } from "./analytics";
import { DialogHost } from "./dialogs";
import { errorText } from "./forms";
import { Login } from "./login";
import { inbox, initialFilters, openClaim, pages, seller, type Dialog, type Filters, type Page, type Snapshot } from "./model";
import { Categories, Dashboard, Orders, Products, Users } from "./pages";
import { Action, Brand, Glyph, Icon, StoreAvatar, UnreadBadge } from "./ui";

type Tone = "success" | "error" | "warning";
type Session = { snapshot: Snapshot | null; loading: boolean; failed: boolean };
function Workspace() {
  const [session, setSession] = useState<Session>({ snapshot: null, loading: Boolean(getToken()), failed: false });
  const [page, setPage] = useState<Page>("dashboard");
  const [filters, setFilters] = useState<Filters>(initialFilters);
  const [dialog, setDialog] = useState<Dialog | null>(null);
  const [inboxJump, setInboxJump] = useState(false);
  const [busy, setBusy] = useState(false);
  const [sync, setSync] = useState({ pending: false, failed: false, at: Date.now() });
  const [toast, setToast] = useState({ message: "", tone: "success" as Tone, visible: false });
  const toastTimer = useRef<number | undefined>(undefined);
  const generation = useRef(0);
  const fetching = useRef(false);
  const writing = useRef(false);

  const notify = useCallback((message: string, tone: Tone = "success") => {
    clearTimeout(toastTimer.current);
    setToast({ message, tone, visible: true });
    toastTimer.current = window.setTimeout(() => setToast(value => ({ ...value, visible: false })), 2500);
  }, []);
  useEffect(() => () => clearTimeout(toastTimer.current), []);

  const clearSession = useCallback(() => {
    generation.current++;
    setToken("");
    setDialog(null);
    setSession({ snapshot: null, loading: false, failed: false });
  }, []);
  const accept = useCallback((snapshot: Snapshot) => {
    setSession({ snapshot, loading: false, failed: false });
    setSync(previous => ({ ...previous, at: Date.now(), failed: false }));
  }, []);
  const restore = useCallback(async () => {
    const token = getToken();
    if (!token) return;
    const version = generation.current;
    setSession({ snapshot: null, loading: true, failed: false });
    try {
      const result = await request<Snapshot>("admin/state", {}, token);
      if (generation.current === version) accept(result);
    } catch (error) {
      if (generation.current !== version) return;
      if (error instanceof ApiError && error.status === 401) clearSession();
      else setSession({ snapshot: null, loading: false, failed: true });
    }
  }, [accept, clearSession]);
  useEffect(() => { void restore(); }, [restore]);

  async function login(username: string, password: string) {
    if (writing.current) return;
    writing.current = true;
    setBusy(true);
    try {
      const { token, ...snapshot } = await request<Snapshot & { token: string }>("admin/login", { username, password }, "");
      generation.current++;
      setToken(token);
      setPage("dashboard");
      setFilters(initialFilters);
      accept(snapshot);
      notify("已登录商家工作台");
    } finally { writing.current = false; setBusy(false); }
  }
  const refresh = useCallback(async (manual = false) => {
    const token = getToken();
    if (!token || fetching.current || writing.current || (!manual && document.hidden)) return;
    const version = generation.current;
    fetching.current = true;
    setSync(previous => ({ ...previous, pending: true }));
    try {
      const snapshot = await request<Snapshot>("admin/state", {}, token);
      if (version !== generation.current) return;
      accept(snapshot);
      if (manual) notify("商城数据已更新");
      return snapshot;
    } catch (error) {
      if (version !== generation.current) return;
      if (error instanceof ApiError && error.status === 401) clearSession();
      else setSync(previous => ({ ...previous, failed: true }));
      if (manual) notify(errorText(error), "error");
    } finally {
      fetching.current = false;
      setSync(previous => ({ ...previous, pending: false }));
    }
  }, [accept, clearSession, notify]);
  const signedIn = Boolean(session.snapshot);
  useEffect(() => {
    if (!signedIn) return;
    const update = () => void refresh();
    const timer = window.setInterval(update, 6000);
    window.addEventListener("focus", update);
    return () => { clearInterval(timer); window.removeEventListener("focus", update); };
  }, [signedIn, refresh]);
  useEffect(() => { window.scrollTo(0, 0); }, [page]);
  useEffect(() => {
    if (!inboxJump || page !== "orders") return;
    const inbox = document.getElementById("workspace-inbox");
    inbox?.focus({ preventScroll: true });
    inbox?.scrollIntoView({ block: "start" });
    setInboxJump(false);
  }, [inboxJump, page]);

  const markRead = useCallback(async (id: string, throughId: number) => {
    const token = getToken();
    if (!token || document.hidden) return false;
    await request("admin/message/read", { id, throughId }, token);
    if (getToken() === token) void refresh();
    return true;
  }, [refresh]);

  async function mutate(route: string, data: object, success?: string) {
    if (writing.current) throw new Error("正在处理上一项操作，请稍候");
    const token = getToken();
    writing.current = true;
    generation.current++;
    setBusy(true);
    try {
      const result = await request<Snapshot>("admin/" + route, data, token);
      if (getToken() === token) { accept(result); if (success) notify(success); }
      return result;
    } catch (error) {
      if (getToken() === token && error instanceof ApiError && error.status === 401) clearSession();
      throw error;
    } finally {
      writing.current = false;
      setBusy(false);
    }
  }
  async function logout() {
    if (writing.current) return;
    writing.current = true;
    const token = getToken();
    generation.current++;
    setBusy(true);
    try { await request("logout", {}, token); clearSession(); }
    catch (error) {
      if (error instanceof ApiError && error.status === 401) clearSession();
      else notify(errorText(error), "error");
    } finally { writing.current = false; setBusy(false); }
  }
  function navigate(next: Page, nextFilters = initialFilters) {
    setPage(next);
    setFilters(nextFilters);
  }
  function open(next: Dialog) {
    if (next.kind === "product" && !session.snapshot?.categories.length) {
      notify("请先添加商品分类", "warning");
      return;
    }
    setDialog(next);
  }
  const state = session.snapshot;
  let content;
  if (session.loading) content = <section className="page-loading" role="status"><p>正在加载…</p><div className="skeleton skeleton-title" /><div className="skeleton skeleton-photo" /></section>;
  else if (session.failed) content = <section className="load-failure" role="alert"><Icon name="exclamation-circle" /><h2>商城数据读取失败</h2>
    <p>请检查拾物服务是否启动，然后重试。</p><Action variant="primary" data-retry-load onClick={restore}>重新读取</Action></section>;
  else if (!state) content = <Login login={login} busy={busy} />;
  else {
    const isSeller = seller(state);
    const allowed = (Object.keys(pages) as Page[]).filter(key => !isSeller || !["users", "categories"].includes(key));
    const active = allowed.includes(page) ? page : "dashboard";
    const pending = state.orders.filter(order => order.status === "已提交").length + inbox(state.orders).filter(openClaim).length;
    const props = { state, filters, setFilters, navigate, open };
    const Content = { dashboard: Dashboard, analytics: Analytics, products: Products, categories: Categories, orders: Orders, users: Users }[active];
    const syncLabel = sync.pending ? "同步中…" : sync.failed ? "同步失败，重试" :
      "同步于 " + new Date(sync.at).toLocaleTimeString("zh-CN", { hour12: false });
    const unread = state.unreadMessages ?? 0;
    content = <><div className="admin-layout" inert={Boolean(dialog)}>
      <aside className="sidebar"><Brand /><nav className={isSeller ? "sidebar-nav store-nav" : "sidebar-nav"} aria-label="工作台导航">
        {allowed.map(key => <button type="button" key={key} className={active === key ? "nav-item active" : "nav-item"} data-page={key}
          aria-current={active === key ? "page" : undefined} onClick={() => navigate(key)}><Glyph name={key} />{pages[key]}
          {key === "orders" && pending > 0 && <span className="nav-count">{pending}</span>}</button>)}
      </nav><div className="sidebar-bottom"><p>拾物商城 · 本地服务</p></div></aside>
      <div className="main-shell"><header className="topbar"><div className="breadcrumb"><span>商家工作台</span><Icon name="chevron-right" /><strong>{pages[active]}</strong></div>
        <div className="topbar-right"><button type="button" title="同步最新商城数据" className={sync.failed ? "sync-button error" : "sync-button"} data-action="refresh"
          disabled={busy || sync.pending} onClick={() => refresh(true)}>{syncLabel}</button>
          <button type="button" className="inbox-button" title="消息" aria-label={unread ? `消息，${unread} 条未读` : "消息"}
            onClick={() => { navigate("orders"); setInboxJump(true); }}><Glyph name="messages" /><UnreadBadge count={unread} /></button>
          <div className="admin-account">{isSeller ? <button type="button" className="store-profile-button" aria-label="店铺资料"
            title="编辑店铺资料" disabled={busy} onClick={() => open({ kind: "store-profile" })}>
            <StoreAvatar avatar={state.admin.avatar} /><span className="store-profile-name">{state.admin.nickname || state.admin.username}</span>
          </button> : <><span className="admin-avatar">{state.admin.username[0]?.toUpperCase()}</span>
            <span>{state.admin.username} · {state.admin.uid} · 平台管理员</span></>}
            <button className="logout-link" data-action="logout" disabled={busy} onClick={logout}>退出</button>
          </div></div></header>
        <main className="main-content" id="admin-content"><Content {...props} /></main></div>
    </div>{dialog && <DialogHost state={state} dialog={dialog} busy={busy} mutate={mutate} markRead={markRead}
      open={next => setDialog(current => current === dialog ? next : current)}
      close={() => setDialog(current => current === dialog ? null : current)} reload={() => refresh(true)} />}</>;
  }
  return <>{content}<div id="admin-toast" className={toast.visible ? "admin-toast visible" : "admin-toast"} data-tone={toast.tone} role="status" aria-live="polite">{toast.message}</div></>;
}

createRoot(document.getElementById("admin-root")!).render(<Workspace />);
