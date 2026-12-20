import React, { useState } from 'react';
import { ShieldCheck, ArrowRight, Lock, KeyRound, Sparkles } from 'lucide-react';
import { api, ApiRequestError, setStoredToken } from '../api/client';
import { UserProfile } from '../types/payflow';

interface Props {
  onAuthenticated: (user: UserProfile) => void;
}

const DEMO_ACCOUNTS = [
  {
    label: 'Admin (Platform)',
    email: 'admin@payflow.dev',
    role: 'ADMIN',
    desc: 'Full access: all merchants, DLQ replay & reconciliation',
  },
  {
    label: 'Merchant (Acme Corp)',
    email: 'merchant@acme.io',
    role: 'MERCHANT',
    desc: 'Scoped to merch_acme_01: payments & balance ledger',
  },
  {
    label: 'Operator (Risk & Ops)',
    email: 'ops@payflow.dev',
    role: 'OPERATOR',
    desc: 'Kafka DLQ operations & off-path reconciliation',
  },
];

export const LoginView: React.FC<Props> = ({ onAuthenticated }) => {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [email, setEmail] = useState('admin@payflow.dev');
  const [password, setPassword] = useState('Payflow@2026');
  const [fullName, setFullName] = useState('');
  const [merchantId, setMerchantId] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const auth =
        mode === 'login'
          ? await api.login(email, password)
          : await api.register(email, password, fullName, merchantId || undefined);
      setStoredToken(auth.token);
      onAuthenticated(auth.user);
    } catch (err) {
      if (err instanceof ApiRequestError) {
        setError(err.message);
      } else {
        setError('Unable to connect to PayFlow backend (ensure API is running on port 8080)');
      }
    } finally {
      setLoading(false);
    }
  };

  const quickLogin = async (demoEmail: string) => {
    setMode('login');
    setEmail(demoEmail);
    setPassword('Payflow@2026');
    setError(null);
    setLoading(true);
    try {
      const auth = await api.login(demoEmail, 'Payflow@2026');
      setStoredToken(auth.token);
      onAuthenticated(auth.user);
    } catch (err) {
      setError(err instanceof ApiRequestError ? err.message : 'Unable to reach backend API');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#F6F9FC] flex flex-col justify-center py-12 px-4 sm:px-6 lg:px-8 relative overflow-hidden">
      {/* Subtle Stripe-like diagonal mesh accent */}
      <div
        className="pointer-events-none absolute inset-x-0 top-0 h-72 opacity-50"
        style={{
          background:
            'radial-gradient(ellipse 70% 50% at 50% -10%, rgba(99, 91, 255, 0.16), transparent)',
        }}
      />

      <div className="relative sm:mx-auto sm:w-full sm:max-w-md">
        <div className="flex items-center justify-center gap-2.5 mb-6">
          <div className="w-9 h-9 rounded-lg bg-[#635BFF] flex items-center justify-center text-white font-bold text-lg shadow-sm">
            P
          </div>
          <span className="text-2xl font-bold tracking-tight text-[#0A2540]">PayFlow</span>
          <span className="text-[11px] font-semibold uppercase tracking-wider px-2 py-0.5 rounded bg-[#EEF2FF] text-[#635BFF]">
            Platform
          </span>
        </div>

        <div className="stripe-card p-8 shadow-sm">
          <div className="mb-6">
            <h1 className="text-xl font-semibold text-[#0A2540]">
              {mode === 'login' ? 'Sign in to your dashboard' : 'Create a merchant account'}
            </h1>
            <p className="text-sm text-[#425466] mt-1">
              JWT-secured payment orchestration, double-entry ledger & Kafka DLQ ops.
            </p>
          </div>

          {error && (
            <div className="mb-4 rounded-lg bg-[#FCEEF2] border border-[#FBCFE8] px-3.5 py-2.5 text-sm text-[#CD3D64]">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-4">
            {mode === 'register' && (
              <>
                <div>
                  <label className="block text-xs font-medium text-[#425466] mb-1.5">Full name</label>
                  <input
                    type="text"
                    required
                    value={fullName}
                    onChange={(e) => setFullName(e.target.value)}
                    placeholder="Alex Rivera"
                    className="w-full rounded-lg border border-[#E3E8EE] px-3.5 py-2 text-sm text-[#0A2540] focus:border-[#635BFF] focus:outline-none focus:ring-2 focus:ring-[#635BFF]/20"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-[#425466] mb-1.5">
                    Merchant ID <span className="text-[#8792A2]">(optional)</span>
                  </label>
                  <input
                    type="text"
                    value={merchantId}
                    onChange={(e) => setMerchantId(e.target.value)}
                    placeholder="merch_custom_01"
                    className="w-full rounded-lg border border-[#E3E8EE] px-3.5 py-2 text-sm font-mono-tabular text-[#0A2540] focus:border-[#635BFF] focus:outline-none focus:ring-2 focus:ring-[#635BFF]/20"
                  />
                </div>
              </>
            )}

            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1.5">Work email</label>
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3.5 py-2 text-sm text-[#0A2540] focus:border-[#635BFF] focus:outline-none focus:ring-2 focus:ring-[#635BFF]/20"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1.5">Password</label>
              <input
                type="password"
                required
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3.5 py-2 text-sm text-[#0A2540] focus:border-[#635BFF] focus:outline-none focus:ring-2 focus:ring-[#635BFF]/20"
              />
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full flex items-center justify-center gap-2 rounded-lg bg-[#635BFF] hover:bg-[#5851E8] disabled:opacity-60 text-white font-medium py-2.5 px-4 text-sm transition cursor-pointer shadow-sm"
            >
              <Lock className="w-4 h-4" />
              {loading ? 'Authenticating...' : mode === 'login' ? 'Sign in' : 'Create account'}
              <ArrowRight className="w-4 h-4" />
            </button>
          </form>

          <div className="mt-4 text-center">
            <button
              type="button"
              onClick={() => {
                setMode(mode === 'login' ? 'register' : 'login');
                setError(null);
              }}
              className="text-xs font-medium text-[#635BFF] hover:text-[#4B45C6] cursor-pointer"
            >
              {mode === 'login' ? 'Need a merchant account? Register' : 'Already have an account? Sign in'}
            </button>
          </div>

          <div className="mt-6 pt-5 border-t border-[#E3E8EE]">
            <div className="flex items-center gap-1.5 text-xs font-semibold text-[#425466] uppercase tracking-wider mb-3">
              <Sparkles className="w-3.5 h-3.5 text-[#635BFF]" />
              Quick RBAC Demo Sign-In
            </div>
            <div className="space-y-2">
              {DEMO_ACCOUNTS.map((acc) => (
                <button
                  key={acc.email}
                  type="button"
                  disabled={loading}
                  onClick={() => quickLogin(acc.email)}
                  className="w-full text-left rounded-lg border border-[#E3E8EE] hover:border-[#635BFF]/50 hover:bg-[#F8FAFC] p-2.5 transition cursor-pointer group"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold text-[#0A2540] group-hover:text-[#635BFF]">
                      {acc.label}
                    </span>
                    <span className="text-[10px] font-mono-tabular px-1.5 py-0.5 rounded bg-[#F1F5F9] text-[#425466]">
                      ROLE_{acc.role}
                    </span>
                  </div>
                  <div className="text-[11px] text-[#697386] mt-0.5">{acc.desc}</div>
                </button>
              ))}
            </div>
          </div>
        </div>

        <div className="mt-5 flex items-center justify-center gap-4 text-xs text-[#697386]">
          <span className="inline-flex items-center gap-1">
            <ShieldCheck className="w-3.5 h-3.5 text-[#0E6245]" /> JWT + RBAC
          </span>
          <span className="inline-flex items-center gap-1">
            <KeyRound className="w-3.5 h-3.5 text-[#635BFF]" /> Redis Idempotency
          </span>
        </div>
      </div>
    </div>
  );
};
