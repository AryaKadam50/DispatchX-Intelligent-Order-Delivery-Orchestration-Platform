import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';

export function statusBadgeClass(status) {
  if (status === 'DELIVERED' || status === 'PAYMENT_CONFIRMED' || status === 'SUCCEEDED') return 'status-green';
  if (status === 'PAYMENT_FAILED' || status === 'CANCELLED' || status === 'DELIVERY_FAILED' || status === 'FAILED') {
    return 'status-red';
  }
  if (status === 'PREPARING' || status === 'READY_FOR_PICKUP' || status === 'OUT_FOR_DELIVERY') {
    return 'status-amber';
  }
  return 'status-indigo';
}

export default function OrderHistoryPage() {
  const [orders, setOrders] = useState([]);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [searchQuery, setSearchQuery] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadOrders = () => {
    setLoading(true);
    setError('');
    apiClient
      .get('/orders', { params: { size: 50 } })
      .then((res) => setOrders(res.data.data?.content || []))
      .catch(() => setError('Unable to load order history.'))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    loadOrders();
  }, []);

  const filtered = orders.filter((order) => {
    if (statusFilter !== 'ALL' && order.status !== statusFilter) return false;
    if (!searchQuery.trim()) return true;
    const q = searchQuery.toLowerCase();
    return (
      order.orderNumber?.toLowerCase().includes(q) ||
      order.storeName?.toLowerCase().includes(q) ||
      order.deliveryZone?.toLowerCase().includes(q)
    );
  });

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>My Orders</h1>
            <p>Track active deliveries, ETA sources, and itemized receipts.</p>
          </div>
          <Link to="/customer" className="btn btn-primary">
            + New Order
          </Link>
        </div>

        {error && (
          <div className="alert-error" role="alert" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <span>{error}</span>
            <button type="button" className="btn btn-sm btn-secondary" onClick={loadOrders}>
              Retry
            </button>
          </div>
        )}

        <div className="toolbar">
          <input
            aria-label="Search orders by number, store, or zone"
            className="input"
            placeholder="Search order #, store, or zone..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
          />
          <select
            aria-label="Filter orders by status"
            className="select"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
          >
            <option value="ALL">All Statuses</option>
            <option value="PAYMENT_CONFIRMED">PAYMENT_CONFIRMED</option>
            <option value="PREPARING">PREPARING</option>
            <option value="READY_FOR_PICKUP">READY_FOR_PICKUP</option>
            <option value="OUT_FOR_DELIVERY">OUT_FOR_DELIVERY</option>
            <option value="DELIVERED">DELIVERED</option>
            <option value="CANCELLED">CANCELLED</option>
            <option value="PAYMENT_FAILED">PAYMENT_FAILED</option>
          </select>
        </div>

        <div className="card">
          {loading ? (
            <div className="loading-state" role="status" style={{ border: 'none', padding: '0.5rem 0' }}>
              <span className="spinner" aria-hidden="true" />
              <span>Loading your orders...</span>
            </div>
          ) : filtered.length === 0 ? (
            <div className="empty-state">
              <h3>{orders.length === 0 ? 'No orders yet' : 'No matching orders'}</h3>
              <p style={{ margin: '0.4rem 0 1rem' }}>
                {orders.length === 0
                  ? 'Place your first order from an active DispatchX dark store.'
                  : 'Try clearing your search or status filter.'}
              </p>
              {orders.length === 0 && (
                <Link to="/customer" className="btn btn-primary">
                  Browse Dark Stores
                </Link>
              )}
            </div>
          ) : (
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Order #</th>
                    <th>Store</th>
                    <th>Status</th>
                    <th>ETA / Actual</th>
                    <th>Payment</th>
                    <th>Total</th>
                    <th>Placed At</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((order) => (
                    <tr key={order.id}>
                      <td className="mono">
                        <strong>{order.orderNumber}</strong>
                      </td>
                      <td>
                        {order.storeName}
                        <div style={{ fontSize: '0.78rem', color: '#64748b' }}>{order.deliveryZone}</div>
                      </td>
                      <td>
                        <span className={`status-badge ${statusBadgeClass(order.status)}`}>{order.status}</span>
                      </td>
                      <td style={{ fontSize: '0.82rem' }}>
                        {order.etaPrediction ? (
                          <div>
                            <strong>{order.etaPrediction.predictedDurationMinutes}m est</strong>{' '}
                            <span
                              className={`status-badge ${
                                order.etaPrediction.predictionSource === 'ML_SERVICE' ? 'status-indigo' : 'status-amber'
                              }`}
                            >
                              {order.etaPrediction.predictionSource === 'ML_SERVICE' ? 'ML' : 'Fallback'}
                            </span>
                            {order.etaPrediction.actualDurationMinutes != null && (
                              <div style={{ color: '#065f46', marginTop: '0.2rem' }}>
                                {order.etaPrediction.actualDurationMinutes}m actual
                              </div>
                            )}
                          </div>
                        ) : (
                          '-'
                        )}
                      </td>
                      <td>{order.payment?.status || '-'}</td>
                      <td>
                        <strong>₹{Number(order.totalAmount).toFixed(2)}</strong>
                      </td>
                      <td style={{ fontSize: '0.82rem', color: '#64748b' }}>
                        {new Date(order.createdAt).toLocaleString()}
                      </td>
                      <td>
                        <Link to={`/customer/orders/${order.id}`} className="btn btn-sm btn-secondary">
                          Details
                        </Link>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </main>
    </div>
  );
}
