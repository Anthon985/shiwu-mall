import { useRef, useState } from "react";
import { Action, Brand, Icon } from "./ui";
import { Field, Form, fieldValue, loginRules } from "./forms";

// Illustration adapted from CareerCompass (arsh342). See CareerCompass-LICENSE.txt.
function Eyes({ x, y, light }: { x: number; y: number; light?: boolean }) {
  return <g transform={`translate(${x} ${y})`}><g className="gaze"><g className="lids">
    {light && <><circle r="12" fill="white" /><circle cx="44" r="12" fill="white" /></>}
    <g className="pupils"><circle r="6" /><circle cx="44" r="6" /></g>
  </g></g></g>;
}
export function Login({ login, busy }: { login: (username: string, password: string) => Promise<void>; busy: boolean }) {
  const [revealed, setRevealed] = useState(false);
  const [lean, setLean] = useState(false);
  const friends = useRef<SVGSVGElement>(null);
  return <main className="signin" onPointerMove={event => {
    if (event.pointerType !== "mouse" || matchMedia("(prefers-reduced-motion: reduce)").matches || !friends.current) return;
    const rect = friends.current.getBoundingClientRect();
    const axis = (value: number) => String(Math.max(-1, Math.min(1, value)));
    friends.current.style.setProperty("--dx", axis((event.clientX - rect.left) / rect.width - .5));
    friends.current.style.setProperty("--dy", axis((event.clientY - rect.top) / rect.height - .5));
  }}>
    <section className="signin-art"><Brand />
      <svg ref={friends} className={["shop-friends", lean && "lean", revealed && "away"].filter(Boolean).join(" ")} aria-hidden="true" viewBox="0 0 540 420" fill="#19253b">
        <path id="glint" d="M0 -23 Q2 -2 20 0 Q2 2 0 23 Q-2 2 -20 0 Q-2 -2 0 -23" fill="currentColor" transform="translate(57 152)" color="#6486f7" />
        <path d="M434 62 Q437 92 461 95 Q437 97 434 128 Q431 97 407 95 Q431 92 434 62" fill="#ff985c" />
        <circle cx="478" cy="57" r="7" fill="#7695f5" /><ellipse cx="270" cy="390" rx="258" ry="14" fill="#2949ae" opacity=".13" />
        <g className="parcel"><rect x="111" y="44" width="177" height="346" rx="14" fill="#6652f5" /><path d="M133 44h34v46l-17 -11 -17 11" fill="#adacff" /><Eyes x={192} y={118} light /></g>
        <g className="box"><rect x="277" y="130" width="119" height="260" rx="12" fill="#222c43" /><Eyes x={313} y={176} light /></g>
        <path d="M42 390v-61a116 116 0 0 1 232 0v61" fill="#ff9660" /><Eyes x={146} y={295} />
        <path d="M155 326q14 16 28 0" stroke="#19253b" strokeWidth="5" strokeLinecap="round" fill="none" />
        <path d="M385 253v-21a38 38 0 0 1 76 0v21" stroke="#edab30" strokeWidth="12" fill="none" />
        <path d="M344 390l9 -135q1 -10 10 -10h120q9 0 10 10l9 135" fill="#ffda53" /><Eyes x={395} y={292} />
        <path d="M384 322h65" stroke="#19253b" strokeLinecap="round" strokeWidth="5" />
      </svg><div className="signin-caption">把喜欢的好物，送进更多日常。</div>
    </section>
    <section className="signin-main"><div className="signin-form">
      <h1>欢迎回来</h1><p>使用卖家或平台管理员账号登录拾物工作台</p>
      <div onFocus={event => setLean(event.target instanceof HTMLInputElement)} onBlur={() => setLean(false)}>
        <Form id="admin-login-form" rules={loginRules} errorId="login-error"
          submit={values => login(fieldValue(values, "username"), fieldValue(values, "password", true))}>
          <Field label="工作台账号" name="username" autoComplete="username" placeholder="请输入工作台账号" />
          <div className="signin-password"><Field label="密码" name="password" id="work-password" type={revealed ? "text" : "password"} autoComplete="current-password" placeholder="请输入密码" />
            <button type="button" className="show-pass" aria-controls="work-password" aria-label={revealed ? "隐藏密码" : "显示密码"}
              onMouseDown={event => event.preventDefault()} onClick={() => setRevealed(value => !value)}><Icon name={revealed ? "eye-slash" : "eye"} /></button></div>
          <Action variant="primary" disabled={busy} type="submit">{busy ? "登录中…" : <>登录工作台 <Icon name="arrow-right" /></>}</Action>
        </Form>
      </div>
      <small>还没有卖家账号？请联系平台管理员开通</small>
    </div></section>
  </main>;
}
