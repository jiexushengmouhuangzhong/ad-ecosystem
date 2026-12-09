export async function api(path, options = {}) {
  const response = await fetch(path, options)
  if (response.status === 204) return null
  const json = response.headers.get('content-type')?.includes('application/json')
  const data = json ? await response.json() : null
  if (!response.ok) {
    let message = data?.message || '请求失败，请稍后重试。'
    if (response.status === 401) message = '请检查登录状态或账号密码。'
    if (response.status === 403) message = '没有权限，请重新登录。'
    throw new Error(message)
  }
  return data
}

export async function mutation(path, method, body) {
  const { headerName, token } = await api('/api/auth/csrf')
  const headers = { [headerName]: token }
  let payload = body
  if (body && !(body instanceof URLSearchParams)) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  return api(path, { method, headers, body: payload, keepalive: !body })
}
