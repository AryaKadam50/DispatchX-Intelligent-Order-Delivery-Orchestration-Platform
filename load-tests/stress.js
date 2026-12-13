import http from 'k6/http';
import { check, sleep } from 'k6';
import { Rate } from 'k6/metrics';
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

const PEAK_VUS = Number(__ENV.K6_STRESS_VUS || 24);
const checkoutSuccessRate = new Rate('dispatchx_stress_checkout_success');

export const options = {
  scenarios: {
    stress_ramp: {
      executor: 'ramping-vus',
      startVUs: 4,
      stages: [
        { duration: '10s', target: 12 },
        { duration: '15s', target: PEAK_VUS },
        { duration: '10s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.05'],
    http_req_duration: ['p(95)<1500'],
  },
};

export function setup() {
  const adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
  ensureSeedProductStock(adminToken, 1, 10000);
  const tokens = [];
  for (let i = 1; i <= PEAK_VUS; i++) {
    const email = `k6_stress_${RUN_ID}_${i}@dispatchx.io`;
    const phone = `+919850${String(100000 + i)}`;
    tokens.push(registerCustomer(email, CUSTOMER_PASSWORD, `Stress User ${i}`, phone));
  }
  return { adminToken, tokens };
}

export default function (data) {
  const token = data.tokens[(__VU - 1) % data.tokens.length];
  const hdrs = authHeaders(token);

  const rStores = http.get(`${BASE_URL}/stores`, { tags: { scenario: 'stress_browse' } });
  check(rStores, { 'stores 200': (r) => r.status === 200 });

  if (__ITER % 2 === 0) {
    http.post(`${BASE_URL}/cart/items`, JSON.stringify({ productId: 1, quantity: 1 }), { headers: hdrs });
    const res = http.post(
      `${BASE_URL}/orders/checkout`,
      JSON.stringify({ paymentMethod: 'UPI', simulatePaymentOutcome: 'FORCE_SUCCESS' }),
      { headers: authHeaders(token, { 'Idempotency-Key': `k6-stress-${RUN_ID}-${__VU}-${__ITER}` }) }
    );
    checkoutSuccessRate.add(res.status === 201);
  } else {
    http.get(`${BASE_URL}/orders?size=5`, { headers: hdrs });
  }

  sleep(0.05);
}

export function teardown(data) {
  ensureSeedProductStock(data.adminToken, 1, 45);
}
