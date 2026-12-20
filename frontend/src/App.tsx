import React, { useCallback, useEffect, useState } from 'react';
import {
  Home,
  CreditCard,
  BookOpen,
  Activity,
  Code2,
  LogOut,
  RefreshCw,
  Shield,
  Plus,
} from 'lucide-react';
import { api, getStoredToken, setStoredToken } from './api/client';
import {
  EventPipelineStatus,
  LedgerOverview,
  MerchantBalance,
  Payment,
  PaymentSummaryMetrics,
  ReconciliationRun,
  UserProfile,
} from './types/payflow';
import { LoginView } from './components/LoginView';
import { OverviewTab } from './components/OverviewTab';
import { PaymentsTab } from './components/PaymentsTab';
import { LedgerTab } from './components/LedgerTab';
import { EventsAndReconTab } from './components/EventsAndReconTab';
import { CreatePaymentModal } from './components/CreatePaymentModal';
import { PaymentDetailDrawer } from './components/PaymentDetailDrawer';

type Tab = 'overview' | 'payments' | 'ledger' | 'events' | 'developers';

export function App() {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [booting, setBooting] = useState(true);
  const [tab, setTab] = useState<Tab>('overview');

  const [payments, setPayments] = useState<Payment[]>([]);
  const [metrics, setMetrics] = useState<PaymentSummaryMetrics | null>(null);
  const [balance, setBalance] = useState<MerchantBalance | null>(null);
  const [ledgerOverview, setLedgerOverview] = useState<LedgerOverview | null>(null);
  const [pipeline, setPipeline] = useState<EventPipelineStatus | null>(null);
  const [reconHistory, setReconHistory] = useState<ReconciliationRun[]>([]);

  const [selectedPaymentId, setSelectedPaymentId] = useState<string | null>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [syncing, setSyncing] = useState(false);

  const loadDashboardData = useCallback(async () => {
    setSyncing(true);
    try {
      const [pList, pMetrics, bal, ledger, events, recon] = await Promise.all([
        api.listPayments(),
        api.getPaymentMetrics(),
        api.getBalance('USD'),
        api.getLedgerOverview(),
        api.getEventPipeline(),
        api.getReconciliationHistory(),
      ]);
      setPayments(pList);
      setMetrics(pMetrics);
      setBalance(bal);
      setLedgerOverview(ledger);
      setPipeline(events);
      setReconHistory(recon);
    } catch {
      // Keep UI responsive on transient errors
    } finally {
      setSyncing(false);
    }
  }, []);

  useEffect(() => {
    const token = getStoredToken();
    if (!token) {
      setBooting(false);
      return;
    }
    api
      .me()
      .then((profile) => {
        setUser(profile);
      })
      .catch(() => {
        setStoredToken(null);
      })
      .finally(() => setBooting(false));
  }, []);

  useEffect(() => {
    if (user) {
      loadDashboardData();
    }
  }, [user, loadDashboardData]);

  const handleLogout = () => {
    setStoredToken(null);
    setUser(null);
    setSelectedPaymentId(null);
  };

  const handleReadBalance = async () => {
    const bal = await api.getBalance('USD');
    setBalance(bal);
  };

  const handleRefreshBalance = async () => {
    const bal = await api.refreshBalance('USD');
    setBalance(bal);
  };

  if (booting) {
    return (
      <div className="min-h-screen bg-[#F6F9FC] flex items-center justify-center text-sm text-[#697386]">
        Initializing PayFlow...
      </div>
    );
  }

  if (!user) {
    return <LoginView onAuthenticated={(u) => setUser(u)} />;
  }

  const navItems: Array<{ id: Tab; label: string; icon: React.ReactNode; badge?: number }> = [
    { id: 'overview', label: 'Home', icon: <Home className="w-4 h-4" /> },
    { id: 'payments', label: 'Payments', icon: <CreditCard className="w-4 h-4" />, badge: payments.length },
    { id: 'ledger', label: 'Balances & Ledger', icon: <BookOpen className="w-4 h-4" /> },
    {
      id: 'events',
      label: 'Kafka & Recon',
      icon: <Activity className="w-4 h-4" />,
      badge: pipeline && pipeline.dlqCount > 0 ? pipeline.dlqCount : undefined,
    },
    { id: 'developers', label: 'Developers', icon: <Code2 className="w-4 h-4" /> },
  ];

  return (
    <div className="min-h-screen bg-[#F6F9FC] flex flex-col lg:flex-row">
      {/* Stripe-inspired Left Sidebar */}
      <aside className="w-full lg:w-64 bg-[#F6F9FC] border-b lg:border-b-0 lg:border-r border-[#E3E8EE] flex flex-col justify-between shrink-0">
        <div>
          <div className="px-5 py-5 flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <div className="w-7 h-7 rounded-md bg-[#635BFF] flex items-center justify-center text-white font-bold text-sm shadow-xs">
                P
              </div>
              <span className="text-lg font-bold tracking-tight text-[#0A2540]">PayFlow</span>
            </div>
            <span className="text-[10px] font-mono-tabular uppercase px-1.5 py-0.5 rounded bg-[#E3F9EE] text-[#0E6245] font-semibold">
              LIVE
            </span>
          </div>

          <div className="px-3 mb-4">
            <div className="rounded-lg bg-white border border-[#E3E8EE] px-3 py-2.5">
              <div className="text-xs font-semibold text-[#0A2540] truncate">{user.fullName}</div>
              <div className="flex items-center justify-between mt-1">
                <span className="text-[11px] font-mono-tabular text-[#697386] truncate">
                  {user.merchantId || 'Platform Scope'}
                </span>
                <span className="inline-flex items-center gap-1 text-[10px] font-mono-tabular px-1.5 py-0.5 rounded bg-[#EEF2FF] text-[#4338CA] font-semibold">
                  <Shield className="w-2.5 h-2.5" />
                  {user.role}
                </span>
              </div>
            </div>
          </div>

          <nav className="px-3 space-y-1">
            {navItems.map((item) => {
              const active = tab === item.id;
              return (
                <button
                  key={item.id}
                  onClick={() => setTab(item.id)}
                  className={`w-full flex items-center justify-between px-3 py-2 rounded-lg text-sm font-medium transition cursor-pointer ${
                    active
                      ? 'bg-white text-[#635BFF] shadow-xs border border-[#E3E8EE]'
                      : 'text-[#425466] hover:bg-white/60 hover:text-[#0A2540]'
                  }`}
                >
                  <span className="flex items-center gap-2.5">
                    {item.icon}
                    {item.label}
                  </span>
                  {item.badge !== undefined && (
                    <span
                      className={`text-[11px] font-mono-tabular px-1.5 py-0.5 rounded-full ${
                        item.id === 'events'
                          ? 'bg-[#FCEEF2] text-[#CD3D64]'
                          : 'bg-[#F1F5F9] text-[#425466]'
                      }`}
                    >
                      {item.badge}
                    </span>
                  )}
                </button>
              );
            })}
          </nav>
        </div>

        <div className="p-3 border-t border-[#E3E8EE] hidden lg:block">
          <button
            onClick={handleLogout}
            className="w-full flex items-center gap-2 px-3 py-2 rounded-lg text-xs font-medium text-[#425466] hover:bg-white hover:text-[#CD3D64] transition cursor-pointer"
          >
            <LogOut className="w-3.5 h-3.5" />
            Sign out ({user.email})
          </button>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 flex flex-col min-w-0">
        <header className="h-14 bg-white/80 backdrop-blur border-b border-[#E3E8EE] px-6 flex items-center justify-between sticky top-0 z-30">
          <div className="text-xs text-[#697386] font-mono-tabular hidden sm:block">
            Java 21 • Spring Boot • PostgreSQL • Redis • Kafka • JWT RBAC
          </div>
          <div className="flex items-center gap-2.5 ml-auto">
            <button
              onClick={loadDashboardData}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#E3E8EE] bg-white hover:bg-[#F6F9FC] text-[#425466] text-xs font-medium px-3 py-1.5 cursor-pointer"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${syncing ? 'animate-spin text-[#635BFF]' : ''}`} />
              Sync
            </button>
            <button
              onClick={() => setCreateOpen(true)}
              className="inline-flex items-center gap-1 rounded-lg bg-[#635BFF] hover:bg-[#5851E8] text-white text-xs font-medium px-3 py-1.5 shadow-xs cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" /> New payment
            </button>
            <button
              onClick={handleLogout}
              className="lg:hidden p-1.5 rounded-lg border border-[#E3E8EE] text-[#425466]"
              title="Sign out"
            >
              <LogOut className="w-4 h-4" />
            </button>
          </div>
        </header>

        <main className="flex-1 p-6 lg:p-8 max-w-7xl w-full mx-auto">
          {tab === 'overview' && (
            <OverviewTab
              metrics={metrics}
              balance={balance}
              payments={payments}
              pipeline={pipeline}
              latestRecon={reconHistory[0] ?? null}
              onSelectPayment={(id) => setSelectedPaymentId(id)}
              onOpenCreate={() => setCreateOpen(true)}
              onRefreshBalance={handleRefreshBalance}
              onNavigate={(t) => setTab(t)}
            />
          )}

          {tab === 'payments' && (
            <PaymentsTab
              payments={payments}
              onSelectPayment={(id) => setSelectedPaymentId(id)}
              onOpenCreate={() => setCreateOpen(true)}
              onRefresh={loadDashboardData}
            />
          )}

          {tab === 'ledger' && (
            <LedgerTab
              balance={balance}
              overview={ledgerOverview}
              onReadBalance={handleReadBalance}
              onEvictAndRefreshBalance={handleRefreshBalance}
            />
          )}

          {tab === 'events' && (
            <EventsAndReconTab
              user={user}
              pipeline={pipeline}
              reconHistory={reconHistory}
              onRefreshAll={loadDashboardData}
            />
          )}

          {tab === 'developers' && (
            <div className="space-y-6">
              <div>
                <h1 className="text-2xl font-semibold tracking-tight text-[#0A2540]">Developers & API</h1>
                <p className="text-sm text-[#425466]">
                  Active JWT identity, RBAC permissions, and idempotent REST endpoints.
                </p>
              </div>

              <div className="stripe-card p-5 space-y-3">
                <div className="text-xs font-semibold uppercase tracking-wider text-[#697386]">
                  Active Session Identity (JWT)
                </div>
                <pre className="rounded-lg bg-[#0A2540] text-[#E2E8F0] p-4 text-xs font-mono-tabular overflow-x-auto">
                  {JSON.stringify(user, null, 2)}
                </pre>
              </div>

              <div className="stripe-card p-5 space-y-3">
                <div className="text-xs font-semibold uppercase tracking-wider text-[#697386]">
                  Core API Endpoints
                </div>
                <div className="space-y-2 text-xs font-mono-tabular">
                  {[
                    ['POST', '/api/v1/payments', 'Create payment intent (supports Idempotency-Key)'],
                    ['POST', '/api/v1/payments/{id}/authorize', 'CREATED → AUTHORIZED (rejects invalid state with 409)'],
                    ['POST', '/api/v1/payments/{id}/capture', 'AUTHORIZED → CAPTURED (publishes Kafka event)'],
                    ['POST', '/api/v1/payments/{id}/refund', 'CAPTURED → REFUNDED (reverses double-entry ledger)'],
                    ['GET', '/api/v1/ledger/balance', 'Redis-cached merchant balance (X-Balance-Cache: HIT|MISS)'],
                    ['POST', '/api/v1/ops/events/{id}/replay', 'ADMIN/OPERATOR: Replay failed event from Kafka DLQ'],
                    ['POST', '/api/v1/ops/reconciliation/run', 'ADMIN/OPERATOR: Execute off-path ledger reconciliation'],
                  ].map(([method, path, desc]) => (
                    <div
                      key={path}
                      className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 p-2.5 rounded-lg bg-[#F6F9FC] border border-[#E3E8EE]"
                    >
                      <div className="flex items-center gap-2">
                        <span className="px-2 py-0.5 rounded bg-[#EEF2FF] text-[#4338CA] font-semibold">
                          {method}
                        </span>
                        <span className="text-[#0A2540] font-semibold">{path}</span>
                      </div>
                      <span className="text-[#697386] font-sans">{desc}</span>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}
        </main>
      </div>

      <CreatePaymentModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onCreated={() => {
          loadDashboardData();
        }}
      />

      <PaymentDetailDrawer
        paymentId={selectedPaymentId}
        onClose={() => setSelectedPaymentId(null)}
        onUpdated={loadDashboardData}
      />
    </div>
  );
}

export default App;
