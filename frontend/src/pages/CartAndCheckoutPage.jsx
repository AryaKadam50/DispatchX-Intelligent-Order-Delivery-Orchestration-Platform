import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import apiClient from '../api/client';
import ConfirmDialog from '../components/ConfirmDialog';
import Navbar from '../components/Navbar';
import { useAuth } from '../context/AuthContext';

export default function CartAndCheckoutPage() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [cart, setCart] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [confirmClearOpen, setConfirmClearOpen] = useState(false);

  const [deliveryAddress, setDeliveryAddress] = useState('14 Pali Hill Road, Bandra West, Mumbai');
  const [deliveryZone, setDeliveryZone] = useState(user?.zone || 'Bandra');
  const [paymentMethod, setPaymentMethod] = useState('UPI');
  const [simulateOutcome, setSimulateOutcome] = useState('AUTO');

  const fetchCart = async () => {
    setLoading(true);
    setError('');
    try {
      const res = await apiClient.get('/cart');
      setCart(res.data.data);
    } catch {
      setError('Failed to load cart.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchCart();
  }, []);

  const updateQty = async (productId, quantity) => {
    setError('');
    try {
      const res = await apiClient.put(`/cart/items/${productId}`, { quantity });
      setCart(res.data.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to update item quantity.');
    }
  };

  const removeItem = async (productId) => {
    setError('');
    try {
      const res = await apiClient.delete(`/cart/items/${productId}`);
      setCart(res.data.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to remove item.');
    }
  };

  const handleClearCart = async () => {
    await apiClient.delete('/cart');
    setConfirmClearOpen(false);
    fetchCart();
  };

  const [idempotencyKey] = useState(() =>
    typeof crypto !== 'undefined' && crypto.randomUUID
      ? crypto.randomUUID()
      : `dx-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
  );

  const handleCheckout = async (e) => {
    e.preventDefault();
    setError('');
    setSubmitting(true);
    try {
      const res = await apiClient.post(
        '/orders/checkout',
        {
          deliveryAddress,
          deliveryZone,
          paymentMethod,
          simulatePaymentOutcome: simulateOutcome
        },
        {
          headers: {
            'Idempotency-Key': idempotencyKey
          }
        }
      );
      const order = res.data.data;
      navigate(`/customer/orders/${order.id}?confirmed=true`);
    } catch (err) {
      setError(err.response?.data?.message || 'Checkout failed.');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>Cart &amp; Checkout</h1>
            <p>All prices and stock checks are enforced server-side with transactional reservation.</p>
          </div>
          <Link to="/customer" className="btn btn-secondary">
            &larr; Continue Shopping
          </Link>
        </div>

        {error && (
          <div className="alert-error" role="alert">
            {error}
          </div>
        )}

        {loading ? (
          <div className="loading-state" role="status">
            <span className="spinner" aria-hidden="true" />
            <span>Loading your cart...</span>
          </div>
        ) : !cart || cart.items.length === 0 ? (
          <div className="empty-state">
            <h3>Your cart is empty</h3>
            <p style={{ margin: '0.4rem 0 1rem' }}>
              Browse active dark stores to add groceries and essentials.
            </p>
            <Link to="/customer" className="btn btn-primary">
              Browse Stores
            </Link>
          </div>
        ) : (
          <div className="split-layout">
            <section className="card">
              <div className="section-header-inline">
                <div>
                  <h2 style={{ fontSize: '1.1rem' }}>Items from {cart.storeName}</h2>
                  <span className="status-badge status-green" style={{ marginTop: '0.25rem' }}>
                    {cart.storeZone}
                  </span>
                </div>
                <button
                  type="button"
                  className="btn btn-sm btn-danger"
                  onClick={() => setConfirmClearOpen(true)}
                >
                  Clear Cart
                </button>
              </div>

              {cart.validationIssues?.length > 0 && (
                <div className="alert-error" role="alert">
                  {cart.validationIssues.map((issue, idx) => (
                    <div key={idx}>{issue}</div>
                  ))}
                </div>
              )}

              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Product</th>
                      <th>Unit Price</th>
                      <th>Quantity</th>
                      <th>Line Total</th>
                      <th>Action</th>
                    </tr>
                  </thead>
                  <tbody>
                    {cart.items.map((item) => (
                      <tr key={item.productId}>
                        <td>
                          <strong>{item.productName}</strong>
                          <div style={{ fontSize: '0.78rem', color: '#64748b' }}>
                            Available: {item.availableQuantity}
                          </div>
                        </td>
                        <td>₹{Number(item.unitPrice).toFixed(2)}</td>
                        <td>
                          <div style={{ display: 'flex', alignItems: 'center', gap: '0.4rem' }}>
                            <button
                              type="button"
                              aria-label={`Decrease quantity for ${item.productName}`}
                              className="btn btn-sm btn-secondary"
                              onClick={() => updateQty(item.productId, item.quantity - 1)}
                            >
                              -
                            </button>
                            <span className="mono">{item.quantity}</span>
                            <button
                              type="button"
                              aria-label={`Increase quantity for ${item.productName}`}
                              className="btn btn-sm btn-secondary"
                              disabled={item.quantity >= item.availableQuantity}
                              onClick={() => updateQty(item.productId, item.quantity + 1)}
                            >
                              +
                            </button>
                          </div>
                        </td>
                        <td>
                          <strong>₹{Number(item.lineTotal).toFixed(2)}</strong>
                        </td>
                        <td>
                          <button
                            type="button"
                            className="btn btn-sm btn-danger"
                            onClick={() => removeItem(item.productId)}
                          >
                            Remove
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>

            <section className="card">
              <h2 style={{ fontSize: '1.1rem', marginBottom: '1rem' }}>Order Summary &amp; Checkout</h2>

              <div style={{ display: 'grid', gap: '0.45rem', marginBottom: '1rem', fontSize: '0.9rem' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span style={{ color: '#64748b' }}>Subtotal</span>
                  <span>₹{Number(cart.subtotalAmount).toFixed(2)}</span>
                </div>
                <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                  <span style={{ color: '#64748b' }}>Delivery Fee (Free &ge; ₹499)</span>
                  <span>₹{Number(cart.deliveryFee).toFixed(2)}</span>
                </div>
                <div
                  style={{
                    display: 'flex',
                    justifyContent: 'space-between',
                    borderTop: '1px solid #e2e8f0',
                    paddingTop: '0.6rem',
                    fontSize: '1.05rem',
                    fontWeight: 700
                  }}
                >
                  <span>Total</span>
                  <span>₹{Number(cart.totalAmount).toFixed(2)}</span>
                </div>
              </div>

              <div
                style={{
                  background: '#f8fafc',
                  border: '1px solid var(--border-subtle)',
                  borderRadius: '8px',
                  padding: '0.55rem 0.75rem',
                  fontSize: '0.76rem',
                  color: 'var(--text-secondary)',
                  marginBottom: '1rem'
                }}
              >
                Idempotency protection active:{' '}
                <span className="mono">{idempotencyKey.slice(0, 12)}...</span>
              </div>

              <form onSubmit={handleCheckout}>
                <div className="form-group">
                  <label htmlFor="deliveryAddress">Delivery Address</label>
                  <input
                    id="deliveryAddress"
                    required
                    value={deliveryAddress}
                    onChange={(e) => setDeliveryAddress(e.target.value)}
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="deliveryZone">Delivery Zone</label>
                  <input
                    id="deliveryZone"
                    required
                    value={deliveryZone}
                    onChange={(e) => setDeliveryZone(e.target.value)}
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="paymentMethod">Payment Method</label>
                  <select
                    id="paymentMethod"
                    value={paymentMethod}
                    onChange={(e) => setPaymentMethod(e.target.value)}
                  >
                    <option value="UPI">UPI</option>
                    <option value="CARD">Card</option>
                    <option value="WALLET">Wallet</option>
                    <option value="COD">Cash on Delivery</option>
                  </select>
                </div>
                <div className="form-group">
                  <label htmlFor="simulateOutcome">Simulated Payment Scenario</label>
                  <select
                    id="simulateOutcome"
                    value={simulateOutcome}
                    onChange={(e) => setSimulateOutcome(e.target.value)}
                  >
                    <option value="AUTO">Standard Success (AUTO)</option>
                    <option value="FORCE_SUCCESS">Force Success</option>
                    <option value="FORCE_FAILURE">Simulate Payment Failure (Restores Stock)</option>
                  </select>
                </div>

                <button
                  type="submit"
                  className="btn btn-primary"
                  style={{ width: '100%' }}
                  disabled={!cart.checkoutReady || submitting}
                >
                  {submitting ? 'Processing Order...' : `Place Order (₹${Number(cart.totalAmount).toFixed(2)})`}
                </button>
              </form>
            </section>
          </div>
        )}
      </main>

      <ConfirmDialog
        open={confirmClearOpen}
        title="Clear Entire Cart?"
        message="All items currently in your cart will be removed."
        confirmLabel="Clear Cart"
        onConfirm={handleClearCart}
        onCancel={() => setConfirmClearOpen(false)}
      />
    </div>
  );
}
