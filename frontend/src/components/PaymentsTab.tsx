import React, { useMemo, useState } from 'react';
import { Search, Plus, CreditCard, ChevronRight } from 'lucide-react';
import { Payment, PaymentStatus } from '../types/payflow';
import { PaymentStatusBadge } from './StatusBadge';
import { formatCurrency, formatDateTime, generateIdempotencyKey } from '../utils/format';
import { api, ApiRequestError } from '../api/client';

interface Props {
  payments: Payment[];
  onSelectPayment: (id: string) => void;
  onOpenCreate: () => void;
  onRefresh: () => void;
}

const FILTERS: Array<'ALL' | PaymentStatus> = ['ALL', 'CREATED', 'AUTHORIZED', 'CAPTURED', 'REFUNDED'];

export const PaymentsTab: React.FC<Props> = ({
  payments,
  onSelectPayment,
  onOpenCreate,
  onRefresh,
}) => {
  const [statusFilter, setStatusFilter] = useState<'ALL' | PaymentStatus>('ALL');
  const [search, setSearch] = useState('');
  const [busyId, setBusyId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return payments.filter((p) => {
      if (statusFilter !== 'ALL' && p.status !== statusFilter) return false;
      if (!q) return true;
      return (
        p.publicId.toLowerCase().includes(q) ||
        p.customerName.toLowerCase().includes(q) ||
        p.customerEmail.toLowerCase().includes(q) ||
        (p.idempotencyKey?.toLowerCase().includes(q) ?? false)
      );
    });
  }, [payments, statusFilter, search]);

  const handleQuickAction = async (
    e: React.MouseEvent,
    payment: Payment,
    action: 'authorize' | 'capture' | 'refund'
  ) => {
    e.stopPropagation();
    setActionError(null);
    setBusyId(payment.id);
    try {
      await api.transitionPayment(
        payment.id,
        action,
        `Quick ${action} from Payments table`,
        generateIdempotencyKey(action)
      );
      onRefresh();
    } catch (err) {
      setActionError(err instanceof ApiRequestError ? err.message : 'Action failed');
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight text-[#0A2540]">Payments</h1>
          <p className="text-sm text-[#425466]">
            Manage payment lifecycles (<span className="font-mono-tabular">CREATED → AUTHORIZED → CAPTURED → REFUNDED</span>).
          </p>
        </div>
        <button
          onClick={onOpenCreate}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[#635BFF] hover:bg-[#5851E8] text-white text-sm font-medium px-4 py-2 shadow-sm cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          Create payment
        </button>
      </div>

      {actionError && (
        <div className="rounded-lg bg-[#FCEEF2] border border-[#FBCFE8] px-4 py-2.5 text-xs text-[#CD3D64]">
          {actionError}
        </div>
      )}

      {/* Filters & Search */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div className="flex flex-wrap gap-1.5">
          {FILTERS.map((f) => (
            <button
              key={f}
              onClick={() => setStatusFilter(f)}
              className={`px-3 py-1.5 rounded-lg text-xs font-medium transition cursor-pointer ${
                statusFilter === f
                  ? 'bg-[#0A2540] text-white shadow-xs'
                  : 'bg-white border border-[#E3E8EE] text-[#425466] hover:bg-[#F6F9FC]'
              }`}
            >
              {f === 'ALL' ? 'All payments' : f}
            </button>
          ))}
        </div>

        <div className="relative w-full md:w-72">
          <Search className="w-4 h-4 text-[#8792A2] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search ID, customer, idempotency key..."
            className="w-full rounded-lg border border-[#E3E8EE] bg-white pl-9 pr-3 py-1.5 text-xs text-[#0A2540] focus:border-[#635BFF] focus:outline-none"
          />
        </div>
      </div>

      {/* Table */}
      <div className="stripe-card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-sm">
            <thead className="bg-[#F6F9FC] border-b border-[#E3E8EE] text-xs text-[#425466]">
              <tr>
                <th className="text-left py-3 px-5 font-medium">Amount</th>
                <th className="text-left py-3 px-4 font-medium">Status</th>
                <th className="text-left py-3 px-4 font-medium">Payment ID</th>
                <th className="text-left py-3 px-4 font-medium">Customer</th>
                <th className="text-left py-3 px-4 font-medium">Method</th>
                <th className="text-left py-3 px-4 font-medium">Created</th>
                <th className="text-right py-3 px-5 font-medium">Next Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E3E8EE]">
              {filtered.map((p) => (
                <tr
                  key={p.id}
                  onClick={() => onSelectPayment(p.id)}
                  className="hover:bg-[#F8FAFC] cursor-pointer transition-colors group"
                >
                  <td className="py-3.5 px-5 font-mono-tabular font-semibold text-[#0A2540]">
                    {formatCurrency(p.amountCents, p.currency)}
                  </td>
                  <td className="py-3.5 px-4">
                    <PaymentStatusBadge status={p.status} />
                  </td>
                  <td className="py-3.5 px-4 font-mono-tabular text-xs text-[#425466]">
                    {p.publicId}
                  </td>
                  <td className="py-3.5 px-4 text-xs">
                    <div className="font-medium text-[#0A2540]">{p.customerName}</div>
                    <div className="text-[#697386]">{p.customerEmail}</div>
                  </td>
                  <td className="py-3.5 px-4 text-xs text-[#425466]">
                    <span className="inline-flex items-center gap-1.5">
                      <CreditCard className="w-3.5 h-3.5 text-[#635BFF]" />
                      {p.paymentMethodBrand} •••• {p.paymentMethodLast4}
                    </span>
                  </td>
                  <td className="py-3.5 px-4 font-mono-tabular text-xs text-[#697386]">
                    {formatDateTime(p.createdAt)}
                  </td>
                  <td className="py-3.5 px-5 text-right">
                    <div className="inline-flex items-center gap-2">
                      {p.status === 'CREATED' && (
                        <button
                          disabled={busyId === p.id}
                          onClick={(e) => handleQuickAction(e, p, 'authorize')}
                          className="rounded-md bg-[#EEF2FF] hover:bg-[#E0E7FF] text-[#4338CA] text-xs font-medium px-2.5 py-1 cursor-pointer"
                        >
                          Authorize
                        </button>
                      )}
                      {p.status === 'AUTHORIZED' && (
                        <button
                          disabled={busyId === p.id}
                          onClick={(e) => handleQuickAction(e, p, 'capture')}
                          className="rounded-md bg-[#E3F9EE] hover:bg-[#D1FAE5] text-[#0E6245] text-xs font-medium px-2.5 py-1 cursor-pointer"
                        >
                          Capture
                        </button>
                      )}
                      {p.status === 'CAPTURED' && (
                        <button
                          disabled={busyId === p.id}
                          onClick={(e) => handleQuickAction(e, p, 'refund')}
                          className="rounded-md bg-[#F3E8FF] hover:bg-[#EDE9FE] text-[#6D28D9] text-xs font-medium px-2.5 py-1 cursor-pointer"
                        >
                          Refund
                        </button>
                      )}
                      <ChevronRight className="w-4 h-4 text-[#94A3B8] group-hover:text-[#0A2540]" />
                    </div>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr>
                  <td colSpan={7} className="py-10 text-center text-xs text-[#697386]">
                    No payments match your filter.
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
