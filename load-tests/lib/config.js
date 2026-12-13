import http from 'k6/http';
import { check } from 'k6';

export const BASE_URL = __ENV.DISPATCHX_BASE_URL || 'http://localhost:8080/api/v1';
export const ADMIN_EMAIL = __ENV.DISPATCHX_ADMIN_EMAIL || 'admin@dispatchx.io';
export const ADMIN_PASSWORD = __ENV.DISPATCHX_ADMIN_PASSWORD || 'DispatchX@123';
export const CUSTOMER_EMAIL = __ENV.DISPATCHX_CUSTOMER_EMAIL || 'customer@dispatchx.io';
export const CUSTOMER_PASSWORD = __ENV.DISPATCHX_CUSTOMER_PASSWORD || 'DispatchX@123';
export const RUN_ID = __ENV.K6_RUN_ID || String(Date.now());

export function authHeaders(token, extra = {}) {
  return Object.assign(
    {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
    extra
  );
}

export function login(email, password) {
  const res = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({ email, password }),
    { headers: { 'Content-Type': 'application/json' }, tags: { endpoint: 'auth_login' } }
  );
  check(res, { 'login status 200': (r) => r.status === 200 });
  const body = res.json();
  return body && body.data ? body.data.accessToken : null;
}

export function registerCustomer(email, password, fullName, phone) {
  const res = http.post(
    `${BASE_URL}/auth/register`,
    JSON.stringify({
      email,
      password,
      fullName,
      phone,
      defaultAddress: '14 Pali Hill Road, Bandra West, Mumbai',
      zone: 'Bandra',
      latitude: 19.0607,
      longitude: 72.8295,
    }),
    { headers: { 'Content-Type': 'application/json' }, tags: { endpoint: 'auth_register' } }
  );
  if (res.status === 201 || res.status === 200) {
    return res.json().data.accessToken;
  }
  // Fallback to login if rerun with same K6_RUN_ID
  return login(email, password);
}

export function ensureSeedProductStock(adminToken, productId, minStock) {
  http.put(
    `${BASE_URL}/admin/inventory/${productId}`,
    JSON.stringify({ availableQuantity: minStock, lowStockThreshold: 10 }),
    { headers: authHeaders(adminToken), tags: { endpoint: 'admin_restock' } }
  );
}
