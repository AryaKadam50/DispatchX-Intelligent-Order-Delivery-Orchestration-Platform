import { useMemo, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis
} from 'recharts';

function CustomComparisonTooltip({ active, payload, label }) {
  if (!active || !payload || payload.length === 0) return null;
  const row = payload[0]?.payload;
  return (
    <div
      style={{
        background: '#ffffff',
        border: '1px solid #cbd5e1',
        borderRadius: '8px',
        padding: '0.65rem 0.85rem',
        fontSize: '0.82rem',
        boxShadow: '0 4px 12px rgba(15, 23, 42, 0.12)'
      }}
    >
      <div className="mono" style={{ fontWeight: 700, marginBottom: '0.3rem' }}>
        {label}
      </div>
      <div>
        Source:{' '}
        <strong>{row.source === 'ML_SERVICE' ? 'ML Service (Random Forest)' : 'Rule-Based Fallback'}</strong>
      </div>
      <div style={{ color: '#4f46e5' }}>Predicted ETA: {row.Predicted} min</div>
      <div style={{ color: '#ea580c' }}>Actual Duration: {row.Actual} min</div>
      {row.absError != null && (
        <div style={{ color: '#475569', marginTop: '0.2rem' }}>Abs Error: {row.absError} min</div>
      )}
    </div>
  );
}

