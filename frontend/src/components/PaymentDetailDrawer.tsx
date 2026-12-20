import React, { useEffect, useState } from 'react';
import {
  X,
  ArrowRight,
  ShieldAlert,
  CheckCircle2,
  BookOpen,
  CreditCard,
  Clock,
  AlertCircle,
} from 'lucide-react';
import { api, ApiRequestError } from '../api/client';
import { PaymentDetail, PaymentStatus } from '../types/payflow';
import { PaymentStatusBadge } from './StatusBadge';
import { formatCurrency, formatDateTime, generateIdempotencyKey } from '../utils/format';

interface Props {
  paymentId: string | null;
  onClose: () => void;
  onUpdated: () => void;
}

const LIFECYCLE_STEPS: PaymentStatus[] = ['CREATED', 'AUTHORIZED', 'CAPTURED', 'REFUNDED'];

export const PaymentDetailDrawer: React.FC<Props> = ({ paymentId, onClose, onUpdated }) => {
  const [detail, setDetail] = useState<PaymentDetail | null>(null);
  const [loading, setLoading] = useState(false);
  const [acting, setActing] = useState(false);
  const [feedback, setFeedback] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const loadDetail = async (id: string) => {
    setLoading(true);
    try {
      const res = await api.getPaymentDetail(id);
      setDetail(res);
    } catch (err) {
      setFeedback({
        type: 'error',
        text: err instanceof ApiRequestError ? err.message : 'Failed to load payment detail',
      });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (paymentId) {
      setFeedback(null);
      loadDetail(paymentId);
    } else {
      setDetail(null);
    }
  }, [paymentId]);

  if (!paymentId) return null;

  const triggerTransition = async (action: 'authorize' | 'capture' | 'refund') => {
    if (!detail) return;
    setActing(true);
    setFeedback(null);
    try {
      const key = generateIdempotencyKey(action);
      const res = await api.transitionPayment(detail.payment.id, action, `Dashboard ${action}`, key);
      setFeedback({
        type: 'success',
        text: `Payment transitioned to ${res.payment.status}. Event queued to Kafka.`,
      });
      await loadDetail(detail.payment.id);
      onUpdated();
    } catch (err) {
      if (err instanceof ApiRequestError) {
        setFeedback({ type: 'error', text: `${err.status} ${err.code}: ${err.message}` });
      } else {
        setFeedback({ type: 'error', text: 'Transition failed' });
      }
    } finally {
      setActing(false);
    }
  };

  const p = detail?.payment;

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-[#0A2540]/30 backdrop-blur-[1px]">
      <div className="w-full max-w-xl bg-white h-full shadow-2xl border-l border-[#E3E8EE] flex flex-col">
        <div className="flex items-center justify-between px-6 py-4 border-b border-[#E3E8EE]">
          <div>
            <div className="flex items-center gap-2.5">
              <span className="text-xs font-mono-tabular text-[#697386]">
                {p ? p.publicId : 'Loading...'}
              </span>
              {p && <PaymentStatusBadge status={p.status} />}
            </div>
            <h2 className="text-lg font-semibold text-[#0A2540] mt-0.5">
              {p ? formatCurrency(p.amountCents, p.currency) : 'Payment Details'}
            </h2>
          </div>
          <button
            onClick={onClose}
            className="p-2 rounded-lg text-[#697386] hover:text-[#0A2540] hover:bg-[#F6F9FC] cursor-pointer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-6 space-y-6">
          {loading && !detail ? (
            <div className="py-12 text-center text-sm text-[#697386]">Loading payment inspector...</div>
          ) : p ? (
            <>
              {feedback && (
                <div
                  className={`rounded-lg border px-4 py-3 text-xs flex items-start gap-2 ${
                    feedback.type === 'success'
                      ? 'bg-[#E3F9EE] border-[#A7F3D0] text-[#0E6245]'
                      : 'bg-[#FCEEF2] border-[#FBCFE8] text-[#CD3D64]'
                  }`}
                >
                  {feedback.type === 'success' ? (
                    <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
                  ) : (
                    <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" />
                  )}
                  <span>{feedback.text}</span>
                </div>
              )}

              {/* Strict Lifecycle Stepper & Actions */}
              <div className="rounded-xl border border-[#E3E8EE] bg-[#F6F9FC] p-4">
                <div className="text-xs font-semibold uppercase tracking-wider text-[#425466] mb-3">
                  Strict Payment Lifecycle
                </div>
                <div className="flex items-center justify-between gap-1 mb-4">
                  {LIFECYCLE_STEPS.map((step, idx) => {
                    const currentIdx = LIFECYCLE_STEPS.indexOf(p.status);
                    const reached = idx <= currentIdx;
                    return (
                      <React.Fragment key={step}>
                        <div
                          className={`flex-1 text-center py-1.5 px-2 rounded-md text-[11px] font-semibold border ${
                            step === p.status
                              ? 'bg-[#635BFF] text-white border-[#635BFF] shadow-xs'
                              : reached
                                ? 'bg-white text-[#0A2540] border-[#CBD5E1]'
                                : 'bg-[#F1F5F9] text-[#94A3B8] border-[#E2E8F0]'
                          }`}
                        >
                          {step}
                        </div>
                        {idx < LIFECYCLE_STEPS.length - 1 && (
                          <ArrowRight className="w-3.5 h-3.5 text-[#94A3B8] shrink-0" />
                        )}
                      </React.Fragment>
                    );
                  })}
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  {p.status === 'CREATED' && (
                    <button
                      disabled={acting}
                      onClick={() => triggerTransition('authorize')}
                      className="rounded-lg bg-[#635BFF] hover:bg-[#5851E8] text-white text-xs font-medium px-3.5 py-2 cursor-pointer"
                    >
                      Authorize Payment
                    </button>
                  )}
                  {p.status === 'AUTHORIZED' && (
                    <button
                      disabled={acting}
                      onClick={() => triggerTransition('capture')}
                      className="rounded-lg bg-[#0E6245] hover:bg-[#0B4F37] text-white text-xs font-medium px-3.5 py-2 cursor-pointer"
                    >
                      Capture Funds
                    </button>
                  )}
                  {p.status === 'CAPTURED' && (
                    <button
                      disabled={acting}
                      onClick={() => triggerTransition('refund')}
                      className="rounded-lg bg-[#6D28D9] hover:bg-[#5B21B6] text-white text-xs font-medium px-3.5 py-2 cursor-pointer"
                    >
                      Issue Refund
                    </button>
                  )}

                  {/* Interactive demo button to prove invalid transitions are rejected with 409 */}
                  {p.status !== 'CAPTURED' && (
                    <button
                      disabled={acting}
                      onClick={() => triggerTransition('refund')}
                      className="inline-flex items-center gap-1 rounded-lg border border-[#E3E8EE] bg-white hover:bg-[#FCEEF2] hover:border-[#FBCFE8] hover:text-[#CD3D64] text-[#425466] text-xs font-medium px-3 py-2 transition cursor-pointer"
                    >
                      <ShieldAlert className="w-3.5 h-3.5" />
                      Test Invalid Refund
                    </button>
                  )}
                  {p.status === 'CREATED' && (
                    <button
                      disabled={acting}
                      onClick={() => triggerTransition('capture')}
                      className="inline-flex items-center gap-1 rounded-lg border border-[#E3E8EE] bg-white hover:bg-[#FCEEF2] hover:border-[#FBCFE8] hover:text-[#CD3D64] text-[#425466] text-xs font-medium px-3 py-2 transition cursor-pointer"
                    >
                      <ShieldAlert className="w-3.5 h-3.5" />
                      Test Skip-Auth Capture
                    </button>
                  )}
                </div>
              </div>

              {/* Metadata Grid */}
              <div className="stripe-card p-4 grid grid-cols-2 gap-4 text-xs">
                <div>
                  <div className="text-[#697386]">Customer</div>
                  <div className="font-medium text-[#0A2540] mt-0.5">{p.customerName}</div>
                  <div className="text-[#425466]">{p.customerEmail}</div>
                </div>
                <div>
                  <div className="text-[#697386]">Payment Method</div>
                  <div className="font-medium text-[#0A2540] mt-0.5 flex items-center gap-1.5">
                    <CreditCard className="w-3.5 h-3.5 text-[#635BFF]" />
                    {p.paymentMethodBrand} •••• {p.paymentMethodLast4}
                  </div>
                  <div className="text-[#425466]">Merchant: {p.merchantId}</div>
                </div>
                <div>
                  <div className="text-[#697386]">Idempotency Key</div>
                  <div className="font-mono-tabular text-[#0A2540] mt-0.5 break-all">
                    {p.idempotencyKey || 'None'}
                  </div>
                </div>
                <div>
                  <div className="text-[#697386]">Description</div>
                  <div className="text-[#0A2540] mt-0.5">{p.description || '—'}</div>
                </div>
              </div>

              {/* State Transition Timeline */}
              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wider text-[#425466] mb-3 flex items-center gap-1.5">
                  <Clock className="w-3.5 h-3.5 text-[#635BFF]" />
                  Audit Timeline
                </h3>
                <div className="space-y-2.5">
                  {detail.transitions.map((t) => (
                    <div key={t.id} className="stripe-card px-3.5 py-2.5 flex items-center justify-between text-xs">
                      <div>
                        <div className="font-medium text-[#0A2540]">
                          {t.fromStatus ? `${t.fromStatus} → ${t.toStatus}` : t.toStatus}
                        </div>
                        <div className="text-[#697386] mt-0.5">
                          {t.reason} • <span className="font-mono-tabular">{t.actor}</span>
                        </div>
                      </div>
                      <span className="font-mono-tabular text-[#697386] text-[11px]">
                        {formatDateTime(t.createdAt)}
                      </span>
                    </div>
                  ))}
                </div>
              </div>

              {/* Double-Entry Ledger Entries */}
              <div>
                <h3 className="text-xs font-semibold uppercase tracking-wider text-[#425466] mb-3 flex items-center gap-1.5">
                  <BookOpen className="w-3.5 h-3.5 text-[#635BFF]" />
                  Double-Entry Ledger Postings
                </h3>
                {detail.ledgerEntries.length === 0 ? (
                  <div className="rounded-lg border border-dashed border-[#CBD5E1] p-4 text-center text-xs text-[#697386]">
                    No ledger entries posted yet (posted asynchronously via Kafka upon CAPTURE / REFUND).
                  </div>
                ) : (
                  <div className="stripe-card overflow-hidden">
                    <table className="w-full text-xs">
                      <thead className="bg-[#F6F9FC] border-b border-[#E3E8EE] text-[#425466]">
                        <tr>
                          <th className="text-left py-2 px-3 font-medium">Account</th>
                          <th className="text-left py-2 px-3 font-medium">Type</th>
                          <th className="text-right py-2 px-3 font-medium">Amount</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[#E3E8EE]">
                        {detail.ledgerEntries.map((entry) => (
                          <tr key={entry.id}>
                            <td className="py-2 px-3 font-mono-tabular text-[#0A2540]">{entry.accountCode}</td>
                            <td className="py-2 px-3">
                              <span
                                className={`px-1.5 py-0.5 rounded font-mono-tabular text-[11px] font-medium ${
                                  entry.entryType === 'CREDIT'
                                    ? 'bg-[#E3F9EE] text-[#0E6245]'
                                    : 'bg-[#EEF2FF] text-[#4338CA]'
                                }`}
                              >
                                {entry.entryType}
                              </span>
                            </td>
                            <td className="py-2 px-3 text-right font-mono-tabular font-medium text-[#0A2540]">
                              {formatCurrency(entry.amountCents, entry.currency)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </>
          ) : null}
        </div>
      </div>
    </div>
  );
};
