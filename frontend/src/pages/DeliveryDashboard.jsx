import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';

export default function DeliveryDashboard() {
  const [partner, setPartner] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    apiClient
      .get('/delivery/me')
      .then((res) => setPartner(res.data.data))
      .catch(() => setError('Unable to load delivery partner profile.'));
  }, []);

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <h1>Delivery Partner Console</h1>
          <p>Phase 1 partner profile shell. Assigned deliveries and status controls arrive in Phase 3 &amp; 5.</p>
        </div>

        {error && <div className="alert-error">{error}</div>}

        {partner && (
          <div className="grid-cards">
            <div className="card">
              <div className="stat-label">Availability</div>
              <div className="stat-value" style={{ fontSize: '1.35rem' }}>
                <span className="status-badge status-green">{partner.availabilityStatus}</span>
              </div>
              <p style={{ marginTop: '0.5rem', fontSize: '0.85rem', color: '#475569' }}>
                Zone: {partner.zone} &bull; {partner.vehicleType}
              </p>
            </div>
            <div className="card">
              <div className="stat-label">Workload</div>
              <div className="stat-value">
                {partner.activeDeliveriesCount} / {partner.maxActiveDeliveries}
              </div>
            </div>
            <div className="card">
              <div className="stat-label">Avg Delivery Time</div>
              <div className="stat-value">{partner.avgDeliveryTimeMinutes} min</div>
            </div>
            <div className="card">
              <div className="stat-label">Partner Rating</div>
              <div className="stat-value">{partner.rating} ★</div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
