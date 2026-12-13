import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';
import { statusBadgeClass } from './OrderHistoryPage';

export default function AdminDashboard() {
  const [tab, setTab] = useState('orders');
  const [summary, setSummary] = useState(null);
  const [orders, setOrders] = useState([]);
  const [stores, setStores] = useState([]);
  const [products, setProducts] = useState([]);
  const [inventory, setInventory] = useState([]);
  const [payments, setPayments] = useState([]);
  const [deliveries, setDeliveries] = useState([]);
  const [outboxEvents, setOutboxEvents] = useState([]);
  const [stockDrafts, setStockDrafts] = useState({});
  const [feedback, setFeedback] = useState({ type: '', text: '' });

  const [newStore, setNewStore] = useState({
    name: '',
    zone: '',
    address: '',
    latitude: '19.0600',
    longitude: '72.8300',
    avgPrepTimeMinutes: '10'
  });

  const [newProduct, setNewProduct] = useState({
    storeId: '',
    sku: '',
    name: '',
    description: '',
    category: 'Grocery',
    price: '99.00',
    initialStock: '20',
    lowStockThreshold: '5'
  });

  const loadAll = async () => {
    try {
      const [sumRes, ordRes, stoRes, prodRes, invRes, payRes, delRes, outRes] = await Promise.all([
        apiClient.get('/admin/summary'),
        apiClient.get('/admin/orders', { params: { size: 30 } }),
        apiClient.get('/admin/stores', { params: { size: 30 } }),
        apiClient.get('/admin/products', { params: { size: 30 } }),
        apiClient.get('/admin/inventory', { params: { size: 30 } }),
        apiClient.get('/admin/payments', { params: { size: 30 } }),
        apiClient.get('/admin/deliveries', { params: { size: 30 } }),
        apiClient.get('/admin/outbox', { params: { size: 30 } })
      ]);
      setSummary(sumRes.data.data);
      setOrders(ordRes.data.data?.content || []);
      const storeList = stoRes.data.data?.content || [];
      setStores(storeList);
      if (storeList.length > 0 && !newProduct.storeId) {
        setNewProduct((prev) => ({ ...prev, storeId: String(storeList[0].id) }));
      }
      setProducts(prodRes.data.data?.content || []);
      const invList = invRes.data.data?.content || [];
      setInventory(invList);
      const drafts = {};
      invList.forEach((item) => {
        drafts[item.productId] = String(item.availableQuantity);
      });
      setStockDrafts(drafts);
      setPayments(payRes.data.data?.content || []);
      setDeliveries(delRes.data.data?.content || []);
      setOutboxEvents(outRes.data.data?.content || []);
    } catch {
      setFeedback({ type: 'error', text: 'Failed to load admin control tower data.' });
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  const handleOrderTransition = async (orderId, targetStatus) => {
    setFeedback({ type: '', text: '' });
    try {
      await apiClient.patch(`/admin/orders/${orderId}/status`, { targetStatus });
      setFeedback({ type: 'success', text: `Order #${orderId} moved to ${targetStatus}.` });
      loadAll();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Transition failed.' });
    }
  };

  const handleUpdateStock = async (item) => {
    setFeedback({ type: '', text: '' });
    try {
      await apiClient.put(`/admin/inventory/${item.productId}`, {
        availableQuantity: Number(stockDrafts[item.productId] ?? item.availableQuantity),
        lowStockThreshold: item.lowStockThreshold
      });
      setFeedback({ type: 'success', text: `Updated stock for ${item.productName}.` });
      loadAll();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Stock update failed.' });
    }
  };

  const handleCreateStore = async (e) => {
    e.preventDefault();
    setFeedback({ type: '', text: '' });
    try {
      await apiClient.post('/admin/stores', {
        ...newStore,
        latitude: Number(newStore.latitude),
        longitude: Number(newStore.longitude),
        avgPrepTimeMinutes: Number(newStore.avgPrepTimeMinutes)
      });
      setNewStore({
        name: '',
        zone: '',
        address: '',
        latitude: '19.0600',
        longitude: '72.8300',
        avgPrepTimeMinutes: '10'
      });
      setFeedback({ type: 'success', text: 'Dark store created.' });
      loadAll();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Store creation failed.' });
    }
  };

  const handleCreateProduct = async (e) => {
    e.preventDefault();
    setFeedback({ type: '', text: '' });
    try {
      await apiClient.post('/admin/products', {
        ...newProduct,
        storeId: Number(newProduct.storeId),
        price: Number(newProduct.price),
        initialStock: Number(newProduct.initialStock),
        lowStockThreshold: Number(newProduct.lowStockThreshold)
      });
      setNewProduct((prev) => ({ ...prev, sku: '', name: '', description: '' }));
      setFeedback({ type: 'success', text: 'Product created with initial inventory.' });
      loadAll();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Product creation failed.' });
    }
  };

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>Operations Control Tower</h1>
            <p>Manage dark stores, catalog, live inventory, simulated payments, and order lifecycles.</p>
          </div>
          <button type="button" className="btn btn-secondary" onClick={loadAll}>
            Refresh All
          </button>
        </div>

        {feedback.text && (
          <div className={feedback.type === 'error' ? 'alert-error' : 'alert-success'}>
            {feedback.text}
          </div>
        )}

        {summary && (
          <div className="grid-cards">
            <div className="card">
              <div className="stat-label">Total Orders</div>
              <div className="stat-value">{summary.totalOrders}</div>
            </div>
            <div className="card">
              <div className="stat-label">Succeeded Revenue</div>
              <div className="stat-value">₹{Number(summary.succeededRevenue || 0).toFixed(2)}</div>
            </div>
            <div className="card">
              <div className="stat-label">Active Dark Stores</div>
              <div className="stat-value">{summary.activeStores}</div>
            </div>
            <div className="card">
              <div className="stat-label">Catalog SKUs</div>
              <div className="stat-value">{summary.totalProducts}</div>
            </div>
            <div className="card">
              <div className="stat-label">Available Riders</div>
              <div className="stat-value">{summary.availableDeliveryPartners}</div>
            </div>
          </div>
        )}

        <div className="tabs">
          <button type="button" className={`tab-btn ${tab === 'orders' ? 'active' : ''}`} onClick={() => setTab('orders')}>
            Orders ({orders.length})
          </button>
          <button type="button" className={`tab-btn ${tab === 'inventory' ? 'active' : ''}`} onClick={() => setTab('inventory')}>
            Inventory ({inventory.length})
          </button>
          <button type="button" className={`tab-btn ${tab === 'catalog' ? 'active' : ''}`} onClick={() => setTab('catalog')}>
            Stores &amp; Products
          </button>
          <button type="button" className={`tab-btn ${tab === 'payments' ? 'active' : ''}`} onClick={() => setTab('payments')}>
            Payments ({payments.length})
          </button>
          <button type="button" className={`tab-btn ${tab === 'deliveries' ? 'active' : ''}`} onClick={() => setTab('deliveries')}>
            Deliveries ({deliveries.length})
          </button>
          <button type="button" className={`tab-btn ${tab === 'outbox' ? 'active' : ''}`} onClick={() => setTab('outbox')}>
            Outbox ({outboxEvents.length})
          </button>
        </div>

        {tab === 'orders' && (
          <section className="card">
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Order #</th>
                    <th>Customer</th>
                    <th>Store</th>
                    <th>Status</th>
                    <th>Total</th>
                    <th>Advance Lifecycle &amp; Dispatch</th>
                  </tr>
                </thead>
                <tbody>
                  {orders.length === 0 ? (
                    <tr>
                      <td colSpan="6" style={{ color: '#64748b' }}>No orders placed yet.</td>
                    </tr>
                  ) : (
                    orders.map((order) => (
                      <tr key={order.id}>
                        <td className="mono"><strong>{order.orderNumber}</strong></td>
                        <td>{order.customerName}</td>
                        <td>{order.storeName}</td>
                        <td>
                          <span className={`status-badge ${statusBadgeClass(order.status)}`}>{order.status}</span>
                        </td>
                        <td>₹{Number(order.totalAmount).toFixed(2)}</td>
                        <td>
                          <div style={{ display: 'flex', gap: '0.35rem', flexWrap: 'wrap' }}>
                            {['PAYMENT_CONFIRMED', 'PREPARING', 'READY_FOR_PICKUP'].includes(order.status) && (
                              <button
                                type="button"
                                className="btn btn-sm btn-primary"
                                onClick={async () => {
                                  setFeedback({ type: '', text: '' });
                                  try {
                                    const res = await apiClient.post(`/admin/orders/${order.id}/assign-delivery`);
                                    setFeedback({
                                      type: 'success',
                                      text: `Assigned ${res.data.data.partnerName} (score ${res.data.data.assignmentScore})`
                                    });
                                    loadAll();
                                  } catch (err) {
                                    setFeedback({
                                      type: 'error',
                                      text: err.response?.data?.message || 'Delivery assignment failed.'
                                    });
                                  }
                                }}
                              >
                                Assign Rider
                              </button>
                            )}
                            {(order.allowedNextStatuses || []).map((next) => (
                              <button
                                key={next}
                                type="button"
                                className={`btn btn-sm ${next === 'CANCELLED' || next === 'DELIVERY_FAILED' ? 'btn-danger' : 'btn-secondary'}`}
                                onClick={() => handleOrderTransition(order.id, next)}
                              >
                                &rarr; {next}
                              </button>
                            ))}
                          </div>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </section>
        )}

        {tab === 'inventory' && (
          <section className="card">
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>SKU</th>
                    <th>Product</th>
                    <th>Store</th>
                    <th>Reserved</th>
                    <th>Available Stock</th>
                    <th>Status</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {inventory.map((item) => (
                    <tr key={item.inventoryId}>
                      <td className="mono">{item.sku}</td>
                      <td>{item.productName}</td>
                      <td>{item.storeName}</td>
                      <td>{item.reservedQuantity}</td>
                      <td>
                        <input
                          type="number"
                          min="0"
                          className="input"
                          style={{ width: '90px' }}
                          value={stockDrafts[item.productId] ?? item.availableQuantity}
                          onChange={(e) =>
                            setStockDrafts((prev) => ({ ...prev, [item.productId]: e.target.value }))
                          }
                        />
                      </td>
                      <td>
                        <span className={`status-badge ${item.lowStock ? 'status-red' : 'status-green'}`}>
                          {item.lowStock ? 'LOW STOCK' : 'HEALTHY'}
                        </span>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="btn btn-sm btn-primary"
                          onClick={() => handleUpdateStock(item)}
                        >
                          Save
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        )}

        {tab === 'catalog' && (
          <div className="split-layout">
            <section className="card">
              <h2 style={{ fontSize: '1.05rem', marginBottom: '0.85rem' }}>Dark Stores</h2>
              <div className="table-wrap" style={{ marginBottom: '1.25rem' }}>
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Name</th>
                      <th>Zone</th>
                      <th>Status</th>
                      <th>Toggle</th>
                    </tr>
                  </thead>
                  <tbody>
                    {stores.map((s) => (
                      <tr key={s.id}>
                        <td>{s.name}</td>
                        <td>{s.zone}</td>
                        <td>
                          <span className={`status-badge ${s.active ? 'status-green' : 'status-red'}`}>
                            {s.active ? 'ACTIVE' : 'INACTIVE'}
                          </span>
                        </td>
                        <td>
                          <button
                            type="button"
                            className="btn btn-sm btn-secondary"
                            onClick={async () => {
                              await apiClient.patch(`/admin/stores/${s.id}/${s.active ? 'deactivate' : 'activate'}`);
                              loadAll();
                            }}
                          >
                            {s.active ? 'Deactivate' : 'Activate'}
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              <h2 style={{ fontSize: '1.05rem', marginBottom: '0.85rem' }}>Products</h2>
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>SKU</th>
                      <th>Name</th>
                      <th>Price</th>
                      <th>Status</th>
                      <th>Toggle</th>
                    </tr>
                  </thead>
                  <tbody>
                    {products.map((p) => (
                      <tr key={p.id}>
                        <td className="mono">{p.sku}</td>
                        <td>{p.name}</td>
                        <td>₹{Number(p.price).toFixed(2)}</td>
                        <td>
                          <span className={`status-badge ${p.active ? 'status-green' : 'status-red'}`}>
                            {p.active ? 'ACTIVE' : 'INACTIVE'}
                          </span>
                        </td>
                        <td>
                          <button
                            type="button"
                            className="btn btn-sm btn-secondary"
                            onClick={async () => {
                              await apiClient.patch(`/admin/products/${p.id}/${p.active ? 'deactivate' : 'activate'}`);
                              loadAll();
                            }}
                          >
                            {p.active ? 'Deactivate' : 'Activate'}
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>

            <div style={{ display: 'grid', gap: '1rem' }}>
              <section className="card">
                <h3 style={{ fontSize: '1rem', marginBottom: '0.75rem' }}>Add Dark Store</h3>
                <form onSubmit={handleCreateStore}>
                  <div className="form-group">
                    <label>Name</label>
                    <input required value={newStore.name} onChange={(e) => setNewStore({ ...newStore, name: e.target.value })} placeholder="DispatchX Dark Store - Worli" />
                  </div>
                  <div className="form-group">
                    <label>Zone</label>
                    <input required value={newStore.zone} onChange={(e) => setNewStore({ ...newStore, zone: e.target.value })} placeholder="Worli" />
                  </div>
                  <div className="form-group">
                    <label>Address</label>
                    <input required value={newStore.address} onChange={(e) => setNewStore({ ...newStore, address: e.target.value })} placeholder="Sea Face Hub, Worli" />
                  </div>
                  <button type="submit" className="btn btn-primary" style={{ width: '100%' }}>Create Store</button>
                </form>
              </section>

              <section className="card">
                <h3 style={{ fontSize: '1rem', marginBottom: '0.75rem' }}>Add Product</h3>
                <form onSubmit={handleCreateProduct}>
                  <div className="form-group">
                    <label>Store</label>
                    <select value={newProduct.storeId} onChange={(e) => setNewProduct({ ...newProduct, storeId: e.target.value })}>
                      {stores.map((s) => (
                        <option key={s.id} value={s.id}>{s.name}</option>
                      ))}
                    </select>
                  </div>
                  <div className="form-group">
                    <label>SKU</label>
                    <input required value={newProduct.sku} onChange={(e) => setNewProduct({ ...newProduct, sku: e.target.value })} placeholder="DX-BND-099" />
                  </div>
                  <div className="form-group">
                    <label>Name</label>
                    <input required value={newProduct.name} onChange={(e) => setNewProduct({ ...newProduct, name: e.target.value })} placeholder="Matcha Green Tea 250ml" />
                  </div>
                  <div className="form-group">
                    <label>Category</label>
                    <input required value={newProduct.category} onChange={(e) => setNewProduct({ ...newProduct, category: e.target.value })} />
                  </div>
                  <div className="form-group">
                    <label>Price (₹)</label>
                    <input required type="number" step="0.01" value={newProduct.price} onChange={(e) => setNewProduct({ ...newProduct, price: e.target.value })} />
                  </div>
                  <div className="form-group">
                    <label>Initial Stock</label>
                    <input required type="number" value={newProduct.initialStock} onChange={(e) => setNewProduct({ ...newProduct, initialStock: e.target.value })} />
                  </div>
                  <button type="submit" className="btn btn-primary" style={{ width: '100%' }}>Create Product</button>
                </form>
              </section>
            </div>
          </div>
        )}

        {tab === 'payments' && (
          <section className="card">
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Payment Ref</th>
                    <th>Order #</th>
                    <th>Method</th>
                    <th>Amount</th>
                    <th>Status</th>
                    <th>Notes</th>
                  </tr>
                </thead>
                <tbody>
                  {payments.length === 0 ? (
                    <tr>
                      <td colSpan="6" style={{ color: '#64748b' }}>No payment records yet.</td>
                    </tr>
                  ) : (
                    payments.map((p) => (
                      <tr key={p.paymentId}>
                        <td className="mono">{p.paymentReference}</td>
                        <td className="mono">{p.orderNumber}</td>
                        <td>{p.method}</td>
                        <td>₹{Number(p.amount).toFixed(2)}</td>
                        <td>
                          <span className={`status-badge ${statusBadgeClass(p.status)}`}>{p.status}</span>
                        </td>
                        <td style={{ color: '#64748b', fontSize: '0.82rem' }}>{p.failureReason || '-'}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </section>
        )}

        {tab === 'deliveries' && (
          <section className="card">
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Order #</th>
                    <th>Partner</th>
                    <th>Distance</th>
                    <th>Score</th>
                    <th>Status</th>
                    <th>Selection Explanation</th>
                  </tr>
                </thead>
                <tbody>
                  {deliveries.length === 0 ? (
                    <tr>
                      <td colSpan="6" style={{ color: '#64748b' }}>No deliveries assigned yet.</td>
                    </tr>
                  ) : (
                    deliveries.map((d) => (
                      <tr key={d.deliveryId}>
                        <td className="mono">{d.orderNumber}</td>
                        <td>{d.partnerName} ({d.partnerZone})</td>
                        <td>{d.distanceKm} km</td>
                        <td className="mono">{d.assignmentScore}</td>
                        <td><span className={`status-badge ${statusBadgeClass(d.status)}`}>{d.status}</span></td>
                        <td style={{ fontSize: '0.8rem', color: '#475569' }}>{d.assignmentReason}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </section>
        )}

        {tab === 'outbox' && (
          <section className="card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '0.85rem' }}>
              <h2 style={{ fontSize: '1.05rem' }}>Transactional Outbox Events</h2>
              <button
                type="button"
                className="btn btn-sm btn-primary"
                onClick={async () => {
                  const res = await apiClient.post('/admin/outbox/relay');
                  setFeedback({ type: 'success', text: `Relayed ${res.data.data.publishedCount} outbox event(s).` });
                  loadAll();
                }}
              >
                Relay Pending Events
              </button>
            </div>
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Event Type</th>
                    <th>Aggregate</th>
                    <th>Status</th>
                    <th>Retries</th>
                    <th>Created</th>
                  </tr>
                </thead>
                <tbody>
                  {outboxEvents.length === 0 ? (
                    <tr>
                      <td colSpan="5" style={{ color: '#64748b' }}>No outbox events recorded yet.</td>
                    </tr>
                  ) : (
                    outboxEvents.map((e) => (
                      <tr key={e.id}>
                        <td><strong>{e.eventType}</strong></td>
                        <td className="mono">{e.aggregateType}#{e.aggregateId}</td>
                        <td><span className={`status-badge ${e.status === 'PUBLISHED' ? 'status-green' : 'status-amber'}`}>{e.status}</span></td>
                        <td>{e.retryCount}/{e.maxRetries}</td>
                        <td style={{ fontSize: '0.8rem', color: '#64748b' }}>{new Date(e.createdAt).toLocaleString()}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </section>
        )}
      </main>
    </div>
  );
}
