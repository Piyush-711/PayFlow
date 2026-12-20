import React, { useState } from 'react';
import { X, KeyRound, CopyCheck, Sparkles, RefreshCw } from 'lucide-react';
import { api, ApiRequestError } from '../api/client';
import { Payment } from '../types/payflow';
import { generateIdempotencyKey } from '../utils/format';

interface Props {
  open: boolean;
  onClose: () => void;
  onCreated: (payment: Payment, replayed: boolean) => void;
}

export const CreatePaymentModal: React.FC<Props> = ({ open, onClose, onCreated }) => {
  const [customerName, setCustomerName] = useState('Maya Lin');
  const [customerEmail, setCustomerEmail] = useState('maya.lin@vertex.io');
  const [amountDollars, setAmountDollars] = useState('249.00');
  const [currency, setCurrency] = useState('USD');
  const [brand, setBrand] = useState('Visa');
  const [last4, setLast4] = useState('4242');
  const [description, setDescription] = useState('PayFlow Pro Subscription');
  const [idempotencyKey, setIdempotencyKey] = useState(() => generateIdempotencyKey('pay'));
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lastCreated, setLastCreated] = useState<{ payment: Payment; replayed: boolean } | null>(null);

  if (!open) return null;

  const submitPayment = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    setError(null);
    const parsedCents = Math.round(parseFloat(amountDollars) * 100);
    if (!Number.isFinite(parsedCents) || parsedCents < 50) {
      setError('Minimum payment amount is $0.50');
      return;
    }

    setLoading(true);
    try {
      const res = await api.createPayment(
        {
          customerName,
          customerEmail,
          amountCents: parsedCents,
          currency,
          paymentMethodBrand: brand,
          paymentMethodLast4: last4,
          description,
        },
        idempotencyKey || undefined
      );
      setLastCreated({ payment: res.payment, replayed: res.replayed });
      onCreated(res.payment, res.replayed);
    } catch (err) {
      setError(err instanceof ApiRequestError ? `${err.code}: ${err.message}` : 'Failed to create payment');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-[#0A2540]/40 backdrop-blur-[2px] p-4">
      <div className="stripe-card w-full max-w-lg shadow-xl overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        <div className="flex items-center justify-between px-6 py-4 border-b border-[#E3E8EE]">
          <div>
            <h2 className="text-base font-semibold text-[#0A2540]">Create payment intent</h2>
            <p className="text-xs text-[#697386]">
              Starts in <span className="font-mono-tabular font-medium">CREATED</span> with Redis idempotency protection
            </p>
          </div>
          <button
            onClick={onClose}
            className="p-1.5 rounded-lg text-[#697386] hover:text-[#0A2540] hover:bg-[#F6F9FC] cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={submitPayment} className="p-6 space-y-4">
          {error && (
            <div className="rounded-lg bg-[#FCEEF2] border border-[#FBCFE8] px-3.5 py-2.5 text-xs text-[#CD3D64]">
              {error}
            </div>
          )}

          {lastCreated && (
            <div
              className={`rounded-lg border px-3.5 py-2.5 text-xs flex items-center justify-between ${
                lastCreated.replayed
                  ? 'bg-[#EEF2FF] border-[#C7D2FE] text-[#4338CA]'
                  : 'bg-[#E3F9EE] border-[#A7F3D0] text-[#0E6245]'
              }`}
            >
              <div className="flex items-center gap-2">
                <CopyCheck className="w-4 h-4 shrink-0" />
                <span>
                  {lastCreated.replayed
                    ? `Idempotency HIT! Replayed cached response for ${lastCreated.payment.publicId} (no duplicate created).`
                    : `Created ${lastCreated.payment.publicId}. Click "Simulate Retry" to test Redis idempotency!`}
                </span>
              </div>
            </div>
          )}

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1">Customer name</label>
              <input
                type="text"
                required
                value={customerName}
                onChange={(e) => setCustomerName(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm focus:border-[#635BFF] focus:outline-none"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1">Customer email</label>
              <input
                type="email"
                required
                value={customerEmail}
                onChange={(e) => setCustomerEmail(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm focus:border-[#635BFF] focus:outline-none"
              />
            </div>
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div className="col-span-2">
              <label className="block text-xs font-medium text-[#425466] mb-1">Amount</label>
              <input
                type="number"
                step="0.01"
                min="0.50"
                required
                value={amountDollars}
                onChange={(e) => setAmountDollars(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm font-mono-tabular focus:border-[#635BFF] focus:outline-none"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1">Currency</label>
              <select
                value={currency}
                onChange={(e) => setCurrency(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm bg-white focus:border-[#635BFF] focus:outline-none"
              >
                <option value="USD">USD</option>
                <option value="EUR">EUR</option>
                <option value="GBP">GBP</option>
              </select>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1">Card brand</label>
              <select
                value={brand}
                onChange={(e) => setBrand(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm bg-white focus:border-[#635BFF] focus:outline-none"
              >
                <option value="Visa">Visa</option>
                <option value="Mastercard">Mastercard</option>
                <option value="Amex">Amex</option>
              </select>
            </div>
            <div>
              <label className="block text-xs font-medium text-[#425466] mb-1">Card last 4</label>
              <input
                type="text"
                maxLength={4}
                pattern="\d{4}"
                required
                value={last4}
                onChange={(e) => setLast4(e.target.value)}
                className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm font-mono-tabular focus:border-[#635BFF] focus:outline-none"
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-medium text-[#425466] mb-1">Description</label>
            <input
              type="text"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              className="w-full rounded-lg border border-[#E3E8EE] px-3 py-2 text-sm focus:border-[#635BFF] focus:outline-none"
            />
          </div>

          <div className="rounded-lg bg-[#F6F9FC] border border-[#E3E8EE] p-3">
            <div className="flex items-center justify-between mb-1.5">
              <label className="flex items-center gap-1.5 text-xs font-medium text-[#0A2540]">
                <KeyRound className="w-3.5 h-3.5 text-[#635BFF]" />
                Idempotency-Key Header
              </label>
              <button
                type="button"
                onClick={() => {
                  setIdempotencyKey(generateIdempotencyKey('pay'));
                  setLastCreated(null);
                }}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-[#635BFF] hover:underline cursor-pointer"
              >
                <RefreshCw className="w-3 h-3" /> New key
              </button>
            </div>
            <input
              type="text"
              value={idempotencyKey}
              onChange={(e) => setIdempotencyKey(e.target.value)}
              className="w-full rounded-md border border-[#E3E8EE] bg-white px-2.5 py-1.5 text-xs font-mono-tabular text-[#0A2540] focus:border-[#635BFF] focus:outline-none"
            />
          </div>

          <div className="flex items-center justify-end gap-2.5 pt-2">
            {lastCreated && (
              <button
                type="button"
                disabled={loading}
                onClick={() => submitPayment()}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#635BFF] text-[#635BFF] hover:bg-[#EEF2FF] px-3.5 py-2 text-xs font-medium transition cursor-pointer"
              >
                <Sparkles className="w-3.5 h-3.5" />
                Simulate Retry (Same Key)
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-[#E3E8EE] hover:bg-[#F6F9FC] text-[#425466] px-4 py-2 text-sm font-medium cursor-pointer"
            >
              Close
            </button>
            <button
              type="submit"
              disabled={loading}
              className="rounded-lg bg-[#635BFF] hover:bg-[#5851E8] disabled:opacity-60 text-white px-4 py-2 text-sm font-medium shadow-sm cursor-pointer"
            >
              {loading ? 'Processing...' : 'Create Payment'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
