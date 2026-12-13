import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';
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

const MAX_VUS = Number(__ENV.K6_VUS || 12);
const checkoutSuccessRate = new Rate('dispatchx_k6_checkout_success');
const browsingLatency = new Trend('dispatchx_k6_browsing_ms', true);
const checkoutLatency = new Trend('dispatchx_k6_checkout_ms', true);
const trackingLatency = new Trend('dispatchx_k6_tracking_ms', true);
const adminLatency = new Trend('dispatchx_k6_admin_ms', true);
const unexpectedFailures = new Counter('dispatchx_k6_unexpected_failures');

export const options = {
  scenarios: {
    mixed_operations: {
      executor: 'ramping-vus',
      startVUs: 2,
      stages: [
        { duration: '8s', target: MAX_VUS },
        { duration: __ENV.K6_HOLD || '20s', target: MAX_VUS },
        { duration: '5s', target: 0 },
      ],
      gracefulRampDown: '5s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.02'],
    http_req_duration: ['p(95)<600', 'p(99)<1200'],
    dispatchx_k6_checkout_success: ['rate>0.95'],
  },
};

export function setup() {
  const adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
  ensureSeedProductStock(adminToken, 1, 5000);
  ensureSeedProductStock(adminToken, 4, 5000);

  const customerTokens = [];
  for (let i = 1; i <= MAX_VUS; i++) {
    const email = `k6_load_${RUN_ID}_${i}@dispatchx.io`;
    const phone = `+919830${String(100000 + i)}`;
    const token = registerCustomer(email, CUSTOMER_PASSWORD, `Load User ${i}`, phone);
    customerTokens.push(token);
  }
  return { adminToken, customerTokens };
}

export default function (data) {
  const token = data.customerTokens[(__VU - 1) % data.customerTokens.length];
  const custHeaders = authHeaders(token);
  const roll = Math.random();

  if (roll < 0.45) {
    // A. Public Browsing (45%)
    const r1 = http.get(`${BASE_URL}/stores`, { tags: { scenario: 'browse_stores' } });
    const r2 = http.get(`${BASE_URL}/stores/1/products`, { tags: { scenario: 'browse_products' } });
    const r3 = http.get(`${BASE_URL}/products/1`, { tags: { scenario: 'browse_detail' } });
    browsingLatency.add(r1.timings.duration);
    browsingLatency.add(r2.timings.duration);
    browsingLatency.add(r3.timings.duration);
    if (!check(r1, { 'stores 200': (r) => r.status === 200 }) ||
        !check(r2, { 'store products 200': (r) => r.status === 200 }) ||
        !check(r3, { 'product detail 200': (r) => r.status === 200 })) {
      unexpectedFailures.add(1);
    }
  } else if (roll < 0.70) {
    // B. Customer Checkout + Idempotent Replay check (25%)
    const add = http.post(
      `${BASE_URL}/cart/items`,
      JSON.stringify({ productId: 1, quantity: 1 }),
      { headers: custHeaders, tags: { scenario: 'cart_add' } }
    );
    check(add, { 'cart add 200': (r) => r.status === 200 });

    const idemKey = `k6-load-${RUN_ID}-${__VU}-${__ITER}`;
    const res = http.post(
      `${BASE_URL}/orders/checkout`,
      JSON.stringify({ paymentMethod: 'CARD', simulatePaymentOutcome: 'FORCE_SUCCESS' }),
      {
        headers: authHeaders(token, { 'Idempotency-Key': idemKey }),
        tags: { scenario: 'checkout' },
      }
    );
    checkoutLatency.add(res.timings.duration);
    const ok = check(res, { 'checkout 201': (r) => r.status === 201 });
    checkoutSuccessRate.add(ok);
    if (!ok) {
      unexpectedFailures.add(1);
    }
  } else if (roll < 0.85) {
    // D. Order Tracking (15%)
    const hist = http.get(`${BASE_URL}/orders?size=10`, {
      headers: custHeaders,
      tags: { scenario: 'order_history' },
    });
    trackingLatency.add(hist.timings.duration);
    const ok = check(hist, { 'order history 200': (r) => r.status === 200 });
    if (ok) {
      const content = hist.json('data.content');
      if (content && content.length > 0) {
        const st = http.get(`${BASE_URL}/orders/${content[0].id}/status`, {
          headers: custHeaders,
          tags: { scenario: 'order_status' },
        });
        trackingLatency.add(st.timings.duration);
        check(st, { 'order status 200': (r) => r.status === 200 });
      }
    } else {
      unexpectedFailures.add(1);
    }
  } else {
    // E. Admin Operations (15%)
    const adminHdrs = authHeaders(data.adminToken);
    const s = http.get(`${BASE_URL}/admin/summary`, { headers: adminHdrs, tags: { scenario: 'admin_summary' } });
    const e = http.get(`${BASE_URL}/admin/eta/analytics`, { headers: adminHdrs, tags: { scenario: 'admin_eta' } });
    const p = http.get(`${BASE_URL}/admin/delivery-partners`, { headers: adminHdrs, tags: { scenario: 'admin_partners' } });
    adminLatency.add(s.timings.duration);
    adminLatency.add(e.timings.duration);
    adminLatency.add(p.timings.duration);
    if (!check(s, { 'admin summary 200': (r) => r.status === 200 }) ||
        !check(e, { 'admin eta 200': (r) => r.status === 200 }) ||
        !check(p, { 'admin partners 200': (r) => r.status === 200 })) {
      unexpectedFailures.add(1);
    }
  }

  sleep(0.1);
}

export function teardown(data) {
  ensureSeedProductStock(data.adminToken, 1, 45);
}
