import { useEffect, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';
import { statusBadgeClass } from './OrderHistoryPage';

const LIFECYCLE_STEPS = [
  'CREATED',
  'INVENTORY_RESERVED',
  'PAYMENT_CONFIRMED',
  'PREPARING',
  'READY_FOR_PICKUP',
  'OUT_FOR_DELIVERY',
  'DELIVERED'
];

export default function OrderDetailsPage() {
  const { orderId } = useParams();
  const [searchParams] = useSearchParams();
  const justConfirmed = searchParams.get('confirmed') === 'true';

  const [order, setOrder] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [cancelling, setCancelling] = useState(false);

  const loadOrder = async () => {
    setError('');
    try {
      const res = await apiClient.get(`/orders/${orderId}`);
      setOrder(res.data.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Unable to load order details.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadOrder();
  }, [orderId]);

  const handleCancel = async () => {
    setCancelling(true);
    setError('');
    try {
      const res = await apiClient.post(`/orders/${orderId}/cancel`, null, {
        params: { reason: 'Cancelled from customer dashboard' }
      });
      setOrder(res.data.data);
    } catch (err) {
      setError(err.response?.data?.message || 'Order cannot be cancelled in its current state.');
    } finally {
      setCancelling(false);
    }
  };

  const currentIdx = order ? LIFECYCLE_STEPS.indexOf(order.status) : -1;
  const canCancel = order?.allowedNextStatuses?.includes('CANCELLED');

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>{order ? `Order ${order.orderNumber}` : 'Order Details'}</h1>
            <p>Live fulfillment status, payment confirmation, and itemized receipt.</p>
          </div>
          <div style={{ display: 'flex', gap: '0.6rem' }}>
            <button type="button" className="btn btn-secondary" onClick={loadOrder}>
              Refresh Status
            </button>
            <Link to="/customer/orders" className="btn btn-secondary">
              &larr; Order History
            </Link>
          </div>
        </div>

        {error && <div className="alert-error">{error}</div>}

        {justConfirmed && order?.status === 'PAYMENT_CONFIRMED' && (
          <div className="alert-success">
            Order <strong>{order.orderNumber}</strong> confirmed! Inventory has been reserved and payment{' '}
            <span className="mono">{order.payment?.paymentReference}</span> succeeded.
          </div>
        )}

        {justConfirmed && order?.status === 'PAYMENT_FAILED' && (
          <div className="alert-error">
            Payment failed for <strong>{order.orderNumber}</strong> ({order.failureReason}). All reserved
            inventory has been automatically restored.
          </div>
        )}

        {loading ? (
          <div className="card">Loading order...</div>
        ) : (
          order && (
            <>
              <section className="card" style={{ marginBottom: '1.25rem' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
                  <div>
                    <span className="stat-label">Current Order Status</span>
                    <div style={{ marginTop: '0.35rem' }}>
                      <span className={`status-badge ${statusBadgeClass(order.status)}`}>{order.status}</span>
                    </div>
                  </div>
                  {canCancel && (
                    <button
                      type="button"
                      className="btn btn-danger"
                      disabled={cancelling}
                      onClick={handleCancel}
                    >
                      {cancelling ? 'Cancelling...' : 'Cancel Order & Restore Stock'}
                    </button>
                  )}
                </div>

                <div className="stepper">
                  {LIFECYCLE_STEPS.map((step, idx) => {
                    const cls =
                      currentIdx >= 0 && idx < currentIdx
                        ? 'done'
                        : idx === currentIdx
                        ? 'current'
                        : '';
                    return (
                      <span key={step} className={`step-item ${cls}`}>
                        {step.replaceAll('_', ' ')}
                      </span>
                    );
                  })}
                </div>

                {order.failureReason && (
                  <p style={{ color: '#991b1b', fontSize: '0.86rem' }}>
                    Note: {order.failureReason}
                  </p>
                )}
              </section>

              <div className="split-layout">
                <section className="card">
                  <h2 style={{ fontSize: '1.05rem', marginBottom: '0.85rem' }}>Items</h2>
                  <div className="table-wrap">
                    <table className="data-table">
                      <thead>
                        <tr>
                          <th>Item</th>
                          <th>SKU</th>
                          <th>Unit Price</th>
                          <th>Qty</th>
                          <th>Total</th>
                        </tr>
                      </thead>
                      <tbody>
                        {order.items.map((item) => (
                          <tr key={item.id}>
                            <td>{item.productName}</td>
                            <td className="mono" style={{ fontSize: '0.8rem' }}>{item.sku}</td>
                            <td>₹{Number(item.unitPrice).toFixed(2)}</td>
                            <td>{item.quantity}</td>
                            <td>
                              <strong>₹{Number(item.lineTotal).toFixed(2)}</strong>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </section>

                <section className="card">
                  <h2 style={{ fontSize: '1.05rem', marginBottom: '0.85rem' }}>Delivery &amp; Payment</h2>
                  <div style={{ display: 'grid', gap: '0.55rem', fontSize: '0.88rem' }}>
                    <div>
                      <span className="stat-label">Store</span>
                      <div>{order.storeName} ({order.storeZone})</div>
                    </div>
                    <div>
                      <span className="stat-label">Delivery Address</span>
                      <div>{order.deliveryAddress} ({order.deliveryZone})</div>
                    </div>
                    <div>
                      <span className="stat-label">Payment</span>
                      <div>
                        <span className="mono">{order.payment?.paymentReference}</span> &bull;{' '}
                        {order.payment?.method} &bull;{' '}
                        <span className={`status-badge ${statusBadgeClass(order.payment?.status)}`}>
                          {order.payment?.status}
                        </span>
                      </div>
                    </div>
                    <div style={{ borderTop: '1px solid #e2e8f0', paddingTop: '0.6rem', marginTop: '0.3rem' }}>
                      <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                        <span>Subtotal</span>
                        <span>₹{Number(order.subtotalAmount).toFixed(2)}</span>
                      </div>
                      <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                        <span>Delivery Fee</span>
                        <span>₹{Number(order.deliveryFee).toFixed(2)}</span>
                      </div>
                      <div style={{ display: 'flex', justifyContent: 'space-between', fontWeight: 700, marginTop: '0.3rem' }}>
                        <span>Total</span>
                        <span>₹{Number(order.totalAmount).toFixed(2)}</span>
                      </div>
                    </div>
                  </div>
                </section>
              </div>
            </>
          )
        )}
      </main>
    </div>
  );
}
