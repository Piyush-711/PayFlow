import React from 'react';
import {
  ArrowUpRight,
  Zap,
  ShieldCheck,
  Database,
  Activity,
  CheckCircle2,
  AlertTriangle,
  RefreshCw,
} from 'lucide-react';
import {
  EventPipelineStatus,
  MerchantBalance,
  Payment,
  PaymentSummaryMetrics,
  ReconciliationRun,
} from '../types/payflow';
import { PaymentStatusBadge } from './StatusBadge';
import { formatCurrency, formatRelativeTime } from '../utils/format';

interface Props {
  metrics: PaymentSummaryMetrics | null;
  balance: MerchantBalance | null;
  payments: Payment[];
  pipeline: EventPipelineStatus | null;
  latestRecon: ReconciliationRun | null;
  onSelectPayment: (id: string) => void;
  onOpenCreate: () => void;
  onRefreshBalance: () => void;
  onNavigate: (tab: 'payments' | 'ledger' | 'events') => void;
}

export const OverviewTab: React.FC<Props> = ({
  metrics,
  balance,
  payments,
  pipeline,
  latestRecon,
  onSelectPayment,
  onOpenCreate,
  onRefreshBalance,
  onNavigate,
}) => {
  const buckets = [
    { label: 'Created', count: metrics?.createdCount ?? 0, color: '#94A3B8' },
    { label: 'Authorized', count: metrics?.authorizedCount ?? 0, color: '#635BFF' },
    { label: 'Captured', count: metrics?.capturedCount ?? 0, color: '#10B981' },
    { label: 'Refunded', count: metrics?.refundedCount ?? 0, color: '#8B5CF6' },
  ];
  const maxCount = Math.max(1, ...buckets.map((b) => b.count));

  return (
    <div className="space-y-6">
      {/* Header row */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-[#0A2540]">Home</h1>
          <p className="text-sm text-[#425466]">
            Real-time payment lifecycle, Redis-cached balances, and off-path ledger health.
          </p>
        </div>
        <button
          onClick={onOpenCreate}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[#635BFF] hover:bg-[#5851E8] text-white text-sm font-medium px-4 py-2 shadow-sm transition cursor-pointer"
        >
          + New payment
        </button>
      </div>

      {/* Stripe-style 4 KPI cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="stripe-card p-5">
          <div className="text-xs font-medium text-[#697386]">Gross captured volume</div>
          <div className="mt-2 text-2xl font-semibold font-mono-tabular text-[#0A2540]">
            {formatCurrency(metrics?.grossVolumeCents ?? 0)}
          </div>
          <div className="mt-2 flex items-center gap-1 text-xs text-[#0E6245]">
            <ArrowUpRight className="w-3.5 h-3.5" />
            <span>{metrics?.capturedCount ?? 0} settled payments</span>
          </div>
        </div>

        <div className="stripe-card p-5">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-[#697386]">Available balance</span>
            <span
              className={`text-[10px] font-mono-tabular px-1.5 py-0.5 rounded font-semibold ${
                balance?.cacheHit
                  ? 'bg-[#E3F9EE] text-[#0E6245]'
                  : 'bg-[#FEF3C7] text-[#92400E]'
              }`}
            >
              Redis {balance?.cacheHit ? 'HIT' : 'MISS'} • {balance?.lookupLatencyMs ?? 1}ms
            </span>
          </div>
          <div className="mt-2 text-2xl font-semibold font-mono-tabular text-[#0A2540]">
            {formatCurrency(balance?.availableBalanceCents ?? 0, balance?.currency)}
          </div>
          <div className="mt-2 flex items-center justify-between text-xs text-[#697386]">
            <span>Pending auth: {formatCurrency(balance?.pendingAuthorizationCents ?? 0)}</span>
            <button
              onClick={onRefreshBalance}
              title="Evict Redis cache & recompute"
              className="text-[#635BFF] hover:underline inline-flex items-center gap-1 cursor-pointer"
            >
              <RefreshCw className="w-3 h-3" /> Refresh
            </button>
          </div>
        </div>

        <div className="stripe-card p-5">
          <div className="text-xs font-medium text-[#697386]">Net volume (after refunds)</div>
          <div className="mt-2 text-2xl font-semibold font-mono-tabular text-[#0A2540]">
            {formatCurrency(metrics?.netVolumeCents ?? 0)}
          </div>
          <div className="mt-2 text-xs text-[#697386]">
            Refunded: <span className="font-mono-tabular">{formatCurrency(metrics?.refundedVolumeCents ?? 0)}</span>
          </div>
        </div>

        <div className="stripe-card p-5">
          <div className="text-xs font-medium text-[#697386]">Capture conversion</div>
          <div className="mt-2 text-2xl font-semibold font-mono-tabular text-[#0A2540]">
            {(metrics?.captureRatePercent ?? 0).toFixed(1)}%
          </div>
          <div className="mt-2 text-xs text-[#697386]">
            Across {metrics?.totalCount ?? 0} total payment intents
          </div>
        </div>
      </div>

      {/* Middle grid: Lifecycle distribution chart + Platform Infrastructure Health */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        <div className="stripe-card p-5 lg:col-span-2">
          <div className="flex items-center justify-between mb-5">
            <div>
              <h2 className="text-sm font-semibold text-[#0A2540]">Payment Lifecycle Distribution</h2>
              <p className="text-xs text-[#697386]">Strict state machine counts across active intents</p>
            </div>
            <button
              onClick={() => onNavigate('payments')}
              className="text-xs font-medium text-[#635BFF] hover:underline cursor-pointer"
            >
              View all payments →
            </button>
          </div>

          <div className="grid grid-cols-4 gap-4 items-end h-44 pt-4">
            {buckets.map((b) => {
              const heightPct = Math.max(12, Math.round((b.count / maxCount) * 100));
              return (
                <div key={b.label} className="flex flex-col items-center h-full justify-end">
                  <span className="text-xs font-mono-tabular font-semibold text-[#0A2540] mb-1.5">
                    {b.count}
                  </span>
                  <div className="w-full max-w-[72px] bg-[#F6F9FC] rounded-t-lg h-full flex items-end overflow-hidden border border-[#E3E8EE]">
                    <div
                      className="w-full rounded-t-md transition-all duration-500"
                      style={{ height: `${heightPct}%`, backgroundColor: b.color }}
                    />
                  </div>
                  <span className="text-xs font-medium text-[#425466] mt-2">{b.label}</span>
                </div>
              );
            })}
          </div>
        </div>

        <div className="stripe-card p-5 flex flex-col justify-between">
          <div>
            <h2 className="text-sm font-semibold text-[#0A2540] mb-3">Platform Infrastructure</h2>
            <div className="space-y-3 text-xs">
              <div className="flex items-center justify-between p-2.5 rounded-lg bg-[#F6F9FC] border border-[#E3E8EE]">
                <span className="flex items-center gap-2 font-medium text-[#0A2540]">
                  <Zap className="w-4 h-4 text-[#635BFF]" /> Redis Idempotency & Cache
                </span>
                <span className="text-[#0E6245] font-semibold">Active</span>
              </div>

              <div
                onClick={() => onNavigate('events')}
                className="flex items-center justify-between p-2.5 rounded-lg bg-[#F6F9FC] border border-[#E3E8EE] hover:border-[#635BFF]/40 cursor-pointer"
              >
                <span className="flex items-center gap-2 font-medium text-[#0A2540]">
                  <Activity className="w-4 h-4 text-[#635BFF]" /> Kafka Events & DLQ
                </span>
                {pipeline && pipeline.dlqCount > 0 ? (
                  <span className="text-[#CD3D64] font-semibold">{pipeline.dlqCount} in DLQ</span>
                ) : (
                  <span className="text-[#0E6245] font-semibold">
                    {pipeline?.processedCount ?? 0} processed
                  </span>
                )}
              </div>

              <div
                onClick={() => onNavigate('events')}
                className="flex items-center justify-between p-2.5 rounded-lg bg-[#F6F9FC] border border-[#E3E8EE] hover:border-[#635BFF]/40 cursor-pointer"
              >
                <span className="flex items-center gap-2 font-medium text-[#0A2540]">
                  <Database className="w-4 h-4 text-[#635BFF]" /> Ledger Reconciliation
                </span>
                {latestRecon?.status === 'DISCREPANCY_FOUND' ? (
                  <span className="inline-flex items-center gap-1 text-[#CD3D64] font-semibold">
                    <AlertTriangle className="w-3.5 h-3.5" /> {latestRecon.discrepancyCount} issue(s)
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 text-[#0E6245] font-semibold">
                    <CheckCircle2 className="w-3.5 h-3.5" /> Matched
                  </span>
                )}
              </div>

              <div className="flex items-center justify-between p-2.5 rounded-lg bg-[#F6F9FC] border border-[#E3E8EE]">
                <span className="flex items-center gap-2 font-medium text-[#0A2540]">
                  <ShieldCheck className="w-4 h-4 text-[#635BFF]" /> JWT + RBAC Guard
                </span>
                <span className="text-[#0E6245] font-semibold">Enforced</span>
              </div>
            </div>
          </div>
          <div className="mt-4 pt-3 border-t border-[#E3E8EE] text-[11px] text-[#697386]">
            Double-entry postings run off the synchronous payment path via Kafka consumers.
          </div>
        </div>
      </div>

      {/* Recent Payments */}
      <div className="stripe-card overflow-hidden">
        <div className="px-5 py-4 border-b border-[#E3E8EE] flex items-center justify-between">
          <h2 className="text-sm font-semibold text-[#0A2540]">Recent payments</h2>
          <button
            onClick={() => onNavigate('payments')}
            className="text-xs font-medium text-[#635BFF] hover:underline cursor-pointer"
          >
            Inspect all →
          </button>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="bg-[#F6F9FC] text-xs text-[#425466] border-b border-[#E3E8EE]">
              <tr>
                <th className="text-left py-2.5 px-5 font-medium">Amount</th>
                <th className="text-left py-2.5 px-4 font-medium">Status</th>
                <th className="text-left py-2.5 px-4 font-medium">Payment ID</th>
                <th className="text-left py-2.5 px-4 font-medium">Customer</th>
                <th className="text-right py-2.5 px-5 font-medium">Created</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E3E8EE]">
              {payments.slice(0, 6).map((p) => (
                <tr
                  key={p.id}
                  onClick={() => onSelectPayment(p.id)}
                  className="hover:bg-[#F8FAFC] cursor-pointer transition-colors"
                >
                  <td className="py-3 px-5 font-mono-tabular font-semibold text-[#0A2540]">
                    {formatCurrency(p.amountCents, p.currency)}
                  </td>
                  <td className="py-3 px-4">
                    <PaymentStatusBadge status={p.status} />
                  </td>
                  <td className="py-3 px-4 font-mono-tabular text-xs text-[#425466]">{p.publicId}</td>
                  <td className="py-3 px-4 text-xs text-[#0A2540]">
                    <div>{p.customerName}</div>
                    <div className="text-[#697386]">{p.customerEmail}</div>
                  </td>
                  <td className="py-3 px-5 text-right text-xs text-[#697386]">
                    {formatRelativeTime(p.createdAt)}
                  </td>
                </tr>
              ))}
              {payments.length === 0 && (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-xs text-[#697386]">
                    No payments yet. Click "+ New payment" to create your first payment intent.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
