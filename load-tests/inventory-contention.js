import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import {
  BASE_URL,
  ADMIN_EMAIL,
  ADMIN_PASSWORD,
  CUSTOMER_PASSWORD,
  RUN_ID,
  authHeaders,
  login,
  registerCustomer,
} from './lib/config.js';

const CONTENDERS = Number(__ENV.K6_CONTENDERS || 20);
const INITIAL_STOCK = Number(__ENV.K6_LIMITED_STOCK || 5);

const checkoutConfirmed = new Counter('contention_checkouts_confirmed');
const checkoutRejectedStock = new Counter('contention_rejected_insufficient_stock');
const retryReplayed = new Counter('contention_idempotent_replays');
const unexpected5xx = new Counter('contention_unexpected_5xx');

export const options = {
  scenarios: {
    simultaneous_buyers: {
      executor: 'per-vu-iterations',
      vus: CONTENDERS,
      iterations: 1,
      maxDuration: '30s',
    },
  },
  thresholds: {
    contention_unexpected_5xx: ['count==0'],
  },
};

export function setup() {
  const adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
  const sku = `DX-K6-${RUN_ID}`;

  const createProd = http.post(
    `${BASE_URL}/admin/products`,
    JSON.stringify({
      storeId: 1,
      sku,
      name: `Contention Item ${RUN_ID}`,
      description: 'Limited-stock product for k6 pessimistic lock test',
      category: 'Test',
      price: 99.0,
      initialStock: INITIAL_STOCK,
      lowStockThreshold: 2,
    }),
    { headers: authHeaders(adminToken) }
  );
  check(createProd, { 'test product created 201': (r) => r.status === 201 });
  const productId = createProd.json('data.id');

  const buyers = [];
  for (let i = 1; i <= CONTENDERS; i++) {
    const email = `k6_contend_${RUN_ID}_${i}@dispatchx.io`;
    const phone = `+919840${String(100000 + i)}`;
    const token = registerCustomer(email, CUSTOMER_PASSWORD, `Contender ${i}`, phone);
    const add = http.post(
      `${BASE_URL}/cart/items`,
      JSON.stringify({ productId, quantity: 1 }),
      { headers: authHeaders(token) }
    );
    check(add, { 'cart preloaded 200': (r) => r.status === 200 });
    buyers.push(token);
  }

  return { adminToken, productId, buyers };
}

export default function (data) {
  const token = data.buyers[__VU - 1];
  const idemKey = `contend-${RUN_ID}-vu-${__VU}`;
  const payload = JSON.stringify({
    paymentMethod: 'UPI',
    simulatePaymentOutcome: 'FORCE_SUCCESS',
  });

  // Accept 422/400/409 (insufficient stock BusinessRuleException) as expected contention responses
  const res = http.post(`${BASE_URL}/orders/checkout`, payload, {
    headers: authHeaders(token, { 'Idempotency-Key': idemKey }),
    responseCallback: http.expectedStatuses(200, 201, 400, 409, 422),
  });

  if (res.status >= 500) {
    unexpected5xx.add(1);
  } else if (res.status === 201) {
    checkoutConfirmed.add(1);
    // Immediately retry with same Idempotency-Key to prove retry does not double-reserve or duplicate order
    const firstId = res.json('data.id');
    const replay = http.post(`${BASE_URL}/orders/checkout`, payload, {
      headers: authHeaders(token, { 'Idempotency-Key': idemKey }),
      responseCallback: http.expectedStatuses(200, 201, 400, 409, 422),
    });
    if (replay.status === 200 && replay.json('data.id') === firstId) {
      retryReplayed.add(1);
    }
  } else if (res.status === 422 || res.status === 400 || res.status === 409) {
    checkoutRejectedStock.add(1);
  }
}

export function teardown(data) {
  const invRes = http.get(`${BASE_URL}/admin/inventory?storeId=1&size=50`, {
    headers: authHeaders(data.adminToken),
  });
  check(invRes, { 'inventory fetched in teardown': (r) => r.status === 200 });
  const item = invRes.json('data.content').find((x) => x.productId === data.productId);
  check(item, {
    'final stock is non-negative and zero oversold': (it) =>
      it && it.availableQuantity >= 0 && it.reservedQuantity === 0 && it.availableQuantity <= INITIAL_STOCK,
  });
  console.log(
    `CONTENTION_SUMMARY productId=${data.productId} initialStock=${INITIAL_STOCK} ` +
      `finalAvailable=${item ? item.availableQuantity : 'N/A'} reserved=${item ? item.reservedQuantity : 'N/A'}`
  );
  // Deactivate temporary test product so catalog stays tidy
  http.patch(`${BASE_URL}/admin/products/${data.productId}/deactivate`, null, {
    headers: authHeaders(data.adminToken),
  });
}
