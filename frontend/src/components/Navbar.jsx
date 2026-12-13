import { useAuth } from '../context/AuthContext';

export default function Navbar() {
  const { user, logout } = useAuth();

  return (
    <header className="topbar">
      <div className="brand">
        <span className="brand-badge">DX</span>
        <span>DispatchX</span>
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
