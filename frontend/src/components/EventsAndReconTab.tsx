import React, { useState } from 'react';
import {
  Activity,
  RotateCcw,
  AlertOctagon,
  Play,
  CheckCircle2,
  AlertTriangle,
  ShieldCheck,
} from 'lucide-react';
import { api, ApiRequestError } from '../api/client';
import { EventPipelineStatus, ReconciliationRun, UserProfile } from '../types/payflow';
import { KafkaStatusBadge } from './StatusBadge';
import { formatCurrency, formatDateTime } from '../utils/format';

interface Props {
  user: UserProfile;
  pipeline: EventPipelineStatus | null;
  reconHistory: ReconciliationRun[];
  onRefreshAll: () => void;
}

export const EventsAndReconTab: React.FC<Props> = ({
  user,
  pipeline,
  reconHistory,
  onRefreshAll,
}) => {
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ type: 'success' | 'error'; text: string } | null>(null);
  const isOps = user.role === 'ADMIN' || user.role === 'OPERATOR';

  const toggleSimulation = async () => {
    if (!pipeline) return;
    setBusy(true);
    setNotice(null);
    try {
      const next = !pipeline.simulateFailureEnabled;
      await api.setFailureSimulation(next);
      setNotice({
        type: 'success',
        text: next
          ? 'Downstream failure simulation ENABLED. New Kafka events will retry 3x and route to DLQ without blocking payments.'
          : 'Downstream failure simulation DISABLED. You can now replay DLQ events.',
      });
      onRefreshAll();
    } catch (err) {
      setNotice({
        type: 'error',
        text: err instanceof ApiRequestError ? `${err.status}: ${err.message}` : 'Failed to toggle simulation',
      });
    } finally {
      setBusy(false);
    }
  };

  const handleReplay = async (logId: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await api.replayDlqEvent(logId);
      setNotice({
        type: 'success',
        text: 'DLQ event replayed to payflow.payment.events!',
      });
      setTimeout(onRefreshAll, 600);
    } catch (err) {
      setNotice({
        type: 'error',
        text: err instanceof ApiRequestError ? `${err.status}: ${err.message}` : 'Replay failed',
      });
    } finally {
      setBusy(false);
    }
  };

  const handleRunRecon = async () => {
    setBusy(true);
    setNotice(null);
    try {
      const run = await api.runReconciliation();
      setNotice({
        type: run.status === 'MATCHED' ? 'success' : 'error',
        text:
          run.status === 'MATCHED'
            ? `Reconciliation MATCHED across ${run.totalPaymentsChecked} payments.`
            : `Reconciliation detected ${run.discrepancyCount} discrepancy(ies)!`,
      });
      onRefreshAll();
    } catch (err) {
      setNotice({
        type: 'error',
        text: err instanceof ApiRequestError ? `${err.status}: ${err.message}` : 'Reconciliation failed',
      });
    } finally {
      setBusy(false);
    }
  };

  const latestRun = reconHistory[0] ?? null;

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight text-[#0A2540]">
          Kafka Events, DLQ & Off-Path Reconciliation
        </h1>
        <p className="text-sm text-[#425466]">
          Decoupled event pipeline with automatic retries, dead-letter queue recovery, and asynchronous ledger reconciliation.
        </p>
      </div>

      {notice && (
        <div
          className={`rounded-lg border px-4 py-3 text-xs ${
            notice.type === 'success'
              ? 'bg-[#E3F9EE] border-[#A7F3D0] text-[#0E6245]'
              : 'bg-[#FCEEF2] border-[#FBCFE8] text-[#CD3D64]'
          }`}
        >
          {notice.text}
        </div>
      )}

      {/* Reconciliation Section */}
      <div className="stripe-card p-5 space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
          <div>
            <h2 className="text-base font-semibold text-[#0A2540] flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-[#635BFF]" />
              Off-Path Ledger Reconciliation
            </h2>
            <p className="text-xs text-[#697386]">
              Compares captured/refunded payments in PostgreSQL against double-entry ledger totals.
            </p>
          </div>
          <button
            disabled={busy}
            onClick={handleRunRecon}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#635BFF] hover:bg-[#5851E8] disabled:opacity-60 text-white text-xs font-medium px-3.5 py-2 cursor-pointer"
          >
            <Play className="w-3.5 h-3.5" />
            Run Reconciliation {!isOps && '(Admin/Ops)'}
          </button>
        </div>

        {latestRun && (
          <div className="rounded-lg bg-[#F6F9FC] border border-[#E3E8EE] p-4">
            <div className="flex flex-wrap items-center justify-between gap-2 mb-3">
              <div className="flex items-center gap-2">
                {latestRun.status === 'MATCHED' ? (
                  <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-[#E3F9EE] text-[#0E6245]">
                    <CheckCircle2 className="w-3.5 h-3.5" /> MATCHED
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-[#FCEEF2] text-[#CD3D64]">
                    <AlertTriangle className="w-3.5 h-3.5" /> DISCREPANCY FOUND ({latestRun.discrepancyCount})
                  </span>
                )}
                <span className="text-xs text-[#697386]">
                  Triggered by <span className="font-mono-tabular">{latestRun.triggeredBy}</span> •{' '}
                  {formatDateTime(latestRun.runAt)}
                </span>
              </div>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs">
              <div className="bg-white rounded-md border border-[#E3E8EE] p-2.5">
                <div className="text-[#697386]">Payments Checked</div>
                <div className="font-mono-tabular font-semibold text-sm text-[#0A2540] mt-0.5">
                  {latestRun.totalPaymentsChecked} ({latestRun.matchedCount} matched)
                </div>
              </div>
              <div className="bg-white rounded-md border border-[#E3E8EE] p-2.5">
                <div className="text-[#697386]">Total Captured</div>
                <div className="font-mono-tabular font-semibold text-sm text-[#0A2540] mt-0.5">
                  {formatCurrency(latestRun.totalCapturedCents)}
                </div>
              </div>
              <div className="bg-white rounded-md border border-[#E3E8EE] p-2.5">
                <div className="text-[#697386]">Total Refunded</div>
                <div className="font-mono-tabular font-semibold text-sm text-[#0A2540] mt-0.5">
                  {formatCurrency(latestRun.totalRefundedCents)}
                </div>
              </div>
              <div className="bg-white rounded-md border border-[#E3E8EE] p-2.5">
                <div className="text-[#697386]">Ledger Net Liability</div>
                <div className="font-mono-tabular font-semibold text-sm text-[#0A2540] mt-0.5">
                  {formatCurrency(latestRun.ledgerNetMerchantCents)}
                </div>
              </div>
            </div>

            {latestRun.discrepancies.length > 0 && (
              <div className="mt-3 space-y-2">
                {latestRun.discrepancies.map((d) => (
                  <div
                    key={d.id}
                    className="rounded-md bg-[#FCEEF2] border border-[#FBCFE8] px-3 py-2 text-xs text-[#CD3D64]"
                  >
                    <span className="font-mono-tabular font-semibold">{d.issueType}:</span> {d.details}
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      {/* Kafka Pipeline & DLQ Section */}
      <div className="stripe-card overflow-hidden">
        <div className="px-5 py-4 border-b border-[#E3E8EE] flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
          <div>
            <h2 className="text-base font-semibold text-[#0A2540] flex items-center gap-2">
              <Activity className="w-4 h-4 text-[#635BFF]" />
              Kafka Payment Event Stream & Dead-Letter Queue
            </h2>
            <p className="text-xs text-[#697386]">
              Processed: {pipeline?.processedCount ?? 0} • Retrying: {pipeline?.retryingCount ?? 0} • DLQ:{' '}
              {pipeline?.dlqCount ?? 0}
            </p>
          </div>

          <button
            disabled={busy}
            onClick={toggleSimulation}
            className={`inline-flex items-center gap-1.5 rounded-lg border text-xs font-medium px-3 py-2 cursor-pointer transition ${
              pipeline?.simulateFailureEnabled
                ? 'bg-[#FCEEF2] border-[#FBCFE8] text-[#CD3D64]'
                : 'bg-white border-[#E3E8EE] text-[#425466] hover:bg-[#F6F9FC]'
            }`}
          >
            <AlertOctagon className="w-3.5 h-3.5" />
            {pipeline?.simulateFailureEnabled
              ? 'Failure Simulation: ON (Click to disable)'
              : 'Simulate Consumer Failure (Test DLQ)'}
          </button>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-[#F6F9FC] border-b border-[#E3E8EE] text-[#425466]">
              <tr>
                <th className="text-left py-2.5 px-5 font-medium">Event ID</th>
                <th className="text-left py-2.5 px-4 font-medium">Type</th>
                <th className="text-left py-2.5 px-4 font-medium">Topic</th>
                <th className="text-left py-2.5 px-4 font-medium">Status</th>
                <th className="text-left py-2.5 px-4 font-medium">Retries</th>
                <th className="text-left py-2.5 px-4 font-medium">Timestamp</th>
                <th className="text-right py-2.5 px-5 font-medium">Recovery</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E3E8EE]">
              {(pipeline?.events ?? []).map((evt) => (
                <tr key={evt.id} className="hover:bg-[#F8FAFC]">
                  <td className="py-3 px-5 font-mono-tabular text-[#0A2540]">{evt.eventId}</td>
                  <td className="py-3 px-4 font-mono-tabular font-medium text-[#425466]">
                    {evt.eventType}
                  </td>
                  <td className="py-3 px-4 font-mono-tabular text-[#697386]">{evt.topic}</td>
                  <td className="py-3 px-4">
                    <KafkaStatusBadge status={evt.status} />
                    {evt.lastError && (
                      <div className="text-[11px] text-[#CD3D64] mt-1 max-w-xs truncate" title={evt.lastError}>
                        {evt.lastError}
                      </div>
                    )}
                  </td>
                  <td className="py-3 px-4 font-mono-tabular text-[#0A2540]">{evt.retryCount}</td>
                  <td className="py-3 px-4 font-mono-tabular text-[#697386]">
                    {formatDateTime(evt.updatedAt)}
                  </td>
                  <td className="py-3 px-5 text-right">
                    {evt.status === 'DLQ' && (
                      <button
                        disabled={busy}
                        onClick={() => handleReplay(evt.id)}
                        className="inline-flex items-center gap-1 rounded-md bg-[#635BFF] hover:bg-[#5851E8] text-white px-2.5 py-1 text-[11px] font-medium cursor-pointer"
                      >
                        <RotateCcw className="w-3 h-3" />
                        Replay
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {(pipeline?.events ?? []).length === 0 && (
                <tr>
                  <td colSpan={7} className="py-10 text-center text-xs text-[#697386]">
                    No Kafka events recorded yet.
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
