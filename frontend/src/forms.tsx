import { createContext, useContext, useState, type FormEvent, type ReactNode } from "react";

type Rule = { max: number; message: string; optional?: boolean; raw?: boolean; pattern?: RegExp };
type Rules = Record<string, Rule>;
export const loginRules: Rules = {
  username: { max: 20, message: "请填写工作台账号" },
  password: { max: 64, raw: true, message: "请填写工作台密码" },
};
export const sellerRules: Rules = {
  username: { max: 20, pattern: /^[A-Za-z0-9_]{4,20}$/, message: "用户名需为4至20位字母、数字或下划线" },
  password: { max: 64, raw: true, pattern: /^[\s\S]{8,64}$/, message: "密码长度需为8至64个字符" },
};
export const productRules: Rules = {
  name: { max: 80, message: "请填写1至80字的商品名称" },
  subtitle: { max: 80, optional: true, message: "商品简述最多80字" },
  category: { max: 12, message: "请选择有效的商品分类" },
  price: { max: 10, pattern: /^(0|[1-9]\d{0,6})(\.\d{1,2})?$/, message: "售价需为非负金额，最多保留两位小数" },
  description: { max: 2000, message: "请填写1至2000字的商品介绍" },
  material: { max: 100, optional: true, message: "商品信息最多100字" },
};
export const categoryRules: Rules = {
  name: { max: 12, pattern: /^(?!全部$).+$/, message: "分类名称需为1至12字，并避开“全部”" },
  sort: { max: 3, pattern: /^\d{1,3}$/, message: "展示顺序需为0至999的整数" },
};
export const shippingRules: Rules = {
  company: { max: 30, message: "请填写1至30字的物流公司" },
  tracking: { max: 40, pattern: /^[A-Za-z0-9-]{5,40}$/, message: "物流单号需为5至40位字母、数字或短横线" },
};
export const cancelRules: Rules = { reason: { max: 200, message: "请填写1至200字的取消原因" } };
export const fieldValue = (data: FormData, name: string, raw = false) => {
  const value = String(data.get(name) || "");
  return raw ? value : value.trim();
};
export const errorText = (error: unknown) => error instanceof Error ? error.message : "操作失败，请重试";
type FieldContext = { id: string; rules: Rules; errors: Record<string, string> };
const Fields = createContext<FieldContext | null>(null);
type Input = HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement;
function isField(target: EventTarget): target is Input {
  return target instanceof HTMLInputElement || target instanceof HTMLSelectElement || target instanceof HTMLTextAreaElement;
}

export function Form({ id, rules, submit, children, errorId, className, disabled }: {
  id: string; rules: Rules; submit: (values: FormData) => Promise<void>; children: ReactNode;
  errorId: string; className?: string; disabled?: boolean;
}) {
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [summary, setSummary] = useState("");
  const [sending, setSending] = useState(false);
  function validate(name: string, text: string) {
    const rule = rules[name];
    if (!rule) return "";
    const value = rule.raw ? text : text.trim();
    return ((!rule.optional && !value) || value.length > rule.max ||
      (value && rule.pattern && !rule.pattern.test(value))) ? rule.message : "";
  }
  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending || disabled) return;
    const form = event.currentTarget;
    const values = new FormData(form);
    const invalid = Object.fromEntries(Object.keys(rules).map(name => [name, validate(name, fieldValue(values, name, true))]));
    setErrors(invalid);
    const first = Object.keys(invalid).find(name => invalid[name]);
    if (first) {
      setSummary(invalid[first]);
      (form.elements.namedItem(first) as Input | null)?.focus();
      return;
    }
    setSummary("");
    setSending(true);
    try { await submit(values); }
    catch (error) { setSummary(errorText(error)); }
    finally { setSending(false); }
  }
  return <Fields.Provider value={{ id, rules, errors }}><form id={id} className={className} noValidate
    onSubmit={onSubmit}
    onBlur={event => {
      if (!isField(event.target)) return;
      const { name, value } = event.target;
      if (rules[name]) setErrors(previous => ({ ...previous, [name]: validate(name, value) }));
    }}
    onChange={event => {
      if (!isField(event.target)) return;
      const { name, value } = event.target;
      setSummary("");
      if (errors[name]) setErrors(previous => ({ ...previous, [name]: validate(name, value) }));
    }}>
    <p className="required-note">带<span aria-hidden="true">*</span>为必填</p>
    {children}<div className="field-error" id={errorId} role="alert">{summary}</div>
  </form></Fields.Provider>;
}

export function Field({ label, name, defaultValue, id, type = "text", placeholder, inputMode, autoComplete, options, rows, min, max }: {
  label: string; name: string; defaultValue?: string | number; id?: string; type?: string; placeholder?: string;
  inputMode?: "decimal"; autoComplete?: string; options?: string[]; rows?: number; min?: number; max?: number;
}) {
  const context = useContext(Fields);
  const rule = context?.rules[name];
  const error = context?.errors[name];
  const errorId = `${context?.id}-${name}-error`;
  const shared = { id, name, defaultValue, required: Boolean(rule && !rule.optional),
    "aria-invalid": Boolean(error), "aria-describedby": error ? errorId : undefined };
  return <label className="field"><span>{label}{rule && <span className={`field-marker ${rule.optional ? "optional-mark" : "required-mark"}`} aria-hidden="true">{rule.optional ? "（选填）" : " *"}</span>}</span>
    {options ? <select {...shared}>{options.map(option => <option key={option}>{option}</option>)}</select> :
      rows ? <textarea {...shared} rows={rows} maxLength={rule?.max} placeholder={placeholder} /> :
        <input {...shared} type={type} min={min} max={max} maxLength={rule?.max} autoComplete={autoComplete} inputMode={inputMode} placeholder={placeholder} />}
    {error && <span className="field-error-message" id={errorId} role="alert">{error}</span>}
  </label>;
}
