import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import Navbar from '../components/Navbar';
import { statusBadgeClass } from './OrderHistoryPage';

const NEXT_DELIVERY_STATUS = {
  ASSIGNED: 'ACCEPTED',
  ACCEPTED: 'OUT_FOR_DELIVERY',
  PICKED_UP: 'OUT_FOR_DELIVERY',
  OUT_FOR_DELIVERY: 'DELIVERED'
};

export default function DeliveryDashboard() {
  const [partner, setPartner] = useState(null);
  const [assignments, setAssignments] = useState([]);
  const [feedback, setFeedback] = useState({ type: '', text: '' });

  const loadData = async () => {
    try {
      const [meRes, assignRes] = await Promise.all([
        apiClient.get('/delivery/me'),
        apiClient.get('/delivery/assignments')
      ]);
      setPartner(meRes.data.data);
      setAssignments(assignRes.data.data || []);
    } catch {
      setFeedback({ type: 'error', text: 'Unable to load delivery partner console.' });
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const toggleAvailability = async () => {
    if (!partner) return;
    setFeedback({ type: '', text: '' });
    const nextStatus = partner.availabilityStatus === 'AVAILABLE' ? 'OFFLINE' : 'AVAILABLE';
    try {
      const res = await apiClient.patch('/delivery/me/availability', { availabilityStatus: nextStatus });
      setPartner(res.data.data);
      setFeedback({ type: 'success', text: `Availability updated to ${nextStatus}.` });
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Could not update availability.' });
    }
  };

  const advanceDelivery = async (deliveryId, status) => {
    setFeedback({ type: '', text: '' });
    try {
      await apiClient.patch(`/delivery/assignments/${deliveryId}/status`, { status });
      setFeedback({ type: 'success', text: `Delivery #${deliveryId} updated to ${status}.` });
      loadData();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Failed to update delivery status.' });
    }
  };

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>Delivery Partner Console</h1>
            <p>Manage availability, inspect assignment scores, and update live delivery progress.</p>
          </div>
          {partner && (
            <button type="button" className="btn btn-primary" onClick={toggleAvailability}>
              {partner.availabilityStatus === 'AVAILABLE' ? 'Go Offline' : 'Go Available'}
            </button>
          )}
        </div>

        {feedback.text && (
          <div className={feedback.type === 'error' ? 'alert-error' : 'alert-success'}>
            {feedback.text}
          </div>
        )}

        {partner && (
          <div className="grid-cards">
            <div className="card">
              <div className="stat-label">Availability</div>
              <div className="stat-value" style={{ fontSize: '1.35rem' }}>
                <span className={`status-badge ${partner.availabilityStatus === 'AVAILABLE' ? 'status-green' : 'status-amber'}`}>
                  {partner.availabilityStatus}
                </span>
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

        <section className="card">
          <h2 style={{ fontSize: '1.1rem', marginBottom: '0.85rem' }}>Assigned Deliveries</h2>
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Order #</th>
                  <th>Store</th>
                  <th>Distance</th>
                  <th>Est. Time</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {assignments.length === 0 ? (
                  <tr>
                    <td colSpan="6" style={{ color: '#64748b' }}>No assigned deliveries yet.</td>
                  </tr>
                ) : (
                  assignments.map((d) => {
                    const next = NEXT_DELIVERY_STATUS[d.status];
                    return (
                      <tr key={d.deliveryId}>
                        <td className="mono"><strong>{d.orderNumber}</strong></td>
                        <td>{d.storeName} ({d.storeZone})</td>
                        <td>{d.distanceKm} km</td>
                        <td>{d.estimatedDeliveryMinutes} min</td>
                        <td>
                          <span className={`status-badge ${statusBadgeClass(d.status)}`}>{d.status}</span>
                        </td>
                        <td>
                          {next ? (
                            <button
                              type="button"
                              className="btn btn-sm btn-primary"
                              onClick={() => advanceDelivery(d.deliveryId, next)}
                            >
                              Mark {next}
                            </button>
                          ) : (
                            <span style={{ color: '#64748b', fontSize: '0.8rem' }}>Completed</span>
                          )}
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </section>
      </main>
    </div>
  );
}
