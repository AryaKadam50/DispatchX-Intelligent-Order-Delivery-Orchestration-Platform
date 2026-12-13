import { createContext, useContext, useState } from 'react';
import apiClient from '../api/client';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(() => {
    const raw = localStorage.getItem('dispatchx_user');
    return raw ? JSON.parse(raw) : null;
  });

  const persistAuth = (authData) => {
    localStorage.setItem('dispatchx_token', authData.accessToken);
    localStorage.setItem('dispatchx_user', JSON.stringify(authData.user));
    setUser(authData.user);
    return authData.user;
  };

  const login = async (email, password) => {
    const res = await apiClient.post('/auth/login', { email, password });
    return persistAuth(res.data.data);
  };

  const register = async (payload) => {
    const res = await apiClient.post('/auth/register', payload);
    return persistAuth(res.data.data);
  };

  const logout = () => {
    localStorage.removeItem('dispatchx_token');
    localStorage.removeItem('dispatchx_user');
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{ user, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
