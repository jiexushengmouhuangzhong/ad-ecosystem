export async function get(url) {
  const response = await fetch(url, { cache: 'no-store' })
  if (response.status === 204) return null
  if (!response.ok) throw new Error(String(response.status))
  return response.json()
}

export async function write(url, method, payload) {
  const csrf = await get('/api/csrf')
  const form = payload instanceof URLSearchParams
  const headers = { [csrf.headerName]: csrf.token }
  if (payload && !form) headers['Content-Type'] = 'application/json'
  const response = await fetch(url, {
    method,
    headers,
    keepalive: url === '/api/ad-events',
    body: !payload || form ? payload : JSON.stringify(payload),
  })
  if (!response.ok) throw new Error(String(response.status))
  return [202, 204].includes(response.status) ? null : response.json()
}
