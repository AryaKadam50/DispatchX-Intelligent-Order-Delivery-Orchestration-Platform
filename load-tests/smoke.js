import http from 'k6/http';
import { check, group, sleep } from 'k6';
import {
  BASE_URL,
  ADMIN_EMAIL,
  ADMIN_PASSWORD,
  CUSTOMER_PASSWORD,
  RUN_ID,
  authHeaders,
  login,
  registerCustomer,
  ensureSeedProductStock,
} from './lib/config.js';

const VUS = Number(__ENV.K6_VUS || 2);

export const options = {
  vus: VUS,
  duration: __ENV.K6_DURATION || '12s',
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
  },
};

export function setup() {
  const adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
  ensureSeedProductStock(adminToken, 1, 500);
  const customerTokens = [];
  for (let i = 1; i <= VUS; i++) {
    const email = `k6_smoke_${RUN_ID}_${i}@dispatchx.io`;
    const phone = `+919829${String(100000 + i)}`;
    customerTokens.push(registerCustomer(email, CUSTOMER_PASSWORD, `Smoke User ${i}`, phone));
  }
  return { adminToken, customerTokens };
}

export default function (data) {
  const customerToken = data.customerTokens[(__VU - 1) % data.customerTokens.length];
  const headers = authHeaders(customerToken);

  group('A. Public Browsing', () => {
    const stores = http.get(`${BASE_URL}/stores`, { tags: { scenario: 'browse_stores' } });
    check(stores, { 'GET /stores 200': (r) => r.status === 200 });

    const storeProds = http.get(`${BASE_URL}/stores/1/products`, { tags: { scenario: 'browse_store_products' } });
    check(storeProds, { 'GET /stores/1/products 200': (r) => r.status === 200 });

    const prodDetail = http.get(`${BASE_URL}/products/1`, { tags: { scenario: 'browse_product_detail' } });
    check(prodDetail, { 'GET /products/1 200': (r) => r.status === 200 });
  });

  group('B & D. Customer Checkout, Idempotent Replay & Order Tracking', () => {
    const addCart = http.post(
      `${BASE_URL}/cart/items`,
      JSON.stringify({ productId: 1, quantity: 1 }),
      { headers, tags: { scenario: 'cart_add' } }
    );
    check(addCart, { 'POST /cart/items 200': (r) => r.status === 200 });

    const idemKey = `k6-smoke-${RUN_ID}-${__VU}-${__ITER}`;
    const checkoutPayload = JSON.stringify({
      paymentMethod: 'UPI',
      simulatePaymentOutcome: 'FORCE_SUCCESS',
    });

    const first = http.post(`${BASE_URL}/orders/checkout`, checkoutPayload, {
      headers: authHeaders(customerToken, { 'Idempotency-Key': idemKey }),
      tags: { scenario: 'checkout_create' },
    });
    check(first, { 'checkout created 201': (r) => r.status === 201 });

    const replay = http.post(`${BASE_URL}/orders/checkout`, checkoutPayload, {
      headers: authHeaders(customerToken, { 'Idempotency-Key': idemKey }),
      tags: { scenario: 'checkout_replay' },
    });
    check(replay, { 'idempotent replay 200': (r) => r.status === 200 });

    const orderId = first.json('data.id');
    if (orderId) {
      const history = http.get(`${BASE_URL}/orders`, { headers, tags: { scenario: 'order_history' } });
      check(history, { 'GET /orders 200': (r) => r.status === 200 });

      const detail = http.get(`${BASE_URL}/orders/${orderId}`, { headers, tags: { scenario: 'order_detail' } });
      check(detail, { 'GET /orders/{id} 200': (r) => r.status === 200 });

      const status = http.get(`${BASE_URL}/orders/${orderId}/status`, { headers, tags: { scenario: 'order_status' } });
      check(status, { 'GET /orders/{id}/status 200': (r) => r.status === 200 });
    }
  });

  group('E. Admin Operations', () => {
    const adminHdrs = authHeaders(data.adminToken);
    const summary = http.get(`${BASE_URL}/admin/summary`, { headers: adminHdrs, tags: { scenario: 'admin_summary' } });
    check(summary, { 'GET /admin/summary 200': (r) => r.status === 200 });

    const eta = http.get(`${BASE_URL}/admin/eta/analytics`, { headers: adminHdrs, tags: { scenario: 'admin_eta' } });
    check(eta, { 'GET /admin/eta/analytics 200': (r) => r.status === 200 });

    const partners = http.get(`${BASE_URL}/admin/delivery-partners`, { headers: adminHdrs, tags: { scenario: 'admin_partners' } });
    check(partners, { 'GET /admin/delivery-partners 200': (r) => r.status === 200 });
  });

  sleep(0.2);
}
