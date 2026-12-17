const sessionKey = "shiwu.admin";

export class ApiError extends Error {
  constructor(message: string, readonly status = 0) { super(message); }
}

export const getToken = () => sessionStorage.getItem(sessionKey) || "";
export function setToken(token: string) {
  if (token) sessionStorage.setItem(sessionKey, token);
  else sessionStorage.removeItem(sessionKey);
}

export async function request<Result>(route: string, body: object = {}, token = getToken()): Promise<Result> {
  const controller = new AbortController();
  const timeout = window.setTimeout(() => controller.abort(), 10000);
  try {
    const response = await fetch("/api/" + route, {
      method:"POST", headers:{"Content-Type":"application/json", Authorization:"Bearer " + token},
      body:JSON.stringify(body), signal:controller.signal
    });
    const result = await response.json();
    if (!response.ok) throw new ApiError(result.error || "请求处理失败", response.status);
    return result;
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError("无法连接拾物服务，请检查连接后重试");
  } finally {
    window.clearTimeout(timeout);
  }
}
