import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Bus, Eye, EyeOff, Lock, Phone, ShieldCheck } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { getApiError } from '../lib/api';

export const LoginPage: React.FC = () => {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [identifier, setIdentifier] = useState('0988000001');
  const [password, setPassword] = useState('123456');
  const [showPass, setShowPass] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      await login(identifier.trim(), password);
      navigate('/', { replace: true });
    } catch (err) {
      setError(getApiError(err, 'Đăng nhập thất bại.'));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-gradient-to-br from-slate-950 via-slate-900 to-[#4a0612] p-4">
      <div className="w-full max-w-md overflow-hidden rounded-3xl border border-white/10 bg-white shadow-2xl">
        <div className="bg-gradient-to-r from-[#C8102E] to-[#9b0b23] px-8 py-8 text-white">
          <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-white/15 backdrop-blur-sm">
            <Bus className="h-6 w-6" />
          </div>
          <h1 className="text-2xl font-extrabold tracking-tight">TTV Express Admin</h1>
          <p className="mt-1 text-sm text-rose-100">Cổng quản trị & điều hành hệ thống xe khách</p>
        </div>

        <form onSubmit={handleSubmit} className="space-y-5 p-8">
          {error && (
            <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-xs font-semibold text-rose-700">
              {error}
            </div>
          )}

          <div>
            <label className="mb-1.5 block text-xs font-bold uppercase tracking-wide text-slate-600">
              Số điện thoại hoặc Email quản trị
            </label>
            <div className="relative">
              <Phone className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <input
                type="text"
                value={identifier}
                onChange={(e) => setIdentifier(e.target.value)}
                required
                placeholder="0988000001 hoặc admin@busapp.vn"
                className="w-full rounded-xl border border-slate-200 bg-slate-50 py-2.5 pl-10 pr-4 text-sm font-medium text-slate-900 outline-none transition focus:border-[#C8102E] focus:bg-white focus:ring-2 focus:ring-rose-100"
              />
            </div>
          </div>

          <div>
            <label className="mb-1.5 block text-xs font-bold uppercase tracking-wide text-slate-600">
              Mật khẩu
            </label>
            <div className="relative">
              <Lock className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <input
                type={showPass ? 'text' : 'password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                placeholder="Nhập mật khẩu"
                className="w-full rounded-xl border border-slate-200 bg-slate-50 py-2.5 pl-10 pr-10 text-sm font-medium text-slate-900 outline-none transition focus:border-[#C8102E] focus:bg-white focus:ring-2 focus:ring-rose-100"
              />
              <button
                type="button"
                onClick={() => setShowPass(!showPass)}
                className="absolute right-3 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600"
              >
                {showPass ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
              </button>
            </div>
          </div>

          <button
            type="submit"
            disabled={loading}
            className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#C8102E] py-3 text-sm font-bold text-white shadow-lg shadow-rose-900/20 transition hover:bg-[#a60c25] disabled:opacity-60"
          >
            <ShieldCheck className="h-4 w-4" />
            {loading ? 'Đang xác thực...' : 'Đăng nhập Quản trị'}
          </button>

          <div className="rounded-xl bg-slate-50 p-3.5 text-xs text-slate-500">
            <div className="font-semibold text-slate-700">Tài khoản Điều hành mặc định:</div>
            <div className="mt-1">SĐT: <code className="font-bold text-slate-800">0988000001</code> • Email: <code className="font-bold text-slate-800">admin@busapp.vn</code> • MK: <code className="font-bold text-slate-800">123456</code></div>
          </div>
        </form>
      </div>
    </div>
  );
};
