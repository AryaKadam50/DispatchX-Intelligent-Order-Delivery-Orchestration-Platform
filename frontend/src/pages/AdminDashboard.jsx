import { lazy, Suspense, useEffect, useState } from 'react';
import apiClient from '../api/client';
import ConfirmDialog from '../components/ConfirmDialog';
import Navbar from '../components/Navbar';
import { statusBadgeClass } from './OrderHistoryPage';

const EtaAnalyticsPanel = lazy(() => import('../components/EtaAnalyticsPanel'));
const AiCopilotPanel = lazy(() => import('../components/AiCopilotPanel'));

const ACTIVE_ORDER_STATUSES = new Set([
  'CREATED',
  'INVENTORY_RESERVED',
  'PAYMENT_CONFIRMED',
  'PREPARING',
  'READY_FOR_PICKUP',
  'OUT_FOR_DELIVERY'
]);

const DESTRUCTIVE_TRANSITIONS = new Set(['CANCELLED', 'DELIVERY_FAILED']);

export default function AdminDashboard() {
  const [tab, setTab] = useState('orders');
  const [loading, setLoading] = useState(true);
  const [etaLoading, setEtaLoading] = useState(false);
  const [etaError, setEtaError] = useState('');

  const [summary, setSummary] = useState(null);
  const [orders, setOrders] = useState([]);
  const [stores, setStores] = useState([]);
  const [products, setProducts] = useState([]);
  const [inventory, setInventory] = useState([]);
  const [payments, setPayments] = useState([]);
  const [deliveries, setDeliveries] = useState([]);
  const [partners, setPartners] = useState([]);
  const [outboxEvents, setOutboxEvents] = useState([]);
  const [etaAnalytics, setEtaAnalytics] = useState(null);
  const [stockDrafts, setStockDrafts] = useState({});
  const [feedback, setFeedback] = useState({ type: '', text: '' });

  const [orderStatusFilter, setOrderStatusFilter] = useState('ALL');
  const [confirmAction, setConfirmAction] = useState(null);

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
    setLoading(true);
    try {
      const [sumRes, ordRes, stoRes, prodRes, invRes, payRes, delRes, partRes, outRes] = await Promise.all([
        apiClient.get('/admin/summary'),
        apiClient.get('/admin/orders', { params: { size: 50 } }),
        apiClient.get('/admin/stores', { params: { size: 30 } }),
        apiClient.get('/admin/products', { params: { size: 30 } }),
        apiClient.get('/admin/inventory', { params: { size: 30 } }),
        apiClient.get('/admin/payments', { params: { size: 30 } }),
        apiClient.get('/admin/deliveries', { params: { size: 30 } }),
        apiClient.get('/admin/delivery-partners'),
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
      setPartners(partRes.data.data || []);
      setOutboxEvents(outRes.data.data?.content || []);
    } catch {
      setFeedback({ type: 'error', text: 'Failed to load admin control tower data.' });
    } finally {
      setLoading(false);
    }
  };

  const loadEtaAnalytics = async () => {
    setEtaLoading(true);
    setEtaError('');
    try {
      const res = await apiClient.get('/admin/eta/analytics');
      setEtaAnalytics(res.data.data);
    } catch {
      setEtaError('Unable to load ETA analytics.');
    } finally {
      setEtaLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  useEffect(() => {
    if (tab === 'eta' && !etaAnalytics && !etaLoading) {
      loadEtaAnalytics();
    }
  }, [tab]);

  const executeOrderTransition = async (orderId, targetStatus) => {
    setFeedback({ type: '', text: '' });
    try {
      await apiClient.patch(`/admin/orders/${orderId}/status`, { targetStatus });
      setFeedback({ type: 'success', text: `Order #${orderId} moved to ${targetStatus}.` });
      await loadAll();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Transition failed.' });
    }
  };

  const handleOrderTransitionClick = (order, targetStatus) => {
    if (DESTRUCTIVE_TRANSITIONS.has(targetStatus)) {
      setConfirmAction({
        title: `Move ${order.orderNumber} to ${targetStatus}?`,
        message: 'This terminal transition will cancel or fail active fulfillment and release reserved resources.',
        confirmLabel: `Mark ${targetStatus}`,
        run: async () => {
          await executeOrderTransition(order.id, targetStatus);
          setConfirmAction(null);
        }
      });
      return;
    }
    executeOrderTransition(order.id, targetStatus);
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

  const toggleStoreActive = (store) => {
    const action = store.active ? 'deactivate' : 'activate';
    if (store.active) {
      setConfirmAction({
        title: `Deactivate ${store.name}?`,
        message: 'Customers will no longer be able to browse or place orders from this store until reactivated.',
        confirmLabel: 'Deactivate Store',
        run: async () => {
          await apiClient.patch(`/admin/stores/${store.id}/deactivate`);
          setConfirmAction(null);
          loadAll();
        }
      });
    } else {
      apiClient.patch(`/admin/stores/${store.id}/${action}`).then(loadAll);
    }
  };

  const toggleProductActive = (product) => {
    const action = product.active ? 'deactivate' : 'activate';
    if (product.active) {
      setConfirmAction({
        title: `Deactivate ${product.name}?`,
        message: 'This SKU will be blocked from cart additions and customer checkout.',
        confirmLabel: 'Deactivate Product',
        run: async () => {
          await apiClient.patch(`/admin/products/${product.id}/deactivate`);
          setConfirmAction(null);
          loadAll();
        }
      });
    } else {
      apiClient.patch(`/admin/products/${product.id}/${action}`).then(loadAll);
    }
  };

  const activeOrdersCount = orders.filter((o) => ACTIVE_ORDER_STATUSES.has(o.status)).length;
  const completedOrdersCount = orders.filter((o) => o.status === 'DELIVERED').length;
  const lowStockCount = inventory.filter((i) => i.lowStock).length;
  const filteredOrders =
    orderStatusFilter === 'ALL' ? orders : orders.filter((o) => o.status === orderStatusFilter);

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>Operations Control Tower</h1>
            <p>Manage dark stores, live inventory, fleet assignments, ETA accuracy, and AI diagnostics.</p>
          </div>
          <div style={{ display: 'flex', gap: '0.6rem', alignItems: 'center', flexWrap: 'wrap' }}>
            {summary && (
              <>
                <span className={`status-badge ${summary.kafkaEnabled ? 'status-green' : 'status-indigo'}`}>
                  Kafka: {summary.kafkaEnabled ? 'ON' : 'DEV-IN-PROC'}
                </span>
                <span className={`status-badge ${summary.redisCacheEnabled ? 'status-green' : 'status-indigo'}`}>
                  Redis: {summary.redisCacheEnabled ? 'ON' : 'LOCAL-FALLBACK'}
                </span>
              </>
            )}
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => {
                loadAll();
                if (tab === 'eta') loadEtaAnalytics();
              }}
            >
              Refresh All
            </button>
          </div>
        </div>

        {feedback.text && (
          <div className={feedback.type === 'error' ? 'alert-error' : 'alert-success'} role="status">
            {feedback.text}
          </div>
        )}

        {summary && (
          <div className="grid-cards">
            <div className="card">
              <div className="stat-label">Total Orders</div>
              <div className="stat-value">{summary.totalOrders}</div>
              <p style={{ fontSize: '0.78rem', color: '#64748b', marginTop: '0.2rem' }}>
                {activeOrdersCount} active &bull; {completedOrdersCount} delivered
              </p>
            </div>
            <div className="card">
              <div className="stat-label">Succeeded Revenue</div>
              <div className="stat-value">₹{Number(summary.succeededRevenue || 0).toFixed(2)}</div>
            </div>
            <div className="card">
              <div className="stat-label">Stores &amp; Stock Alerts</div>
              <div className="stat-value">{summary.activeStores} stores</div>
              <p style={{ fontSize: '0.78rem', color: lowStockCount > 0 ? '#b91c1c' : '#065f46', marginTop: '0.2rem' }}>
                {lowStockCount} low-stock SKU alerts
              </p>
            </div>
            <div className="card">
              <div className="stat-label">Available Riders</div>
              <div className="stat-value">{summary.availableDeliveryPartners}</div>
              <p style={{ fontSize: '0.78rem', color: '#64748b', marginTop: '0.2rem' }}>
                {partners.length} total fleet partners
              </p>
            </div>
            <div className="card">
              <div className="stat-label">Outbox Queue</div>
              <div className="stat-value">{summary.outboxPendingCount} pending</div>
              <p style={{ fontSize: '0.78rem', color: summary.outboxFailedCount > 0 ? '#b91c1c' : '#64748b', marginTop: '0.2rem' }}>
                {summary.outboxPublishedCount} published &bull; {summary.outboxFailedCount} failed/DLQ
              </p>
            </div>
          </div>
        )}

        <div className="tabs" role="tablist" aria-label="Control tower sections">
          <button type="button" role="tab" aria-selected={tab === 'orders'} className={`tab-btn ${tab === 'orders' ? 'active' : ''}`} onClick={() => setTab('orders')}>
            Orders ({orders.length})
          </button>
          <button type="button" role="tab" aria-selected={tab === 'inventory'} className={`tab-btn ${tab === 'inventory' ? 'active' : ''}`} onClick={() => setTab('inventory')}>
            Inventory ({inventory.length})
          </button>
          <button type="button" role="tab" aria-selected={tab === 'catalog'} className={`tab-btn ${tab === 'catalog' ? 'active' : ''}`} onClick={() => setTab('catalog')}>
            Stores &amp; Products
          </button>
          <button type="button" role="tab" aria-selected={tab === 'payments'} className={`tab-btn ${tab === 'payments' ? 'active' : ''}`} onClick={() => setTab('payments')}>
            Payments ({payments.length})
          </button>
          <button type="button" role="tab" aria-selected={tab === 'deliveries'} className={`tab-btn ${tab === 'deliveries' ? 'active' : ''}`} onClick={() => setTab('deliveries')}>
            Deliveries &amp; Fleet ({deliveries.length})
          </button>
          <button type="button" role="tab" aria-selected={tab === 'outbox'} className={`tab-btn ${tab === 'outbox' ? 'active' : ''}`} onClick={() => setTab('outbox')}>
            Outbox ({outboxEvents.length})
          </button>
          <button type="button" role="tab" aria-selected={tab === 'eta'} className={`tab-btn ${tab === 'eta' ? 'active' : ''}`} onClick={() => setTab('eta')}>
            ETA Analytics
          </button>
          <button type="button" role="tab" aria-selected={tab === 'ai'} className={`tab-btn ${tab === 'ai' ? 'active' : ''}`} onClick={() => setTab('ai')}>
            AI Assistant
          </button>
        </div>

        {loading && !summary ? (
          <div className="loading-state" role="status">
            <span className="spinner" aria-hidden="true" />
            <span>Loading operations telemetry...</span>
          </div>
        ) : (
          <>
            {tab === 'orders' && (
              <section className="card">
                <div className="section-header-inline">
                  <h2 style={{ fontSize: '1.05rem' }}>Order Orchestration Queue</h2>
                  <select
                    aria-label="Filter admin orders by status"
                    className="select"
                    value={orderStatusFilter}
                    onChange={(e) => setOrderStatusFilter(e.target.value)}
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
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Order #</th>
                        <th>Customer</th>
                        <th>Store</th>
                        <th>Status</th>
                        <th>ETA / Actual</th>
                        <th>Total</th>
                        <th>Advance Lifecycle &amp; Dispatch</th>
                      </tr>
                    </thead>
                    <tbody>
                      {filteredOrders.length === 0 ? (
                        <tr>
                          <td colSpan="7" style={{ color: '#64748b' }}>
                            No orders match the selected filter.
                          </td>
                        </tr>
                      ) : (
                        filteredOrders.map((order) => (
                          <tr key={order.id}>
                            <td className="mono"><strong>{order.orderNumber}</strong></td>
                            <td>{order.customerName}</td>
                            <td>{order.storeName}</td>
                            <td>
                              <span className={`status-badge ${statusBadgeClass(order.status)}`}>{order.status}</span>
                            </td>
                            <td style={{ fontSize: '0.8rem' }}>
                              {order.etaPrediction ? (
                                <div>
                                  <strong>{order.etaPrediction.predictedDurationMinutes}m</strong>{' '}
                                  <span
                                    className={`status-badge ${
                                      order.etaPrediction.predictionSource === 'ML_SERVICE'
                                        ? 'status-indigo'
                                        : 'status-amber'
                                    }`}
                                  >
                                    {order.etaPrediction.predictionSource === 'ML_SERVICE' ? 'ML' : 'Fallback'}
                                  </span>
                                  {order.etaPrediction.actualDurationMinutes != null && (
                                    <div style={{ color: '#065f46', marginTop: '0.15rem' }}>
                                      Actual: {order.etaPrediction.actualDurationMinutes}m
                                    </div>
                                  )}
                                </div>
                              ) : (
                                '-'
                              )}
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
                                    className={`btn btn-sm ${DESTRUCTIVE_TRANSITIONS.has(next) ? 'btn-danger' : 'btn-secondary'}`}
                                    onClick={() => handleOrderTransitionClick(order, next)}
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
                              aria-label={`Available stock for ${item.productName}`}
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
                                className={`btn btn-sm ${s.active ? 'btn-danger' : 'btn-secondary'}`}
                                onClick={() => toggleStoreActive(s)}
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
                                className={`btn btn-sm ${p.active ? 'btn-danger' : 'btn-secondary'}`}
                                onClick={() => toggleProductActive(p)}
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
                        <label htmlFor="storeName">Name</label>
                        <input id="storeName" required value={newStore.name} onChange={(e) => setNewStore({ ...newStore, name: e.target.value })} placeholder="DispatchX Dark Store - Worli" />
                      </div>
                      <div className="form-group">
                        <label htmlFor="storeZone">Zone</label>
                        <input id="storeZone" required value={newStore.zone} onChange={(e) => setNewStore({ ...newStore, zone: e.target.value })} placeholder="Worli" />
                      </div>
                      <div className="form-group">
                        <label htmlFor="storeAddress">Address</label>
                        <input id="storeAddress" required value={newStore.address} onChange={(e) => setNewStore({ ...newStore, address: e.target.value })} placeholder="Sea Face Hub, Worli" />
                      </div>
                      <button type="submit" className="btn btn-primary" style={{ width: '100%' }}>Create Store</button>
                    </form>
                  </section>

                  <section className="card">
                    <h3 style={{ fontSize: '1rem', marginBottom: '0.75rem' }}>Add Product</h3>
                    <form onSubmit={handleCreateProduct}>
                      <div className="form-group">
                        <label htmlFor="productStore">Store</label>
                        <select id="productStore" value={newProduct.storeId} onChange={(e) => setNewProduct({ ...newProduct, storeId: e.target.value })}>
                          {stores.map((s) => (
                            <option key={s.id} value={s.id}>{s.name}</option>
                          ))}
                        </select>
                      </div>
                      <div className="form-group">
                        <label htmlFor="productSku">SKU</label>
                        <input id="productSku" required value={newProduct.sku} onChange={(e) => setNewProduct({ ...newProduct, sku: e.target.value })} placeholder="DX-BND-099" />
                      </div>
                      <div className="form-group">
                        <label htmlFor="productName">Name</label>
                        <input id="productName" required value={newProduct.name} onChange={(e) => setNewProduct({ ...newProduct, name: e.target.value })} placeholder="Matcha Green Tea 250ml" />
                      </div>
                      <div className="form-group">
                        <label htmlFor="productCat">Category</label>
                        <input id="productCat" required value={newProduct.category} onChange={(e) => setNewProduct({ ...newProduct, category: e.target.value })} />
                      </div>
                      <div className="form-group">
                        <label htmlFor="productPrice">Price (₹)</label>
                        <input id="productPrice" required type="number" step="0.01" value={newProduct.price} onChange={(e) => setNewProduct({ ...newProduct, price: e.target.value })} />
                      </div>
                      <div className="form-group">
                        <label htmlFor="productStock">Initial Stock</label>
                        <input id="productStock" required type="number" value={newProduct.initialStock} onChange={(e) => setNewProduct({ ...newProduct, initialStock: e.target.value })} />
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
              <div style={{ display: 'grid', gap: '1.25rem' }}>
                <section className="card">
                  <h2 style={{ fontSize: '1.05rem', marginBottom: '0.85rem' }}>Delivery Partners Fleet ({partners.length})</h2>
                  <div className="table-wrap">
                    <table className="data-table">
                      <thead>
                        <tr>
                          <th>Partner</th>
                          <th>Zone &amp; Vehicle</th>
                          <th>Availability</th>
                          <th>Workload</th>
                          <th>Avg Time</th>
                          <th>Rating</th>
                        </tr>
                      </thead>
                      <tbody>
                        {partners.map((p) => (
                          <tr key={p.partnerId}>
                            <td><strong>{p.fullName}</strong></td>
                            <td>{p.zone} &bull; <span className="mono" style={{ fontSize: '0.78rem' }}>{p.vehicleType}</span></td>
                            <td>
                              <span className={`status-badge ${p.availabilityStatus === 'AVAILABLE' ? 'status-green' : 'status-amber'}`}>
                                {p.availabilityStatus}
                              </span>
                            </td>
                            <td className="mono">{p.activeDeliveriesCount} / {p.maxActiveDeliveries}</td>
                            <td>{p.avgDeliveryTimeMinutes} min</td>
                            <td>{p.rating} ★</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </section>

                <section className="card">
                  <h2 style={{ fontSize: '1.05rem', marginBottom: '0.85rem' }}>Order Delivery Assignments</h2>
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
              </div>
            )}

            {tab === 'outbox' && (
              <section className="card">
                <div className="section-header-inline">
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
                            <td>
                              <span
                                className={`status-badge ${
                                  e.status === 'PUBLISHED' ? 'status-green' : e.status === 'DEAD_LETTER' ? 'status-red' : 'status-amber'
                                }`}
                              >
                                {e.status}
                              </span>
                            </td>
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

            {tab === 'eta' && (
              <Suspense
                fallback={
                  <div className="loading-state" role="status">
                    <span className="spinner" aria-hidden="true" />
                    <span>Loading ETA analytics charts...</span>
                  </div>
                }
              >
                <EtaAnalyticsPanel
                  analytics={etaAnalytics}
                  orders={orders}
                  loading={etaLoading}
                  error={etaError}
                  onRefresh={loadEtaAnalytics}
                />
              </Suspense>
            )}

            {tab === 'ai' && (
              <Suspense
                fallback={
                  <div className="loading-state" role="status">
                    <span className="spinner" aria-hidden="true" />
                    <span>Loading AI Operations Assistant...</span>
                  </div>
                }
              >
                <AiCopilotPanel />
              </Suspense>
            )}
          </>
        )}
      </main>

      <ConfirmDialog
        open={Boolean(confirmAction)}
        title={confirmAction?.title || 'Confirm Action'}
        message={confirmAction?.message || ''}
        confirmLabel={confirmAction?.confirmLabel || 'Confirm'}
        onConfirm={() => confirmAction?.run?.()}
        onCancel={() => setConfirmAction(null)}
      />
    </div>
  );
}
