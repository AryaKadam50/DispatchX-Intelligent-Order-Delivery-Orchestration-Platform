import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';

const ROLE_HOME = {
  CUSTOMER: '/customer',
  ADMIN: '/admin',
  DELIVERY_PARTNER: '/delivery'
};

export default function LoginPage() {
  const [mode, setMode] = useState('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fullName, setFullName] = useState('');
  const [phone, setPhone] = useState('');
  const [zone, setZone] = useState('Bandra');
  const [defaultAddress, setDefaultAddress] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const { login, register } = useAuth();
  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const user =
        mode === 'login'
          ? await login(email, password)
          : await register({
              email,
              password,
              fullName,
              phone,
              zone,
              defaultAddress
            });
      navigate(ROLE_HOME[user.role] || '/customer', { replace: true });
    } catch (err) {
      const apiMsg = err.response?.data?.message || 'Authentication failed';
      setError(apiMsg);
    } finally {
      setLoading(false);
    }
  };

  const fillDemo = (demoEmail) => {
    setMode('login');
    setEmail(demoEmail);
    setPassword('DispatchX@123');
    setError('');
  };

  return (
    <div className="auth-wrapper">
      <section className="auth-hero">
        <div>
          <div className="brand">
            <span className="brand-badge">DX</span>
            <span>DispatchX Platform</span>
          </div>
          <h1>Real-Time Quick-Commerce Orchestration.</h1>
          <p>
            Sub-20 minute dark-store fulfillment with transactional inventory locking,
            event-driven dispatch, ML-predicted ETAs, and an AI Operations Assistant.
          </p>
        </div>
        <div className="mono" style={{ fontSize: '0.8rem', color: '#94a3b8' }}>
          Java 21 &bull; Spring Boot 3 &bull; PostgreSQL 17 &bull; FastAPI ML &bull; Spring AI
        </div>
      </section>

      <section className="auth-panel">
        <div className="auth-card">
          <div className="tabs" role="tablist" aria-label="Authentication mode">
            <button
              type="button"
              role="tab"
              aria-selected={mode === 'login'}
              className={`tab-btn ${mode === 'login' ? 'active' : ''}`}
              onClick={() => {
                setMode('login');
                setError('');
              }}
            >
              Sign In
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={mode === 'register'}
              className={`tab-btn ${mode === 'register' ? 'active' : ''}`}
              onClick={() => {
                setMode('register');
                setError('');
              }}
            >
              Customer Sign Up
            </button>
          </div>

          {error && (
            <div className="alert-error" role="alert">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit}>
            {mode === 'register' && (
              <>
                <div className="form-group">
                  <label htmlFor="fullName">Full Name</label>
                  <input
                    id="fullName"
                    type="text"
                    required
                    value={fullName}
                    onChange={(e) => setFullName(e.target.value)}
                    placeholder="Priya Sharma"
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="phone">Phone</label>
                  <input
                    id="phone"
                    type="text"
                    required
                    value={phone}
                    onChange={(e) => setPhone(e.target.value)}
                    placeholder="+919820000002"
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="zone">Zone</label>
                  <input
                    id="zone"
                    type="text"
                    value={zone}
                    onChange={(e) => setZone(e.target.value)}
                    placeholder="Bandra"
                  />
                </div>
                <div className="form-group">
                  <label htmlFor="address">Delivery Address</label>
                  <input
                    id="address"
                    type="text"
                    value={defaultAddress}
                    onChange={(e) => setDefaultAddress(e.target.value)}
                    placeholder="14 Pali Hill Road, Bandra West"
                  />
                </div>
              </>
            )}

            <div className="form-group">
              <label htmlFor="email">Email</label>
              <input
                id="email"
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="you@dispatchx.io"
              />
            </div>

            <div className="form-group">
              <label htmlFor="password">Password</label>
              <input
                id="password"
                type="password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
              />
            </div>

            <button type="submit" className="btn btn-primary" style={{ width: '100%' }} disabled={loading}>
              {loading ? 'Authenticating...' : mode === 'login' ? 'Sign In' : 'Create Account'}
            </button>
          </form>

          <div className="demo-box">
            <div className="demo-box-title">Demo Accounts (Password: DispatchX@123)</div>
            <div className="demo-actions">
              <button type="button" className="btn-chip" onClick={() => fillDemo('customer@dispatchx.io')}>
                Customer
              </button>
              <button type="button" className="btn-chip" onClick={() => fillDemo('admin@dispatchx.io')}>
                Admin
              </button>
              <button type="button" className="btn-chip" onClick={() => fillDemo('rider1@dispatchx.io')}>
                Delivery Partner
              </button>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
}
