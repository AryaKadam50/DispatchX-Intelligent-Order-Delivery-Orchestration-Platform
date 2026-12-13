import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import apiClient from '../api/client';
import ConfirmDialog from '../components/ConfirmDialog';
import Navbar from '../components/Navbar';
import { useAuth } from '../context/AuthContext';

export default function CustomerDashboard() {
  const { user } = useAuth();
  const [stores, setStores] = useState([]);
  const [selectedStore, setSelectedStore] = useState(null);
  const [zoneFilter, setZoneFilter] = useState('');
  const [products, setProducts] = useState([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [categoryFilter, setCategoryFilter] = useState('');
  const [cart, setCart] = useState(null);
  const [loadingStores, setLoadingStores] = useState(true);
  const [loadingProducts, setLoadingProducts] = useState(false);
  const [feedback, setFeedback] = useState({ type: '', text: '' });
  const [addingId, setAddingId] = useState(null);
  const [confirmClearOpen, setConfirmClearOpen] = useState(false);

  const loadStores = async (zone = '') => {
    setLoadingStores(true);
    try {
      const res = await apiClient.get('/stores', { params: zone ? { zone } : {} });
      const list = res.data.data?.content || [];
      setStores(list);
      if (list.length > 0 && (!selectedStore || !list.some((s) => s.id === selectedStore.id))) {
        setSelectedStore(list[0]);
      } else if (list.length === 0) {
        setSelectedStore(null);
        setProducts([]);
      }
    } catch {
      setFeedback({ type: 'error', text: 'Unable to load dark stores.' });
    } finally {
      setLoadingStores(false);
    }
  };

  const loadCart = async () => {
    try {
      const res = await apiClient.get('/cart');
      setCart(res.data.data);
    } catch {
      // Transient cart fetch error leaves previous state intact
    }
  };

  const loadProducts = async (storeId, q = '', category = '') => {
    if (!storeId) return;
    setLoadingProducts(true);
    try {
      const res = await apiClient.get(`/stores/${storeId}/products`, {
        params: {
          ...(q ? { q } : {}),
          ...(category ? { category } : {}),
          size: 30
        }
      });
      setProducts(res.data.data?.content || []);
    } catch {
      setFeedback({ type: 'error', text: 'Unable to load products for selected store.' });
    } finally {
      setLoadingProducts(false);
    }
  };

  useEffect(() => {
    loadStores('');
    loadCart();
  }, []);

  useEffect(() => {
    if (selectedStore) {
      loadProducts(selectedStore.id, searchQuery, categoryFilter);
    }
  }, [selectedStore, searchQuery, categoryFilter]);

  const handleAddToCart = async (productId) => {
    setFeedback({ type: '', text: '' });
    setAddingId(productId);
    try {
      const res = await apiClient.post('/cart/items', { productId, quantity: 1 });
      setCart(res.data.data);
      setFeedback({ type: 'success', text: 'Added item to cart.' });
    } catch (err) {
      setFeedback({
        type: 'error',
        text: err.response?.data?.message || 'Could not add item to cart.'
      });
    } finally {
      setAddingId(null);
    }
  };

  const handleClearAndSwitch = async () => {
    await apiClient.delete('/cart');
    await loadCart();
    setConfirmClearOpen(false);
    setFeedback({ type: 'success', text: 'Cart cleared. You can now add items from any store.' });
  };

  const categories = [...new Set(products.map((p) => p.category))];

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>Storefront &amp; Quick Catalog</h1>
            <p>
              Welcome, <strong>{user?.fullName}</strong> &bull; Select a dark store to browse live inventory.
            </p>
          </div>
          <Link to="/customer/cart" className="btn btn-primary">
            View Cart ({cart?.totalItems || 0}) &bull; ₹{Number(cart?.totalAmount || 0).toFixed(2)}
          </Link>
        </div>

        {feedback.text && (
          <div className={feedback.type === 'error' ? 'alert-error' : 'alert-success'} role="status">
            {feedback.text}
            {feedback.text.includes('another store') && (
              <button
                type="button"
                className="btn btn-sm btn-secondary"
                style={{ marginLeft: '0.75rem' }}
                onClick={() => setConfirmClearOpen(true)}
              >
                Clear Existing Cart
              </button>
            )}
          </div>
        )}

        <div className="toolbar">
          <input
            aria-label="Filter stores by zone"
            className="input"
            placeholder="Filter stores by zone (e.g. Bandra)"
            value={zoneFilter}
            onChange={(e) => setZoneFilter(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') loadStores(zoneFilter);
            }}
          />
          <button type="button" className="btn btn-secondary" onClick={() => loadStores(zoneFilter)}>
            Apply Zone
          </button>
          {zoneFilter && (
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => {
                setZoneFilter('');
                loadStores('');
              }}
            >
              Reset
            </button>
          )}
        </div>

        {loadingStores ? (
          <div className="loading-state" role="status" style={{ marginBottom: '1.25rem' }}>
            <span className="spinner" aria-hidden="true" />
            <span>Loading active dark stores...</span>
          </div>
        ) : stores.length === 0 ? (
          <div className="empty-state" style={{ marginBottom: '1.25rem' }}>
            <h3>No dark stores found</h3>
            <p>Try resetting your zone filter to view all active hubs.</p>
          </div>
        ) : (
          <div className="grid-cards" role="list" aria-label="Dark stores">
            {stores.map((store) => {
              const isSelected = selectedStore?.id === store.id;
              return (
                <div
                  key={store.id}
                  role="button"
                  tabIndex={0}
                  aria-pressed={isSelected}
                  className={`card card-interactive ${isSelected ? 'card-selected' : ''}`}
                  onClick={() => {
                    setSelectedStore(store);
                    setCategoryFilter('');
                  }}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ' ') {
                      e.preventDefault();
                      setSelectedStore(store);
                      setCategoryFilter('');
                    }
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                    <span className="status-badge status-green">{store.zone}</span>
                    <span className="mono" style={{ fontSize: '0.78rem', color: '#64748b' }}>
                      ~{store.avgPrepTimeMinutes}m prep
                    </span>
                  </div>
                  <h3 style={{ marginTop: '0.75rem', fontSize: '1.05rem' }}>{store.name}</h3>
                  <p style={{ color: '#475569', fontSize: '0.85rem', marginTop: '0.35rem' }}>
                    {store.address}
                  </p>
                </div>
              );
            })}
          </div>
        )}

        {selectedStore && (
          <section className="card">
            <div className="page-header" style={{ marginBottom: '1rem' }}>
              <div>
                <h2 style={{ fontSize: '1.2rem' }}>{selectedStore.name} — Products</h2>
                <p style={{ fontSize: '0.85rem' }}>Live inventory from PostgreSQL</p>
              </div>
              <div className="toolbar" style={{ marginBottom: 0 }}>
                <input
                  aria-label="Search products"
                  className="input"
                  placeholder="Search products..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                />
                <select
                  aria-label="Filter by product category"
                  className="select"
                  value={categoryFilter}
                  onChange={(e) => setCategoryFilter(e.target.value)}
                >
                  <option value="">All Categories</option>
                  {categories.map((cat) => (
                    <option key={cat} value={cat}>
                      {cat}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            {loadingProducts ? (
              <div className="loading-state" role="status">
                <span className="spinner" aria-hidden="true" />
                <span>Loading store catalog...</span>
              </div>
            ) : products.length === 0 ? (
              <div className="empty-state">
                <h3>No matching products</h3>
                <p>No active products match your search or category filter in this store.</p>
              </div>
            ) : (
              <div className="grid-cards" style={{ marginBottom: 0 }}>
                {products.map((product) => (
                  <div
                    className="card"
                    key={product.id}
                    style={{ display: 'flex', flexDirection: 'column', justifyContent: 'space-between' }}
                  >
                    <div>
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                        <span className="status-badge status-indigo">{product.category}</span>
                        <span className={`status-badge ${product.inStock ? 'status-green' : 'status-red'}`}>
                          {product.inStock ? `${product.availableQuantity} in stock` : 'Out of stock'}
                        </span>
                      </div>
                      <h3 style={{ marginTop: '0.75rem', fontSize: '1rem' }}>{product.name}</h3>
                      <p style={{ color: '#64748b', fontSize: '0.82rem', marginTop: '0.25rem' }}>
                        {product.description || product.sku}
                      </p>
                    </div>
                    <div
                      style={{
                        display: 'flex',
                        justifyContent: 'space-between',
                        alignItems: 'center',
                        marginTop: '1rem',
                        paddingTop: '0.75rem',
                        borderTop: '1px solid #e2e8f0'
                      }}
                    >
                      <strong style={{ fontSize: '1.1rem' }}>₹{Number(product.price).toFixed(2)}</strong>
                      <button
                        type="button"
                        className="btn btn-primary btn-sm"
                        disabled={!product.inStock || addingId === product.id}
                        onClick={() => handleAddToCart(product.id)}
                      >
                        {addingId === product.id ? 'Adding...' : 'Add to Cart'}
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        )}
      </main>

      <ConfirmDialog
        open={confirmClearOpen}
        title="Clear Existing Cart?"
        message="Each order maps to a single dark store. Clearing your cart removes your current items so you can shop from another store."
        confirmLabel="Clear Cart"
        onConfirm={handleClearAndSwitch}
        onCancel={() => setConfirmClearOpen(false)}
      />
    </div>
  );
}
