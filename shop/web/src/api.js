export async function request(url, options = {}) {
  const response = await fetch(url, { ...options, credentials: 'same-origin' });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    const fallback = response.status === 401 ? '账号或密码不正确，或当前会话已过期。' : `请求失败（${response.status}）。`;
    const error = new Error(body?.detail || body?.message || fallback);
    error.status = response.status;
    throw error;
  }
  return response.status === 204 ? null : response.json();
}

export async function change(url, { method = 'POST', data, form = false } = {}) {
  const csrf = await request('/api/csrf');
  const headers = { [csrf.headerName]: csrf.token };
  const options = { method, headers };
  if (data !== undefined) {
    headers['Content-Type'] = form ? 'application/x-www-form-urlencoded' : 'application/json';
    options.body = form ? new URLSearchParams(data) : JSON.stringify(data);
  }
  return request(url, options);
}

export const price = (cents) => new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' }).format(cents / 100);
