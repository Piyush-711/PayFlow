import React from 'react';
import { BookOpen, CheckCircle2, RefreshCw, Zap, AlertTriangle } from 'lucide-react';
import { LedgerOverview, MerchantBalance } from '../types/payflow';
import { formatCurrency, formatDateTime } from '../utils/format';

interface Props {
  balance: MerchantBalance | null;
  overview: LedgerOverview | null;
  onReadBalance: () => void;
  onEvictAndRefreshBalance: () => void;
}

export const LedgerTab: React.FC<Props> = ({
  balance,
  overview,
  onReadBalance,
  onEvictAndRefreshBalance,
}) => {
  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-[#0A2540]">
            Balances & Double-Entry Ledger
          </h1>
          <p className="text-sm text-[#425466]">
            Immutable double-entry journals (<span className="font-mono-tabular">DEBIT == CREDIT</span>) with Redis-cached balance reads.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={onReadBalance}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#E3E8EE] bg-white hover:bg-[#F6F9FC] text-[#0A2540] text-xs font-medium px-3 py-2 cursor-pointer"
          >
            <Zap className="w-3.5 h-3.5 text-[#635BFF]" />
            Read Balance (Redis)
          </button>
          <button
            onClick={onEvictAndRefreshBalance}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#635BFF] hover:bg-[#5851E8] text-white text-xs font-medium px-3 py-2 cursor-pointer"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            Evict Cache & Recompute
          </button>
        </div>
      </div>

      {/* Balance & Redis Cache Telemetry */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
        <div className="stripe-card p-5 lg:col-span-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-[#697386]">
              Merchant Available Balance ({balance?.merchantId ?? 'ALL'})
            </span>
            <span
              className={`inline-flex items-center gap-1.5 text-xs font-mono-tabular px-2.5 py-0.5 rounded-full font-semibold ${
                balance?.cacheHit
                  ? 'bg-[#E3F9EE] text-[#0E6245]'
                  : 'bg-[#FEF3C7] text-[#92400E]'
              }`}
            >
              <Zap className="w-3 h-3" />
              {balance?.cacheHit ? 'CACHE HIT' : 'CACHE MISS'} • {balance?.lookupLatencyMs ?? 0}ms
            </span>
          </div>

          <div className="mt-3 text-3xl font-bold font-mono-tabular text-[#0A2540]">
            {formatCurrency(balance?.availableBalanceCents ?? 0, balance?.currency)}
          </div>

          <div className="mt-4 pt-4 border-t border-[#E3E8EE] grid grid-cols-3 gap-4 text-xs">
            <div>
              <div className="text-[#697386]">Pending Auth</div>
              <div className="font-mono-tabular font-semibold text-[#0A2540] mt-0.5">
                {formatCurrency(balance?.pendingAuthorizationCents ?? 0)}
              </div>
            </div>
            <div>
              <div className="text-[#697386]">Total Captured</div>
              <div className="font-mono-tabular font-semibold text-[#0A2540] mt-0.5">
                {formatCurrency(balance?.totalCapturedCents ?? 0)}
              </div>
            </div>
            <div>
              <div className="text-[#697386]">Total Refunded</div>
              <div className="font-mono-tabular font-semibold text-[#0A2540] mt-0.5">
                {formatCurrency(balance?.totalRefundedCents ?? 0)}
              </div>
            </div>
          </div>
        </div>

        <div className="stripe-card p-5 flex flex-col justify-between">
          <div>
            <div className="flex items-center justify-between mb-2">
              <span className="text-xs font-semibold uppercase tracking-wider text-[#697386]">
                Ledger Invariant
              </span>
              {overview?.balanced ? (
                <span className="inline-flex items-center gap-1 text-xs font-semibold text-[#0E6245]">
                  <CheckCircle2 className="w-4 h-4" /> Balanced
                </span>
              ) : (
                <span className="inline-flex items-center gap-1 text-xs font-semibold text-[#CD3D64]">
                  <AlertTriangle className="w-4 h-4" /> Imbalance
                </span>
              )}
            </div>

            <div className="space-y-2.5 mt-4 text-xs">
              <div className="flex justify-between">
                <span className="text-[#697386]">Sum of Debits</span>
                <span className="font-mono-tabular font-semibold text-[#0A2540]">
                  {formatCurrency(overview?.totalDebitsCents ?? 0)}
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-[#697386]">Sum of Credits</span>
                <span className="font-mono-tabular font-semibold text-[#0A2540]">
                  {formatCurrency(overview?.totalCreditsCents ?? 0)}
                </span>
              </div>
            </div>
          </div>

          <div className="mt-4 pt-3 border-t border-[#E3E8EE] text-[11px] text-[#697386]">
            Every CAPTURE and REFUND creates equal debit & credit entries atomically.
          </div>
        </div>
      </div>

      {/* Ledger Accounts */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
        {(overview?.accounts ?? []).map((acc) => (
          <div key={acc.id} className="stripe-card p-4">
            <div className="flex items-center justify-between">
              <span className="text-[11px] font-semibold uppercase tracking-wider px-2 py-0.5 rounded bg-[#F1F5F9] text-[#425466]">
                {acc.accountType}
              </span>
              <span className="text-xs font-mono-tabular text-[#697386]">{acc.currency}</span>
            </div>
            <div className="mt-2 font-mono-tabular text-xs font-semibold text-[#0A2540] break-all">
              {acc.code}
            </div>
            <div className="mt-2 text-lg font-bold font-mono-tabular text-[#0A2540]">
              {formatCurrency(acc.netBalanceCents, acc.currency)}
            </div>
          </div>
        ))}
      </div>

      {/* Recent Double-Entry Journals */}
      <div className="stripe-card overflow-hidden">
        <div className="px-5 py-4 border-b border-[#E3E8EE] flex items-center gap-2">
          <BookOpen className="w-4 h-4 text-[#635BFF]" />
          <h2 className="text-sm font-semibold text-[#0A2540]">Double-Entry Journals</h2>
        </div>

        <div className="divide-y divide-[#E3E8EE]">
          {(overview?.recentJournals ?? []).map((journal) => (
            <div key={journal.id} className="p-5">
              <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-1 mb-3">
                <div className="flex items-center gap-2">
                  <span
                    className={`px-2 py-0.5 rounded text-[11px] font-mono-tabular font-semibold ${
                      journal.eventType === 'CAPTURE'
                        ? 'bg-[#E3F9EE] text-[#0E6245]'
                        : 'bg-[#F3E8FF] text-[#6D28D9]'
                    }`}
                  >
                    {journal.eventType}
                  </span>
                  <span className="text-sm font-medium text-[#0A2540]">{journal.description}</span>
                </div>
                <span className="text-xs font-mono-tabular text-[#697386]">
                  {formatDateTime(journal.createdAt)}
                </span>
              </div>

              <div className="rounded-lg border border-[#E3E8EE] overflow-hidden">
                <table className="w-full text-xs">
                  <thead className="bg-[#F6F9FC] text-[#425466]">
                    <tr>
                      <th className="text-left py-2 px-3 font-medium">Account Code</th>
                      <th className="text-left py-2 px-3 font-medium">Entry</th>
                      <th className="text-right py-2 px-3 font-medium">Amount</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#E3E8EE]">
                    {journal.entries.map((e) => (
                      <tr key={e.id}>
                        <td className="py-2 px-3 font-mono-tabular text-[#0A2540]">{e.accountCode}</td>
                        <td className="py-2 px-3">
                          <span
                            className={`px-1.5 py-0.5 rounded font-mono-tabular text-[11px] font-semibold ${
                              e.entryType === 'CREDIT'
                                ? 'bg-[#E3F9EE] text-[#0E6245]'
                                : 'bg-[#EEF2FF] text-[#4338CA]'
                            }`}
                          >
                            {e.entryType}
                          </span>
                        </td>
                        <td className="py-2 px-3 text-right font-mono-tabular font-medium text-[#0A2540]">
                          {formatCurrency(e.amountCents, e.currency)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          ))}
          {(overview?.recentJournals ?? []).length === 0 && (
            <div className="py-10 text-center text-xs text-[#697386]">
              No double-entry journals recorded yet.
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
