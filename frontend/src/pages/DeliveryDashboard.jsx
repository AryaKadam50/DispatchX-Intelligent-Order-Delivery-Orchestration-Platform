import { useEffect, useState } from 'react';
import apiClient from '../api/client';
import ConfirmDialog from '../components/ConfirmDialog';
import Navbar from '../components/Navbar';
import { statusBadgeClass } from './OrderHistoryPage';

const NEXT_DELIVERY_STATUS = {
  ASSIGNED: 'ACCEPTED',
  ACCEPTED: 'OUT_FOR_DELIVERY',
  PICKED_UP: 'OUT_FOR_DELIVERY',
  OUT_FOR_DELIVERY: 'DELIVERED'
};

const TERMINAL_STATUSES = new Set(['DELIVERED', 'FAILED', 'CANCELLED']);

export default function DeliveryDashboard() {
  const [partner, setPartner] = useState(null);
  const [assignments, setAssignments] = useState([]);
  const [viewTab, setViewTab] = useState('active');
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState(null);
  const [confirmOfflineOpen, setConfirmOfflineOpen] = useState(false);
  const [feedback, setFeedback] = useState({ type: '', text: '' });

  const loadData = async () => {
    setLoading(true);
    try {
      const [meRes, assignRes] = await Promise.all([
        apiClient.get('/delivery/me'),
        apiClient.get('/delivery/assignments')
      ]);
      setPartner(meRes.data.data);
      setAssignments(assignRes.data.data || []);
    } catch {
      setFeedback({ type: 'error', text: 'Unable to load delivery partner console.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const updateAvailability = async (nextStatus) => {
    if (!partner) return;
    setFeedback({ type: '', text: '' });
    try {
      const res = await apiClient.patch('/delivery/me/availability', { availabilityStatus: nextStatus });
      setPartner(res.data.data);
      setConfirmOfflineOpen(false);
      setFeedback({ type: 'success', text: `Availability updated to ${nextStatus}.` });
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Could not update availability.' });
    }
  };

  const handleAvailabilityClick = () => {
    if (!partner) return;
    if (partner.availabilityStatus === 'AVAILABLE') {
      setConfirmOfflineOpen(true);
    } else {
      updateAvailability('AVAILABLE');
    }
  };

  const advanceDelivery = async (deliveryId, status) => {
    setFeedback({ type: '', text: '' });
    setBusyId(deliveryId);
    try {
      await apiClient.patch(`/delivery/assignments/${deliveryId}/status`, { status });
      setFeedback({ type: 'success', text: `Delivery #${deliveryId} updated to ${status}.` });
      await loadData();
    } catch (err) {
      setFeedback({ type: 'error', text: err.response?.data?.message || 'Failed to update delivery status.' });
    } finally {
      setBusyId(null);
    }
  };

  const activeDeliveries = assignments.filter((d) => !TERMINAL_STATUSES.has(d.status));
  const historyDeliveries = assignments.filter((d) => TERMINAL_STATUSES.has(d.status));
  const visibleRows = viewTab === 'active' ? activeDeliveries : historyDeliveries;
  const utilizationPct = partner?.maxActiveDeliveries
    ? Math.min(100, Math.round((partner.activeDeliveriesCount / partner.maxActiveDeliveries) * 100))
    : 0;

  return (
    <div className="app-shell">
      <Navbar />
      <main className="container">
        <div className="page-header">
          <div>
            <h1>Delivery Partner Console</h1>
            <p>Manage shift availability, monitor capacity workload, and update live deliveries.</p>
          </div>
          <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
            <button type="button" className="btn btn-secondary" onClick={loadData}>
              Refresh
            </button>
            {partner && (
              <button
                type="button"
                className={`btn ${partner.availabilityStatus === 'AVAILABLE' ? 'btn-danger' : 'btn-primary'}`}
                onClick={handleAvailabilityClick}
              >
                {partner.availabilityStatus === 'AVAILABLE' ? 'Go Offline' : 'Go Available'}
              </button>
            )}
          </div>
        </div>

        {feedback.text && (
          <div className={feedback.type === 'error' ? 'alert-error' : 'alert-success'} role="status">
            {feedback.text}
          </div>
        )}

        {loading && !partner ? (
          <div className="loading-state" role="status">
            <span className="spinner" aria-hidden="true" />
            <span>Loading partner console...</span>
          </div>
        ) : (
          <>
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
                  <div className="stat-label">Active Workload ({utilizationPct}%)</div>
                  <div className="stat-value">
                    {partner.activeDeliveriesCount} / {partner.maxActiveDeliveries}
                  </div>
                  <div className="progress-track" aria-hidden="true">
                    <div className="progress-fill" style={{ width: `${utilizationPct}%` }} />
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

            <div className="tabs" role="tablist" aria-label="Delivery lists">
              <button
                type="button"
                role="tab"
                aria-selected={viewTab === 'active'}
                className={`tab-btn ${viewTab === 'active' ? 'active' : ''}`}
                onClick={() => setViewTab('active')}
              >
                Active Deliveries ({activeDeliveries.length})
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={viewTab === 'history'}
                className={`tab-btn ${viewTab === 'history' ? 'active' : ''}`}
                onClick={() => setViewTab('history')}
              >
                Delivery History ({historyDeliveries.length})
              </button>
            </div>

            <section className="card">
              <h2 style={{ fontSize: '1.1rem', marginBottom: '0.85rem' }}>
                {viewTab === 'active' ? 'Assigned Active Deliveries' : 'Completed & Closed Deliveries'}
              </h2>
              {visibleRows.length === 0 ? (
                <div className="empty-state">
                  <h3>{viewTab === 'active' ? 'No active deliveries' : 'No delivery history yet'}</h3>
                  <p>
                    {viewTab === 'active'
                      ? 'Stay AVAILABLE to receive automatic weighted assignments from nearby dark stores.'
                      : 'Completed deliveries will appear here with distance and elapsed metrics.'}
                  </p>
                </div>
              ) : (
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Order #</th>
                        <th>Store &amp; Zone</th>
                        <th>Distance</th>
                        <th>Est. Time</th>
                        <th>Status</th>
                        <th>Assigned Score / Notes</th>
                        <th>Action</th>
                      </tr>
                    </thead>
                    <tbody>
                      {visibleRows.map((d) => {
                        const next = NEXT_DELIVERY_STATUS[d.status];
                        return (
                          <tr key={d.deliveryId}>
                            <td className="mono">
                              <strong>{d.orderNumber}</strong>
                            </td>
                            <td>
                              {d.storeName} ({d.storeZone})
                            </td>
                            <td>{d.distanceKm} km</td>
                            <td>{d.estimatedDeliveryMinutes} min</td>
                            <td>
                              <span className={`status-badge ${statusBadgeClass(d.status)}`}>{d.status}</span>
                            </td>
                            <td style={{ fontSize: '0.8rem', color: '#475569', maxWidth: '280px' }}>
                              <span className="mono">Score {d.assignmentScore}</span>
                              {d.assignmentReason ? ` — ${d.assignmentReason}` : ''}
                            </td>
                            <td>
                              {next ? (
                                <button
                                  type="button"
                                  className="btn btn-sm btn-primary"
                                  disabled={busyId === d.deliveryId}
                                  onClick={() => advanceDelivery(d.deliveryId, next)}
                                >
                                  {busyId === d.deliveryId ? 'Updating...' : `Mark ${next}`}
                                </button>
                              ) : (
                                <span style={{ color: '#64748b', fontSize: '0.8rem' }}>Closed</span>
                              )}
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          </>
        )}
      </main>

      <ConfirmDialog
        open={confirmOfflineOpen}
        title="Go Offline?"
        message="You will be excluded from new automatic delivery partner assignments until you switch back to AVAILABLE."
        confirmLabel="Go Offline"
        onConfirm={() => updateAvailability('OFFLINE')}
        onCancel={() => setConfirmOfflineOpen(false)}
      />
    </div>
  );
}
