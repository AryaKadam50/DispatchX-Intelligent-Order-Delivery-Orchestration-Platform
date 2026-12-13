import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';

export default function AdminDashboard() {
  const [summary, setSummary] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    apiClient
      .get('/admin/summary')
      .then((res) => setSummary(res.data.data))
      .catch(() => setError('Unable to load admin summary.'));
  }, []);

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <h1>Operations Control Tower</h1>
          <p>
            Phase 1 infrastructure overview. Order management, ETA analytics, and AI Operations
            Assistant will plug into this dashboard in Phases 2–5.
          </p>
        </div>

        {error && <div className="alert-error">{error}</div>}

        {summary && (
          <div className="grid-cards">
            <div className="card">
              <div className="stat-label">Registered Users</div>
              <div className="stat-value">{summary.totalUsers}</div>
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
      </main>
    </div>
  );
}