export default function EtaAnalyticsPanel({ analytics, orders = [], loading, error, onRefresh }) {
  const [dateRange, setDateRange] = useState('ALL');
  const [sourceFilter, setSourceFilter] = useState('ALL');

  const computed = useMemo(() => {
    if (!analytics) return null;

    // Unfiltered default uses the authoritative aggregate metrics from GET /api/v1/admin/eta/analytics
    if (dateRange === 'ALL' && sourceFilter === 'ALL') {
      const points = (analytics.actualVsPredicted || []).map((p) => ({
        order: p.orderNumber,
        Predicted: Number(p.predictedMinutes),
        Actual: Number(p.actualMinutes),
        absError: p.absoluteErrorMinutes != null ? Number(p.absoluteErrorMinutes) : null,
        source: p.predictionSource
      }));
      return {
        totalPredictions: analytics.totalPredictions,
        mlCount: analytics.mlPredictionsCount,
        fallbackCount: analytics.fallbackPredictionsCount,
        completedComparisons: analytics.completedComparisons,
        mae: analytics.meanAbsoluteErrorMinutes,
        avgSignedError: analytics.averageSignedErrorMinutes,
        points,
        isFiltered: false
      };
    }

    const now = Date.now();
    const startOfToday = new Date();
    startOfToday.setHours(0, 0, 0, 0);
    const cutoffMs =
      dateRange === 'TODAY'
        ? startOfToday.getTime()
        : dateRange === 'LAST_7_DAYS'
        ? now - 7 * 24 * 60 * 60 * 1000
        : 0;

    const matchingPredictions = orders
      .map((o) => o.etaPrediction)
      .filter((eta) => {
        if (!eta) return false;
        if (sourceFilter !== 'ALL' && eta.predictionSource !== sourceFilter) return false;
        if (cutoffMs > 0) {
          const ts = new Date(eta.createdAt).getTime();
          if (Number.isNaN(ts) || ts < cutoffMs) return false;
        }
        return true;
      });

    const mlCount = matchingPredictions.filter((p) => p.predictionSource === 'ML_SERVICE').length;
    const fallbackCount = matchingPredictions.filter((p) => p.predictionSource === 'RULE_BASED_FALLBACK').length;
    const completed = matchingPredictions.filter((p) => p.actualDurationMinutes != null);

    const mae =
      completed.length > 0
        ? Math.round((completed.reduce((s, p) => s + Number(p.absoluteErrorMinutes || 0), 0) / completed.length) * 100) /
          100
        : null;
    const avgSignedError =
      completed.length > 0
        ? Math.round((completed.reduce((s, p) => s + Number(p.predictionErrorMinutes || 0), 0) / completed.length) * 100) /
          100
        : null;

    const points = completed.slice(0, 30).map((p) => ({
      order: p.orderNumber,
      Predicted: Number(p.predictedDurationMinutes),
      Actual: Number(p.actualDurationMinutes),
      absError: p.absoluteErrorMinutes != null ? Number(p.absoluteErrorMinutes) : null,
      source: p.predictionSource
    }));

    return {
      totalPredictions: matchingPredictions.length,
      mlCount,
      fallbackCount,
      completedComparisons: completed.length,
      mae,
      avgSignedError,
      points,
      isFiltered: true
    };
  }, [analytics, orders, dateRange, sourceFilter]);

  if (loading && !analytics) {
    return (
      <div className="loading-state" role="status">
        <span className="spinner" aria-hidden="true" />
        <span>Loading ETA prediction analytics...</span>
      </div>
    );
  }

  if (error) {
    return (
      <div className="alert-error" role="alert" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span>{error}</span>
        <button type="button" className="btn btn-sm btn-secondary" onClick={onRefresh}>
          Retry
        </button>
      </div>
    );
  }

  if (!computed) {
    return (
      <div className="empty-state">
        <h3>ETA analytics unavailable</h3>
        <p>Refresh to retrieve ETA prediction records.</p>
      </div>
    );
  }

  const totalPreds = computed.totalPredictions || 0;
  const mlPct = totalPreds > 0 ? Math.round((computed.mlCount / totalPreds) * 100) : 0;
  const sourceChartData = [
    { source: 'ML Service', count: computed.mlCount, fill: '#4f46e5' },
    { source: 'Rule-Based Fallback', count: computed.fallbackCount, fill: '#d97706' }
  ];

  return (
    <div style={{ display: 'grid', gap: '1.25rem' }}>
      <section className="card">
        <div className="section-header-inline" style={{ marginBottom: 0 }}>
          <div>
            <h2 style={{ fontSize: '1.05rem' }}>ETA Accuracy &amp; Prediction Telemetry</h2>
            <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)' }}>
              Distinguishes live FastAPI Random Forest predictions from deterministic fallback estimates.
              {computed.isFiltered ? ` Showing filtered window (${orders.length} loaded orders).` : ''}
            </p>
          </div>
          <div className="toolbar" style={{ marginBottom: 0 }}>
            <select
              aria-label="Filter ETA analytics by date range"
              className="select"
              value={dateRange}
              onChange={(e) => setDateRange(e.target.value)}
            >
              <option value="ALL">All Time</option>
              <option value="TODAY">Today</option>
              <option value="LAST_7_DAYS">Last 7 Days</option>
            </select>
            <select
              aria-label="Filter ETA analytics by prediction source"
              className="select"
              value={sourceFilter}
              onChange={(e) => setSourceFilter(e.target.value)}
            >
              <option value="ALL">All Sources</option>
              <option value="ML_SERVICE">ML Service Only</option>
              <option value="RULE_BASED_FALLBACK">Rule Fallback Only</option>
            </select>
            <button type="button" className="btn btn-sm btn-secondary" onClick={onRefresh}>
              Refresh
            </button>
          </div>
        </div>
      </section>

      <div className="grid-cards" style={{ marginBottom: 0 }}>
        <div className="card">
          <div className="stat-label">Total ETA Predictions</div>
          <div className="stat-value">{computed.totalPredictions}</div>
          <p style={{ fontSize: '0.8rem', color: '#475569', marginTop: '0.25rem' }}>
            ML: <strong>{computed.mlCount}</strong> ({mlPct}%) &bull; Fallback: <strong>{computed.fallbackCount}</strong>
          </p>
          <div className="eta-breakdown-bar" aria-hidden="true">
            <div className="eta-breakdown-ml" style={{ width: `${mlPct}%` }} />
            <div className="eta-breakdown-fallback" style={{ width: `${totalPreds > 0 ? 100 - mlPct : 0}%` }} />
          </div>
        </div>
        <div className="card">
          <div className="stat-label">Completed Comparisons</div>
          <div className="stat-value">{computed.completedComparisons}</div>
          <p style={{ fontSize: '0.8rem', color: '#64748b', marginTop: '0.25rem' }}>
            Measured at DELIVERED status
          </p>
        </div>
        <div className="card">
          <div className="stat-label">Observed MAE</div>
          <div className="stat-value">
            {computed.mae != null ? `${computed.mae} min` : 'N/A'}
          </div>
          <p style={{ fontSize: '0.8rem', color: '#64748b', marginTop: '0.25rem' }}>
            Mean absolute delivery error
          </p>
        </div>
        <div className="card">
          <div className="stat-label">Avg Signed Error</div>
          <div className="stat-value">
            {computed.avgSignedError != null ? `${computed.avgSignedError} min` : 'N/A'}
          </div>
          <p style={{ fontSize: '0.8rem', color: '#64748b', marginTop: '0.25rem' }}>
            + over-predicted / - under-predicted
          </p>
        </div>
      </div>

      <div className="split-layout">
        <section className="card">
          <h3 style={{ fontSize: '1rem', marginBottom: '0.25rem' }}>
            Predicted vs. Actual Delivery Duration (Minutes)
          </h3>
          <p style={{ fontSize: '0.82rem', color: '#64748b', marginBottom: '1rem' }}>
            Predicted ETA saved at rider assignment vs. actual measured delivery duration.
          </p>

          {computed.points.length === 0 ? (
            <div className="empty-state">
              <h3>No completed ETA comparisons in this range</h3>
              <p>Assign a delivery partner and mark an order DELIVERED to visualize predicted vs. actual latency.</p>
            </div>
          ) : (
            <div style={{ width: '100%', height: 300 }}>
              <ResponsiveContainer>
                <BarChart data={computed.points} margin={{ top: 10, right: 20, left: 0, bottom: 5 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="order" tick={{ fontSize: 11 }} />
                  <YAxis unit="m" tick={{ fontSize: 12 }} />
                  <Tooltip content={<CustomComparisonTooltip />} />
                  <Legend />
                  <Bar dataKey="Predicted" name="Predicted ETA (m)" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="Actual" name="Actual Duration (m)" fill="#f97316" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </section>

        <section className="card">
          <h3 style={{ fontSize: '1rem', marginBottom: '0.25rem' }}>Prediction Source Split</h3>
          <p style={{ fontSize: '0.82rem', color: '#64748b', marginBottom: '1rem' }}>
            ML inference vs. rule-based fallback volume.
          </p>

          {totalPreds === 0 ? (
            <div className="empty-state">
              <h3>No ETA predictions yet</h3>
              <p>Predictions are generated when a delivery partner is assigned to an order.</p>
            </div>
          ) : (
            <div style={{ width: '100%', height: 300 }}>
              <ResponsiveContainer>
                <BarChart data={sourceChartData} margin={{ top: 10, right: 20, left: 0, bottom: 5 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="source" tick={{ fontSize: 12 }} />
                  <YAxis allowDecimals={false} tick={{ fontSize: 12 }} />
                  <Tooltip />
                  <Legend />
                  <Bar dataKey="count" name="Predictions" radius={[4, 4, 0, 0]}>
                    {sourceChartData.map((entry) => (
                      <Cell key={entry.source} fill={entry.fill} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
