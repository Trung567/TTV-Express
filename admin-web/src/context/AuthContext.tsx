import React, { createContext, useContext, useState } from 'react';
import { api } from '../lib/api';
import type { User } from '../types';

interface AuthContextValue {
  user: User | null;
  token: string | null;
  login: (identifier: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [token, setToken] = useState<string | null>(() => localStorage.getItem('busapp_admin_token'));
  const [user, setUser] = useState<User | null>(() => {
    try {
      const raw = localStorage.getItem('busapp_admin_user');
      return raw ? JSON.parse(raw) : null;
    } catch {
      return null;
    }
  });

  const login = async (identifier: string, password: string) => {
    const res = await api.post('/auth/login', { identifier, password });
    const data = res.data?.data;
    if (!data?.token || !data?.user) {
      throw new Error('Phản hồi đăng nhập không hợp lệ.');
    }
    if (data.user.role !== 'DIEU_HANH') {
      throw new Error('Tài khoản này không có quyền Quản trị / Điều hành (DIEU_HANH).');
    }
    localStorage.setItem('busapp_admin_token', data.token);
    localStorage.setItem('busapp_admin_user', JSON.stringify(data.user));
    setToken(data.token);
    setUser(data.user);
  };

  const logout = () => {
    localStorage.removeItem('busapp_admin_token');
    localStorage.removeItem('busapp_admin_user');
    setToken(null);
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{ user, token, login, logout }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
};
