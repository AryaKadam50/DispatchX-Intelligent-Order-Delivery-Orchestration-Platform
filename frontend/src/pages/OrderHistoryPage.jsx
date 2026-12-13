import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';

export function statusBadgeClass(status) {
  if (status === 'DELIVERED' || status === 'PAYMENT_CONFIRMED') return 'status-green';
  if (status === 'PAYMENT_FAILED' || status === 'CANCELLED' || status === 'DELIVERY_FAILED') return 'status-red';
  if (status === 'PREPARING' || status === 'READY_FOR_PICKUP' || status === 'OUT_FOR_DELIVERY') return 'status-amber';
  return 'status-indigo';
}

export default function OrderHistoryPage() {
  const [orders, setOrders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    apiClient
      .get('/orders', { params: { size: 30 } })
      .then((res) => setOrders(res.data.data?.content || []))
      .catch(() => setError('Unable to load order history.'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>My Orders</h1>
            <p>Track active deliveries and review past receipts.</p>
          </div>
          <Link to="/customer" className="btn btn-primary">
            + New Order
          </Link>
        </div>

        {error && <div className="alert-error">{error}</div>}

        <div className="card">
          {loading ? (
            <p>Loading orders...</p>
          ) : orders.length === 0 ? (
            <p style={{ color: '#64748b' }}>You have not placed any orders yet.</p>
          ) : (
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Order #</th>
                    <th>Store</th>
                    <th>Status</th>
                    <th>Payment</th>
                    <th>Total</th>
                    <th>Placed At</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {orders.map((order) => (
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
