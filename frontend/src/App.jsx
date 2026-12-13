import { lazy, Suspense } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import LoginPage from './pages/LoginPage';

const CustomerDashboard = lazy(() => import('./pages/CustomerDashboard'));
const CartAndCheckoutPage = lazy(() => import('./pages/CartAndCheckoutPage'));
const OrderHistoryPage = lazy(() => import('./pages/OrderHistoryPage'));
const OrderDetailsPage = lazy(() => import('./pages/OrderDetailsPage'));
const AdminDashboard = lazy(() => import('./pages/AdminDashboard'));
const DeliveryDashboard = lazy(() => import('./pages/DeliveryDashboard'));

const ROLE_HOME = {
  CUSTOMER: '/customer',
  ADMIN: '/admin',
  DELIVERY_PARTNER: '/delivery'
};

function PageLoader() {
  return (
    <div className="app-shell">
      <main className="container">
        <div className="loading-state" role="status" aria-live="polite">
          <span className="spinner" aria-hidden="true" />
          <span>Loading workspace...</span>
        </div>
      </main>
    </div>
  );
}

function ProtectedRoute({ allowedRole, children }) {
  const { user } = useAuth();
  if (!user) {
    return <Navigate to="/login" replace />;
  }
  if (allowedRole && user.role !== allowedRole) {
    return <Navigate to={ROLE_HOME[user.role] || '/login'} replace />;
  }
  return children;
}

function RootRedirect() {
  const { user } = useAuth();
  if (!user) {
    return <Navigate to="/login" replace />;
  }
  return <Navigate to={ROLE_HOME[user.role] || '/login'} replace />;
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Suspense fallback={<PageLoader />}>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route
              path="/customer"
              element={
                <ProtectedRoute allowedRole="CUSTOMER">
                  <CustomerDashboard />
                </ProtectedRoute>
              }
            />
            <Route
              path="/customer/cart"
              element={
                <ProtectedRoute allowedRole="CUSTOMER">
                  <CartAndCheckoutPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/customer/orders"
              element={
                <ProtectedRoute allowedRole="CUSTOMER">
                  <OrderHistoryPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/customer/orders/:orderId"
              element={
                <ProtectedRoute allowedRole="CUSTOMER">
                  <OrderDetailsPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/admin"
              element={
                <ProtectedRoute allowedRole="ADMIN">
                  <AdminDashboard />
                </ProtectedRoute>
              }
            />
            <Route
              path="/delivery"
              element={
                <ProtectedRoute allowedRole="DELIVERY_PARTNER">
                  <DeliveryDashboard />
                </ProtectedRoute>
              }
            />
            <Route path="*" element={<RootRedirect />} />
          </Routes>
        </Suspense>
      </BrowserRouter>
    </AuthProvider>
  );
}
