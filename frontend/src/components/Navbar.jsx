import { NavLink } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';

export default function Navbar() {
  const { user, logout } = useAuth();

  return (
    <header className="topbar">
      <div className="topbar-left">
        <div className="brand">
          <span className="brand-badge">DX</span>
          <span>DispatchX</span>
        </div>

        {user?.role === 'CUSTOMER' && (
          <nav className="nav-links">
            <NavLink to="/customer" end className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              Stores &amp; Catalog
            </NavLink>
            <NavLink to="/customer/cart" className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              Cart &amp; Checkout
            </NavLink>
            <NavLink to="/customer/orders" className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              My Orders
            </NavLink>
          </nav>
        )}

        {user?.role === 'ADMIN' && (
          <nav className="nav-links">
            <NavLink to="/admin" className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              Control Tower
            </NavLink>
          </nav>
        )}

        {user?.role === 'DELIVERY_PARTNER' && (
          <nav className="nav-links">
            <NavLink to="/delivery" className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
              Partner Console
            </NavLink>
          </nav>
        )}
      </div>

      {user && (
        <div className="topbar-meta">
          <span>{user.fullName}</span>
          <span className="role-pill">{user.role}</span>
          <button type="button" className="btn btn-outline" onClick={logout}>
            Sign Out
          </button>
        </div>
      )}
    </header>
  );
}
