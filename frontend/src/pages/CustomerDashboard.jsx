import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';
import { useAuth } from '../context/AuthContext';

export default function CustomerDashboard() {
  const { user } = useAuth();
  const [stores, setStores] = useState([]);
  const [error, setError] = useState('');

  useEffect(() => {
    apiClient
      .get('/stores')
      .then((res) => setStores(res.data.data || []))
      .catch(() => setError('Unable to load dark stores right now.'));
  }, []);

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <h1>Customer Storefront</h1>
          <p>
            Signed in as <strong>{user?.email}</strong> (Zone: {user?.zone || 'Mumbai'}).
            Product catalog, cart, and order tracking arrive in Phase 2 &amp; 5.
          </p>
        </div>

        {error && <div className="alert-error">{error}</div>}

        <div className="grid-cards">
          {stores.map((store) => (
            <div className="card" key={store.id}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <span className="status-badge status-green">{store.zone}</span>
                <span className="mono" style={{ fontSize: '0.78rem', color: '#64748b' }}>
                  ~{store.avgPrepTimeMinutes}m prep
                </span>
              </div>
              <h3 style={{ marginTop: '0.75rem', fontSize: '1.05rem' }}>{store.name}</h3>
              <p style={{ color: '#475569', fontSize: '0.875rem', marginTop: '0.35rem' }}>
                {store.address}
              </p>
            </div>
          ))}
        </div>
      </main>
    </div>
  );
}
